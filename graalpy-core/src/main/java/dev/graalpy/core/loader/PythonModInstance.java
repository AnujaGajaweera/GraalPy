package dev.graalpy.core.loader;

import org.graalvm.polyglot.Value;

/**
 * Runtime state for a single loaded Python mod.
 *
 * <p>Holds the manifest (parsed from {@code graalpy.mod.toml}) plus the live
 * Polyglot {@link Value} handles to each lifecycle hook function so we don't
 * re-look them up on every tick.
 */
public final class PythonModInstance {

    public final PythonModManifest manifest;

    /** {@code on_load()} — called once after the script executes. May be null if not defined. */
    public final Value onLoad;

    /** {@code on_world_load(world)} — called when a world/level becomes available. May be null. */
    public final Value onWorldLoad;

    /** {@code on_tick(server)} — called each server tick. May be null. */
    public final Value onTick;

    /** {@code on_unload()} — called during shutdown. May be null. */
    public final Value onUnload;

    public PythonModInstance(PythonModManifest manifest,
                             Value onLoad,
                             Value onWorldLoad,
                             Value onTick,
                             Value onUnload) {
        this.manifest    = manifest;
        this.onLoad      = onLoad;
        this.onWorldLoad = onWorldLoad;
        this.onTick      = onTick;
        this.onUnload    = onUnload;
    }

    /** Returns whether a given hook function exists and is executable. */
    private static boolean isCallable(Value v) {
        return v != null && v.canExecute();
    }

    public boolean hasOnLoad()      { return isCallable(onLoad); }
    public boolean hasOnWorldLoad() { return isCallable(onWorldLoad); }
    public boolean hasOnTick()      { return isCallable(onTick); }
    public boolean hasOnUnload()    { return isCallable(onUnload); }

    @Override
    public String toString() {
        return "PythonModInstance{" + manifest.id + " v" + manifest.version + "}";
    }
}
