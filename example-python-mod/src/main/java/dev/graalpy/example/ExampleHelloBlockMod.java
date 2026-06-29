package dev.graalpy.example;

import dev.graalpy.core.api.GraalPyApi;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Example Hello Block mod — Phase 1 proof that a Python mod jar can
 * declare GraalPy as a dependency and ship <em>zero</em> Truffle runtime.
 *
 * <p>This Java class is intentionally minimal. It does nothing at
 * {@code onInitialize} time beyond logging — all the actual gameplay logic
 * (block registration, event handling) lives in the Python files bundled
 * inside this jar under {@code graalpy/mods/example_hello_block/}.
 *
 * <p>The {@link GraalPyApi} is NOT called here. The Python mod is loaded
 * automatically by {@code graalpy-core}'s {@code PythonModLoader} which scans
 * all classpath jars for {@code graalpy.mod.toml} manifests. This Java class
 * exists only because Fabric requires at least one {@code ModInitializer}
 * declared in {@code fabric.mod.json}.
 *
 * <p>A third Python mod author who wants to add their own mod would:
 * <ol>
 *   <li>Create a new Fabric mod jar (can be just resources — no Java needed
 *       if they don't need a Java entrypoint at all).</li>
 *   <li>Add a {@code graalpy.mod.toml} under
 *       {@code graalpy/mods/<their-mod-id>/}.</li>
 *   <li>Ship their {@code .py} files in the same directory.</li>
 *   <li>Declare {@code "graalpy": "*"} in their {@code fabric.mod.json}
 *       depends block — and nothing else.</li>
 * </ol>
 */
public final class ExampleHelloBlockMod implements ModInitializer {

    public static final String MOD_ID = "graalpy_example_hello_block";
    static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        LOGGER.info("[ExampleHelloBlock] Java entrypoint initialized. " +
                "Python logic will be loaded by GraalPy's PythonModLoader automatically.");
        // GraalPy's PythonModLoader discovers graalpy/mods/example_hello_block/graalpy.mod.toml
        // on the classpath and loads main.py. No action needed here.
    }
}
