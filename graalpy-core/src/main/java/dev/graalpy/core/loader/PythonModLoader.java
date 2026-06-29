package dev.graalpy.core.loader;

import com.moandjiezana.toml.Toml;
import dev.graalpy.core.bridge.PythonTracebackFormatter;
import dev.graalpy.core.engine.SharedEngine;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Discovers, dependency-sorts, and loads all Python mods at game startup.
 *
 * <h3>Discovery — why FabricLoader, not ClassLoader.getResources()</h3>
 * {@code ClassLoader.getResources(name)} requires an <em>exact</em> resource
 * path — no wildcards. We cannot call
 * {@code getResources("graalpy/mods/&#42;/graalpy.mod.toml")}. Instead, we
 * iterate every loaded Fabric {@link ModContainer} and call
 * {@link ModContainer#findPath(String) findPath("graalpy.mod.toml")}, which
 * resolves the path inside that mod's jar using the NIO {@link java.nio.file.FileSystem}
 * Fabric mounts for each jar. This is the canonical Fabric-idiomatic pattern
 * for reading per-mod resource files.
 *
 * <h3>Jar layout expected from each Python mod</h3>
 * <pre>
 * your-python-mod.jar
 * ├── fabric.mod.json
 * ├── graalpy.mod.toml              ← at jar root (findPath finds it here)
 * └── graalpy/mods/your_mod_id/
 *     ├── main.py                   ← entry-point (configurable via python_root + main)
 *     └── *.py
 * </pre>
 *
 * <h3>Lifecycle dispatch</h3>
 * After loading, {@code GraalPyMod} calls the fire* methods below from the
 * corresponding Fabric events. All dispatch is single-threaded on the server
 * thread; the shared Truffle {@link Context} is not thread-safe by default.
 */
public final class PythonModLoader {

    private static final Logger LOGGER = LoggerFactory.getLogger("graalpy/loader");

    /** Resource name that GraalPy looks for inside each Fabric mod jar. */
    public static final String MANIFEST_RESOURCE = "graalpy.mod.toml";

    private final SharedEngine sharedEngine;
    private final List<PythonModInstance> loadedMods = new ArrayList<>();

    public PythonModLoader(SharedEngine sharedEngine) {
        this.sharedEngine = sharedEngine;
    }

    /** Ordered list of successfully loaded Python mods. */
    public List<PythonModInstance> getLoadedMods() {
        return Collections.unmodifiableList(loadedMods);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Discovery via FabricLoader
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Scans all loaded Fabric mods for a {@code graalpy.mod.toml}, parses
     * each manifest, topologically sorts on declared dependencies, evaluates
     * each entry-point script, and fires {@code on_load()}. Call once from
     * {@code GraalPyMod.onInitialize}.
     */
    public void discoverAndLoad() {
        List<PythonModManifest> manifests = discoverManifests();
        if (manifests.isEmpty()) {
            LOGGER.info("[GraalPy] No Python mods found (no graalpy.mod.toml in any loaded mod jar).");
            return;
        }
        LOGGER.info("[GraalPy] Discovered {} Python mod(s): {}",
                manifests.size(), manifests.stream().map(m -> m.id).toList());

        List<PythonModManifest> ordered;
        try {
            ordered = TopologicalSort.sort(manifests);
        } catch (TopologicalSort.CyclicDependencyException | TopologicalSort.MissingDependencyException e) {
            LOGGER.error("[GraalPy] Cannot load Python mods — dependency error: {}", e.getMessage());
            return;
        }

        LOGGER.info("[GraalPy] Load order: {}", ordered.stream().map(m -> m.id).toList());
        for (PythonModManifest manifest : ordered) {
            loadMod(manifest);
        }
    }

    /**
     * Iterates every {@link ModContainer} loaded by Fabric and checks for
     * a {@code graalpy.mod.toml} at the jar root via
     * {@link ModContainer#findPath(String)}.
     *
     * <p>This is the Fabric-canonical way to read resources from other mods'
     * jars — it handles both production jars and the dev-classpath correctly.
     */
    private List<PythonModManifest> discoverManifests() {
        List<PythonModManifest> result = new ArrayList<>();

        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            Optional<Path> manifestPathOpt = mod.findPath(MANIFEST_RESOURCE);
            if (manifestPathOpt.isEmpty()) continue;

            Path manifestPath = manifestPathOpt.get();
            String fabricModId = mod.getMetadata().getId();

            try {
                String tomlText = Files.readString(manifestPath, StandardCharsets.UTF_8);
                Toml toml = new Toml().read(tomlText);
                PythonModManifest manifest = new PythonModManifest(toml.toMap());

                // Sanity-check: Python mod id should match the Fabric mod id
                // (not a hard rule, but helps with diagnosing load-order issues).
                if (!manifest.id.equals(fabricModId)) {
                    LOGGER.warn("[GraalPy] graalpy.mod.toml in Fabric mod '{}' declares Python mod id '{}' — " +
                            "these should match to avoid confusion.", fabricModId, manifest.id);
                }

                // Attach the ModContainer so loadMod can read Python source files.
                manifest.modContainer = mod;
                result.add(manifest);
                LOGGER.debug("[GraalPy] Found graalpy.mod.toml for '{}' in Fabric mod '{}'",
                        manifest.id, fabricModId);

            } catch (IOException e) {
                LOGGER.error("[GraalPy] Failed to read graalpy.mod.toml in Fabric mod '{}': {}",
                        fabricModId, e.getMessage());
            } catch (Exception e) {
                LOGGER.error("[GraalPy] Failed to parse graalpy.mod.toml in Fabric mod '{}'",
                        fabricModId, e);
            }
        }
        return result;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Loading
    // ─────────────────────────────────────────────────────────────────────────

    private void loadMod(PythonModManifest manifest) {
        LOGGER.info("[GraalPy] Loading Python mod '{}' v{} (entry: {})",
                manifest.id, manifest.version, manifest.entryPointPath());

        Context ctx = sharedEngine.getSharedContext();

        // ── Resolve the entry-point script via ModContainer ───────────────────
        // ModContainer.findPath() navigates the mod's NIO filesystem (jar or
        // dev classpath directory), so this works uniformly in both environments.
        Optional<Path> scriptPathOpt = manifest.modContainer.findPath(manifest.entryPointPath());
        if (scriptPathOpt.isEmpty()) {
            LOGGER.error("[GraalPy] Entry-point '{}' not found in mod '{}'. " +
                    "Check that python_root + main in graalpy.mod.toml is correct.",
                    manifest.entryPointPath(), manifest.id);
            return;
        }

        String scriptSource;
        try {
            scriptSource = Files.readString(scriptPathOpt.get(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.error("[GraalPy] Failed to read entry-point '{}' for mod '{}'",
                    manifest.entryPointPath(), manifest.id, e);
            return;
        }

        // ── Add mod's Python root to sys.path ─────────────────────────────────
        // This lets `import hello_block` resolve modules shipped in the same
        // jar directory without any extra configuration from the mod author.
        // We resolve the NIO path to the python_root and add it.
        String sysPathEntry = resolveSysPathEntry(manifest);
        if (sysPathEntry != null) {
            try {
                ctx.eval("python",
                        "import sys as _sys\n" +
                        "_sys.path.insert(0, " + pythonStringLiteral(sysPathEntry) + ")\n" +
                        "del _sys\n");
            } catch (PolyglotException e) {
                LOGGER.warn("[GraalPy] Could not add sys.path entry for mod '{}': {}",
                        manifest.id, e.getMessage());
                // Non-fatal: the mod may not need relative imports.
            }
        }

        // ── Evaluate the entry-point ──────────────────────────────────────
        try {
            // Build a Source with the script content. We try to attach the URI
            // for meaningful line numbers in tracebacks, but ZIP-filesystem URIs
            // (jar:file:...!) are not guaranteed to be accepted by all Truffle
            // versions, so we fall back to filename-only if conversion fails.
            Source.Builder sourceBuilder = Source.newBuilder("python", scriptSource, manifest.main);
            try {
                URI scriptUri = scriptPathOpt.get().toUri();
                sourceBuilder.uri(scriptUri);
            } catch (Exception uriEx) {
                LOGGER.debug("[GraalPy] Could not attach URI to Source for '{}' (traceback line numbers may be approximate): {}",
                        manifest.id, uriEx.getMessage());
            }
            ctx.eval(sourceBuilder.build());
        } catch (PolyglotException e) {
            LOGGER.error("[GraalPy] {}", PythonTracebackFormatter.format(e, manifest.id));
            return;
        } catch (IOException e) {
            LOGGER.error("[GraalPy] IO error evaluating entry-point for mod '{}'", manifest.id, e);
            return;
        }

        // ── Cache lifecycle hook handles ──────────────────────────────────────
        Value bindings = ctx.getBindings("python");
        PythonModInstance instance = new PythonModInstance(
                manifest,
                getCallable(bindings, "on_load",       manifest.id),
                getCallable(bindings, "on_world_load", manifest.id),
                getCallable(bindings, "on_tick",       manifest.id),
                getCallable(bindings, "on_unload",     manifest.id));
        loadedMods.add(instance);

        // ── Fire on_load() immediately ────────────────────────────────────────
        if (instance.hasOnLoad()) {
            try {
                instance.onLoad.execute();
            } catch (PolyglotException e) {
                LOGGER.error("[GraalPy] {}", PythonTracebackFormatter.format(e, manifest.id));
            }
        }

        LOGGER.info("[GraalPy] Python mod '{}' loaded.", manifest.id);
    }

    /**
     * Returns the path string to add to Python's {@code sys.path} for this
     * mod, so that {@code import some_module} resolves files in the mod's
     * {@code python_root} directory.
     *
     * <h3>Strategy</h3>
     * <ol>
     *   <li><strong>Dev classpath</strong>: {@code findPath(pythonRoot)} returns a
     *       real filesystem directory (e.g. {@code build/resources/main/graalpy/mods/example/}).
     *       We add that directory path string directly — standard CPython behaviour.</li>
     *   <li><strong>Production jar</strong>: the NIO path is inside a ZIP filesystem.
     *       GraalPy can use {@code sys.path} entries that are directory paths within
     *       a mounted ZIP filesystem; we pass the path's {@code toString()} which
     *       includes the ZIP-internal path (e.g. {@code /graalpy/mods/example/}).
     *       As a fallback we also try the mod origin jar file itself, which Python's
     *       {@code zipimport} understands (but requires files at the zip root).</li>
     * </ol>
     * <p>Phase 2 will add a proper VFS-backed importer for hermetic jar imports.
     */
    private String resolveSysPathEntry(PythonModManifest manifest) {
        Optional<Path> rootOpt = manifest.modContainer.findPath(manifest.pythonRoot);
        if (rootOpt.isPresent()) {
            Path root = rootOpt.get();
            // toString() gives the NIO path string. For real directories this is a
            // filesystem path. For ZIP-filesystem paths GraalPy recognises the form.
            String pathStr = root.toString();
            // On Windows NIO paths may use backslashes — normalise to forward slashes
            // so Python's path handling is not surprised.
            return pathStr.replace('\\', '/');
        }

        // python_root not found inside the mod — fall back to the origin jar itself.
        // Python's zipimport handles jar files as zip archives, but Python files must
        // be at the archive root for this to work. Logged as a warning because it
        // implies the manifest's python_root is wrong.
        LOGGER.warn("[GraalPy] python_root '{}' not found in mod '{}' — falling back to origin jar. "
                + "Relative imports may fail if Python files are not at the jar root.",
                manifest.pythonRoot, manifest.id);
        var origins = manifest.modContainer.getOrigin().getPaths();
        if (!origins.isEmpty()) {
            return origins.iterator().next().toAbsolutePath().toString().replace('\\', '/');
        }
        return null;
    }

    /** Returns the named member if it exists and is callable, null otherwise. */
    private Value getCallable(Value bindings, String name, String modId) {
        try {
            Value v = bindings.getMember(name);
            return (v != null && v.canExecute()) ? v : null;
        } catch (Exception e) {
            LOGGER.debug("[GraalPy] '{}' not available in mod '{}': {}", name, modId, e.getMessage());
            return null;
        }
    }

    /**
     * Wraps a Java string as a Python string literal (single-quoted, with
     * backslash and single-quote characters escaped). Used only for
     * {@code sys.path.insert(0, ...)} injection — not for arbitrary content.
     */
    private static String pythonStringLiteral(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Lifecycle dispatch
    // ─────────────────────────────────────────────────────────────────────────

    /** Dispatch {@code on_world_load(world)} to all loaded mods. */
    public void fireWorldLoad(Object world) {
        for (PythonModInstance mod : loadedMods) {
            if (mod.hasOnWorldLoad()) {
                try {
                    mod.onWorldLoad.execute(world);
                } catch (PolyglotException e) {
                    LOGGER.error("[GraalPy] {}", PythonTracebackFormatter.format(e, mod.manifest.id));
                }
            }
        }
    }

    /** Dispatch {@code on_tick(server)} to all loaded mods. */
    public void fireTick(Object server) {
        for (PythonModInstance mod : loadedMods) {
            if (mod.hasOnTick()) {
                try {
                    mod.onTick.execute(server);
                } catch (PolyglotException e) {
                    LOGGER.error("[GraalPy] {}", PythonTracebackFormatter.format(e, mod.manifest.id));
                }
            }
        }
    }

    /** Dispatch {@code on_unload()} in reverse load order. */
    public void fireUnload() {
        for (int i = loadedMods.size() - 1; i >= 0; i--) {
            PythonModInstance mod = loadedMods.get(i);
            if (mod.hasOnUnload()) {
                try {
                    mod.onUnload.execute();
                } catch (PolyglotException e) {
                    LOGGER.error("[GraalPy] {}", PythonTracebackFormatter.format(e, mod.manifest.id));
                }
            }
        }
    }
}
