package com.tofemusic.parser.nbs;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Stream wrapper that aborts once more than {@code maxBytes} have been read,
 * protecting against files that claim to be huge.
 */
final class LimitedInputStream extends FilterInputStream {

    private final long maxBytes;
    private long bytesRead;

    LimitedInputStream(InputStream in, long maxBytes) {
        super(in);
        this.maxBytes = maxBytes;
    }

    private void check(long added) throws IOException {
        bytesRead += added;
        if (bytesRead > maxBytes) {
            throw new IOException("input exceeds maximum size of " + maxBytes + " bytes");
        }
    }

    @Override
    public int read() throws IOException {
        int b = super.read();
        if (b >= 0) {
            check(1);
        }
        return b;
    }

    @Override
    public int read(byte[] b, int off, int len) throws IOException {
        int n = super.read(b, off, len);
        if (n > 0) {
            check(n);
        }
        return n;
    }

    @Override
    public long skip(long n) throws IOException {
        long skipped = super.skip(n);
        if (skipped > 0) {
            check(skipped);
        }
        return skipped;
    }
}
