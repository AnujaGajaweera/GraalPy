package dev.graalpy.core.engine;

import dev.graalpy.core.api.GraalPyApi;
import dev.graalpy.core.bridge.InteropBridge;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;
import org.graalvm.polyglot.PolyglotException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;

/**
 * Owns the single shared {@link Engine} and {@link Context} for the GraalPy
 * Truffle Python runtime.
 *
 * <h3>Design decisions</h3>
 * <ul>
 *   <li><strong>One Engine, one primary Context</strong> for v1. All Python
 *       mods share the same interpreter globals. Per-mod isolation is a
 *       Phase 6 concern.</li>
 *   <li>{@link Engine} is created first with {@code sandbox(TRUSTED)} — no
 *       Polyglot sandbox restrictions for v1 (full host trust, as required).
 *       {@code allowAllAccess(true)} on the context allows Python to call any
 *       Java class without reflection guards.</li>
 *   <li>The engine is created once during {@code onInitialize} and closed
 *       during {@link #shutdown()}. Never close and recreate it during a
 *       running game session — context state would be lost.</li>
 * </ul>
 *
 * <h3>Thread safety</h3>
 * {@link Engine} is safe to use from multiple threads. The primary
 * {@link Context} is not; all calls into {@code sharedContext} must come from
 * the same thread that created it (the server thread in normal use). Hot-reload
 * (Phase 4) and REPL (Phase 4) will need to enter/leave the context
 * explicitly.
 */
public final class SharedEngine implements GraalPyApi {

    private static final Logger LOGGER = LoggerFactory.getLogger("graalpy/engine");

    private final Engine engine;
    private final Context sharedContext;
    private final long coldStartMs;

    /**
     * Constructs (and times) the shared Engine + primary Context.
     * Called once from {@code GraalPyMod.onInitialize}.
     *
     * @throws RuntimeException if the Truffle runtime fails to initialise —
     *                          the caller should treat this as a fatal Phase 0
     *                          finding and abort mod init.
     */
    public SharedEngine() {
        LOGGER.warn("[GraalPy] *** NO SANDBOXING IN V1 *** Python mods run with full JVM host trust.");

        Instant t0 = Instant.now();

        this.engine = Engine.newBuilder("python")
                // Sharing the engine across contexts is the key optimisation:
                // JIT-compiled code, cached ASTs, etc. are reused.
                .option("engine.WarnInterpreterOnly", "false") // suppress "interpreter-only" perf warning on stock JDK
                .build();

        this.sharedContext = Context.newBuilder("python")
                .engine(this.engine)
                .allowAllAccess(true)           // full host trust — intentional, documented
                .allowExperimentalOptions(true) // needed for some Truffle Python options
                // Redirect Python stdout/stderr into our logger at DEBUG level
                // so Python print() shows up in MC logs without extra config.
                .out(new LoggerOutputStream(LOGGER, false))
                .err(new LoggerOutputStream(LOGGER, true))
                .build();

        // Warm up the Python language: eval a trivial expression so the first
        // real user script doesn't absorb all the language-init latency.
        this.sharedContext.eval("python", "None");

        // ── Export host bridge so Python can call Minecraft APIs ───────────
        // The InteropBridge singleton is published under a reserved name that
        // the graalpy Python package imports via polyglot.import_value().
        this.sharedContext.getPolyglotBindings().putMember("__graalpy_bridge__", InteropBridge.INSTANCE);

        // ── Bootstrap the graalpy Python SDK package ──────────────────────
        // Add the directory containing the `graalpy/` package to sys.path so
        // Python mods can `import graalpy` without any extra configuration.
        bootstrapSdk();

        this.coldStartMs = Duration.between(t0, Instant.now()).toMillis();
        LOGGER.info("[GraalPy] Cold-start (Engine + Context init + python warmup): {} ms", coldStartMs);

        if (coldStartMs > 5_000) {
            LOGGER.warn("[GraalPy] Cold-start exceeded 5 s — this may cause a noticeable pause on client startup.");
        }
    }

