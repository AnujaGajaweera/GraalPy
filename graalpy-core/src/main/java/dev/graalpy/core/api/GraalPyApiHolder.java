package dev.graalpy.core.api;

/**
 * Internal package-private holder so {@link GraalPyApi#getInstance()} can
 * return the singleton without a circular dependency back into the engine
 * package. Set exactly once by {@code GraalPyMod.onInitialize}; never reset.
 */
public final class GraalPyApiHolder {

    // Package-private write, public read via GraalPyApi.getInstance().
    static volatile GraalPyApi INSTANCE;

    private GraalPyApiHolder() {}
}
