package dev.graalpy.core.bridge;

import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.PolyglotException.StackFrame;

/**
 * Formats a {@link PolyglotException} into a readable Python-only traceback
 * string, stripping the Java stack entirely.
 *
 * <p>A raw {@link PolyglotException} printed by the JVM looks like:
 * <pre>
 *   org.graalvm.polyglot.PolyglotException: ZeroDivisionError: integer division or modulo by zero
 *     at &lt;python&gt; main.py:12:divide
 *     at &lt;python&gt; main.py:20:&lt;module&gt;
 *     at com.oracle.truffle.polyglot.PolyglotContextImpl.eval(...)
 *     ... 40 more Java frames ...
 * </pre>
 *
 * <p>This formatter produces instead:
 * <pre>
 *   [GraalPy] Python traceback (most recent call last):
 *     File "main.py", line 12, in divide
 *     File "main.py", line 20, in &lt;module&gt;
 *   ZeroDivisionError: integer division or modulo by zero
 * </pre>
 *
 * <p>Phase 2 will expand this with source-snippet context lines. For Phase 1
 * the goal is simply "no raw Java frames visible to Python mod authors."
 */
public final class PythonTracebackFormatter {

    private PythonTracebackFormatter() {}

    /**
     * Returns a formatted traceback string. Never throws.
     *
     * @param ex the exception thrown by a Polyglot {@code eval} or
     *           {@code Value.execute} call
     * @param modId the Python mod id, included in the header for context
     */
    public static String format(PolyglotException ex, String modId) {
        StringBuilder sb = new StringBuilder();
        sb.append("[GraalPy] Unhandled exception in Python mod '").append(modId).append("'\n");

        if (ex.isHostException()) {
            // A Java exception was re-thrown from Python — show it clearly
            sb.append("  (Host/Java exception propagated through Python)\n");
        }

        // Collect only guest (Python) frames
        Iterable<StackFrame> frames = ex.getPolyglotStackTrace();
        boolean hasGuestFrames = false;

        StringBuilder frameBuf = new StringBuilder();
        for (StackFrame frame : frames) {
            if (frame.isGuestFrame()) {
                hasGuestFrames = true;
                String file = frame.getSourceLocation() != null
                        ? frame.getSourceLocation().getSource().getName()
                        : "<unknown>";
                int line = frame.getSourceLocation() != null
                        ? frame.getSourceLocation().getStartLine()
                        : -1;
                String fn = frame.getRootName() != null ? frame.getRootName() : "<module>";
                frameBuf.append("  File \"").append(file).append("\"");
                if (line >= 0) frameBuf.append(", line ").append(line);
                frameBuf.append(", in ").append(fn).append("\n");
            }
        }

        if (hasGuestFrames) {
            sb.append("Traceback (most recent call last):\n");
            sb.append(frameBuf);
        }

        // Exception type + message
        String message = ex.getMessage();
        if (ex.isGuestException()) {
            // The message already contains the Python exception class name
            sb.append(message != null ? message : "(no message)");
        } else {
            sb.append(ex.getClass().getSimpleName());
            if (message != null) sb.append(": ").append(message);
        }
        sb.append("\n");

        return sb.toString();
    }
}
