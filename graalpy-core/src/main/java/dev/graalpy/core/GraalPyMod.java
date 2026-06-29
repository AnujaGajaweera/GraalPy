package dev.graalpy.core;

import dev.graalpy.core.api.GraalPyApiHolder;
import dev.graalpy.core.engine.SharedEngine;
import dev.graalpy.core.loader.PythonModLoader;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GraalPy — Phase 1 Loader Core.
 *
 * <p>Fabric {@code main} entrypoint. Responsible for:
 * <ol>
 *   <li>Booting one shared {@link SharedEngine} (Truffle Engine + primary Context).</li>
 *   <li>Registering the engine as {@link dev.graalpy.core.api.GraalPyApi} so
 *       other mods can reach it via {@code GraalPyApi.getInstance()}.</li>
 *   <li>Running {@link PythonModLoader} to discover, sort, and load all Python
 *       mods found on the classpath under {@code graalpy/mods/}.</li>
 *   <li>Wiring Fabric lifecycle events to the Python lifecycle hooks
 *       ({@code on_world_load}, {@code on_tick}, {@code on_unload}).</li>
 * </ol>
 *
 * <p><strong>Security notice:</strong> GraalPy v1 has NO sandboxing. Python
 * mods execute with {@code allowAllAccess(true)} — full JVM host trust,
 * identical to a Java mod. This is intentional. Users must be made aware.
 */
public final class GraalPyMod implements ModInitializer {

    public static final String MOD_ID = "graalpy";
    public static final Logger LOGGER  = LoggerFactory.getLogger(MOD_ID);

    private static SharedEngine  engine;
    private static PythonModLoader loader;

    @Override
    public void onInitialize() {
        LOGGER.info("[GraalPy] Initializing GraalPy — Phase 1 Loader Core");
        LOGGER.warn("[GraalPy] SECURITY: Python mods have FULL JVM HOST TRUST. No sandboxing in v1.");

        // ── 1. Boot the shared Truffle Python runtime ─────────────────────────
        try {
            engine = new SharedEngine();
        } catch (Throwable t) {
            LOGGER.error("[GraalPy] FATAL: Truffle Python runtime failed to start. " +
                    "GraalPy will not load any Python mods this session.", t);
            return;
        }

        // ── 2. Publish the GraalPyApi singleton ───────────────────────────────
        GraalPyApiHolder.INSTANCE = engine;
        LOGGER.info("[GraalPy] GraalPyApi registered. Cold-start: {} ms", engine.getColdStartMs());

        // ── 3. Discover and load Python mods ──────────────────────────────────
        loader = new PythonModLoader(engine);
        loader.discoverAndLoad();
        LOGGER.info("[GraalPy] {} Python mod(s) loaded.", loader.getLoadedMods().size());

        // ── 4. Wire Fabric events → Python lifecycle hooks ────────────────────
        registerFabricEvents();

        LOGGER.info("[GraalPy] GraalPy initialization complete.");
    }

    private void registerFabricEvents() {
        // on_world_load(world) — fired when any world/dimension becomes available
        ServerWorldEvents.LOAD.register((server, world) -> {
            if (loader != null) loader.fireWorldLoad(world);
        });

        // on_tick(server) — fired every server tick
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (loader != null) loader.fireTick(server);
        });

        // on_unload() — reverse-order unload before server stops
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (loader != null) {
                loader.fireUnload();
                LOGGER.info("[GraalPy] Python mods unloaded.");
            }
        });

        // Engine shutdown — after all mods have had on_unload() called
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (engine != null) {
                engine.shutdown();
            }
        });
    }
}