    /** Cold-start duration in ms, measured during construction. */
    public long getColdStartMs() {
        return coldStartMs;
    }

    @Override
    public Engine getEngine() {
        return engine;
    }

    @Override
    public Context getSharedContext() {
        return sharedContext;
    }

    @Override
    public Context borrowContext() {
        return Context.newBuilder("python")
                .engine(this.engine)
                .allowAllAccess(true)
                .allowExperimentalOptions(true)
                .out(new LoggerOutputStream(LOGGER, false))
                .err(new LoggerOutputStream(LOGGER, true))
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────
    // SDK bootstrap
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Adds the classpath resource directory that contains the {@code graalpy/}
     * Python package to {@code sys.path} inside the shared context.
     *
     * <p>In a development environment, the resource directory is a real
     * filesystem path (e.g. {@code build/resources/main/}). In a production
     * jar the resources are at the root of the jar, and Truffle's zipimport
     * can resolve them via the jar's NIO filesystem path.
     *
     * <p>If the resource cannot be located (e.g. in a stripped jar that only
     * ships the Java classes) the failure is logged as a warning and the SDK
     * package simply won't be available — Python mods can still use raw interop.
     */
    private void bootstrapSdk() {
        // The graalpy package lives at graalpy/__init__.py in resources.
        // We find its parent directory and add that to sys.path.
        URL sdkInitUrl = getClass().getClassLoader().getResource("graalpy/__init__.py");
        if (sdkInitUrl == null) {
            LOGGER.warn("[GraalPy] graalpy/__init__.py not found on classpath — " +
                    "`import graalpy` will not work. Ensure graalpy-core.jar is on classpath.");
            return;
        }
        try {
            // sdkInitUrl points to <root>/graalpy/__init__.py
            // We need <root>/ — go two levels up (.getParent() twice).
            String urlStr = sdkInitUrl.toExternalForm();
            // Strip the trailing "graalpy/__init__.py" to get the package parent dir.
            String parentUrl = urlStr.substring(0, urlStr.length() - "graalpy/__init__.py".length());
            // Convert to a path string that Python's sys.path understands.
            // For file: URLs this is a real directory. For jar: URLs it's a
            // zip-internal path that Truffle's import machinery handles.
            String parentPath;
            if (parentUrl.startsWith("file:")) {
                parentPath = Paths.get(new java.net.URI(parentUrl)).toString().replace('\\', '/');
            } else {
                // jar:file:/.../graalpy-core.jar!/  → strip jar:...! prefix
                parentPath = parentUrl.replaceFirst("^jar:file:[^!]+!/?(.*)$", "$1");
                if (parentPath.isEmpty()) parentPath = "/";
            }
            sharedContext.eval("python",
                    "import sys as _sys; _sys.path.insert(0, " + pythonStrLit(parentPath) + "); del _sys");
            LOGGER.info("[GraalPy] graalpy SDK package available at sys.path entry: {}", parentPath);
        } catch (Exception e) {
            LOGGER.warn("[GraalPy] Could not add graalpy SDK to sys.path: {}", e.getMessage());
        }
    }

    /** Escapes a Java string for safe embedding in a single-quoted Python literal. */
    private static String pythonStrLit(String s) {
        return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    /**
     * Closes the shared context and engine. Call during server shutdown.
     * After this returns, {@link GraalPyApi#getInstance()} remains set but
     * any further calls into the context will throw.
     */
    public void shutdown() {
        LOGGER.info("[GraalPy] Shutting down shared Truffle Python context.");
        try {
            sharedContext.close(true); // interrupt pending execution
        } catch (Exception e) {
            LOGGER.warn("[GraalPy] Exception while closing shared context", e);
        }
        try {
            engine.close();
        } catch (Exception e) {
            LOGGER.warn("[GraalPy] Exception while closing engine", e);
        }
    }
}
