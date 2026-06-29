package dev.graalpy.core.engine;

import org.slf4j.Logger;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Bridges Python {@code print()} / {@code sys.stderr} writes into SLF4J so
 * Python output appears in Minecraft's standard log rather than only on the
 * console. Lines are buffered by newline; partial lines are flushed on
 * {@link #flush()}.
 */
final class LoggerOutputStream extends OutputStream {

    private final Logger logger;
    private final boolean isError;
    private final StringBuilder buffer = new StringBuilder(256);

    LoggerOutputStream(Logger logger, boolean isError) {
        this.logger = logger;
        this.isError = isError;
    }

    @Override
    public void write(int b) {
        char c = (char) (b & 0xFF);
        if (c == '\n') {
            emit();
        } else {
            buffer.append(c);
        }
    }

    @Override
    public void write(byte[] buf, int off, int len) {
        String s = new String(buf, off, len, StandardCharsets.UTF_8);
        for (char c : s.toCharArray()) {
            if (c == '\n') {
                emit();
            } else {
                buffer.append(c);
            }
        }
    }

    @Override
    public void flush() {
        if (!buffer.isEmpty()) {
            emit();
        }
    }

    private void emit() {
        String line = buffer.toString();
        buffer.setLength(0);
        if (line.isBlank()) return;
        if (isError) {
            logger.error("[Python] {}", line);
        } else {
            logger.info("[Python] {}", line);
        }
    }
}
