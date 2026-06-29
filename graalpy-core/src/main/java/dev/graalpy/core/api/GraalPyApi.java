package dev.graalpy.core.api;

import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Engine;

/**
 * Public service API for GraalPy.
 *
 * <p>Other Fabric mods (Java or Python-host) call {@link #getEngine()} or
 * {@link #getSharedContext()} to reach the single shared Truffle runtime that
 * GraalPy boots at game start. They do <em>not</em> bundle the runtime
 * themselves — that is the entire point of Phase 1.
 *
 * <p><strong>Thread safety:</strong> {@link Engine} is fully thread-safe.
 * {@link Context} is single-threaded by default; callers that need concurrent
 * Python execution should request their own context from
 * {@link #borrowContext()}, but for most mod use-cases the shared context is
 * fine because Minecraft's server tick loop is single-threaded.
 *
 * <p><strong>Security:</strong> GraalPy v1 has <em>no sandboxing</em>.
 * Python mods run with {@code allowAllAccess(true)}, meaning full host JVM
 * trust — identical to a Java mod. This is intentional and documented; never
 * imply isolation to users.
 */
public interface GraalPyApi {

    /**
     * Returns the single shared {@link Engine} instance.
     *
     * <p>All {@link Context} objects returned by this API share this engine,
     * which means JIT-compiled code and cached polyglot data are reused across
     * all Python mods. Creating a separate engine per mod would forfeit this
     * sharing and is not supported in v1.
     */
    Engine getEngine();

    /**
     * Returns the shared, primary {@link Context}.
     *
     * <p>This context is owned by {@code graalpy-core} and must not be closed
     * by callers. All built-in Python mods execute in this context; language
     * globals are shared between them. If you need isolation between Python
     * mods, open a separate context via {@link #borrowContext()} instead.
     */
    Context getSharedContext();

    /**
     * Opens a fresh {@link Context} backed by the shared {@link Engine}.
     *
     * <p>The returned context is <em>not</em> tracked by GraalPy's lifecycle —
     * the caller owns it and <strong>must</strong> close it when done to avoid
     * resource leaks. Suitable for sandboxed per-request evaluation or advanced
     * mod isolation use-cases.
     */
    Context borrowContext();

    /**
     * Canonical accessor — retrieves the registered {@link GraalPyApi} instance
     * from Fabric's interop registry (populated during {@code onInitialize}).
     *
     * <p>Returns {@code null} if called before {@code GraalPyMod.onInitialize}
     * has completed (e.g. from another mod's static initializer).
     */
    static GraalPyApi getInstance() {
        return GraalPyApiHolder.INSTANCE;
    }
}
