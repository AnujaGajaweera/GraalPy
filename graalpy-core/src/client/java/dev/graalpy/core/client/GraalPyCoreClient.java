package dev.graalpy.core.client;

import dev.graalpy.core.GraalPyMod;
import net.fabricmc.api.ClientModInitializer;

/**
 * GraalPy client-side entrypoint.
 *
 * <p>Kept in the {@code client} source set per Fabric's split-source-set
 * convention. No client-specific behavior is needed for Phase 1 — the shared
 * engine lives in the common {@code main} source set since a dedicated server
 * needs it too. This class is the stub ready for Phase 4 (REPL, dev file
 * watcher) which genuinely is client-only.
 */
public final class GraalPyCoreClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        GraalPyMod.LOGGER.info("[GraalPy] Client entrypoint initialized (no client-only behavior in Phase 1).");
    }
}
