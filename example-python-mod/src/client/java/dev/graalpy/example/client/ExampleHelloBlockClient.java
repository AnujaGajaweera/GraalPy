package dev.graalpy.example.client;

import dev.graalpy.example.ExampleHelloBlockMod;
import net.fabricmc.api.ClientModInitializer;

/** Client stub — no client-specific behavior needed for Phase 1. */
public final class ExampleHelloBlockClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ExampleHelloBlockMod.LOGGER.info("[ExampleHelloBlock] Client entrypoint initialized.");
    }
}
