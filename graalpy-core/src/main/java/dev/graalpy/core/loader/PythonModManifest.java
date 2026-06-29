package dev.graalpy.core.loader;

import net.fabricmc.loader.api.ModContainer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Immutable data class representing a parsed {@code graalpy.mod.toml} manifest.
 *
 * <h3>Expected TOML layout</h3>
 * The manifest lives at the <em>root</em> of the Python mod's jar (same level
 * as {@code fabric.mod.json}) so that Fabric's {@code ModContainer.findPath()}
 * can locate it:
 *
 * <pre>
 * your-python-mod.jar
 * ├── fabric.mod.json
 * ├── graalpy.mod.toml          ← manifest here (jar root)
 * └── graalpy/
 *     └── mods/
 *         └── your_mod_id/
 *             ├── main.py
 *             └── *.py
 * </pre>
 *
 * <h3>Example</h3>
 * <pre>
 * [mod]
 * id          = "example_hello_block"
 * name        = "Example Hello Block"
 * version     = "0.1.0"
 * description = "A custom block written in Python."
 * authors     = ["Anuja"]
 * main        = "main.py"
 * # Classpath-relative prefix prepended to 'main' when loading.
 * # Defaults to "graalpy/mods/<id>/" if omitted.
 * python_root = "graalpy/mods/example_hello_block/"
 *
 * [dependencies]
 * python_mods = []   # other Python mod IDs that must load first
 * </pre>
 */
public final class PythonModManifest {

    public final String id;
    public final String name;
    public final String version;
    public final String description;
    public final List<String> authors;
    /** Entry-point filename, relative to {@link #pythonRoot}. Default: {@code "main.py"}. */
    public final String main;
    /**
     * Classpath-relative directory prefix for this mod's Python files.
     * If not specified in TOML, defaults to {@code "graalpy/mods/<id>/"}.
     * Always ends with {@code "/"}.
     */
    public final String pythonRoot;
    /** IDs of other Python mods that must be loaded before this one. */
    public final List<String> pythonDependencies;
    /**
     * The {@link ModContainer} that owns this manifest — set by
     * {@code PythonModLoader} after parsing. Used to resolve Python source
     * files via {@link ModContainer#findPath(String)}.
     * Not part of the TOML schema; never null after discovery completes.
     */
    public ModContainer modContainer;

    @SuppressWarnings("unchecked")
    public PythonModManifest(Map<String, Object> toml) {
        Map<String, Object> mod = (Map<String, Object>) toml.getOrDefault("mod", Map.of());
        this.id          = (String) mod.getOrDefault("id",          "unknown");
        this.name        = (String) mod.getOrDefault("name",        id);
        this.version     = (String) mod.getOrDefault("version",     "0.0.0");
        this.description = (String) mod.getOrDefault("description", "");
        Object rawAuthors = mod.get("authors");
        this.authors = rawAuthors instanceof List<?> list
                ? list.stream().map(Object::toString).toList()
                : List.of();
        this.main = (String) mod.getOrDefault("main", "main.py");

        // python_root defaults to "graalpy/mods/<id>/" — ensures no collision
        // between different Python mods' resources on the shared classpath.
        String rawRoot = (String) mod.get("python_root");
        if (rawRoot == null || rawRoot.isBlank()) {
            rawRoot = "graalpy/mods/" + this.id + "/";
        }
        this.pythonRoot = rawRoot.endsWith("/") ? rawRoot : rawRoot + "/";

        Map<String, Object> deps = (Map<String, Object>) toml.getOrDefault("dependencies", Map.of());
        Object rawPyDeps = deps.get("python_mods");
        this.pythonDependencies = rawPyDeps instanceof List<?> list
                ? list.stream().map(Object::toString).toList()
                : new ArrayList<>();
    }

    /** Full classpath path to the entry-point script. */
    public String entryPointPath() {
        return pythonRoot + main;
    }

    @Override
    public String toString() {
        return "PythonModManifest{id='" + id + "', version='" + version
                + "', entryPoint='" + entryPointPath() + "'}";
    }
}
