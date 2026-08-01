package com.tofemusic.parser.nbs;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

final class NbsBinaryReader implements AutoCloseable {

    private static final Charset STRING_CHARSET = StandardCharsets.ISO_8859_1;

    private final InputStream in;

    NbsBinaryReader(InputStream in) {
        this.in = in;
    }

    int readUnsignedByte() throws IOException {
        int value = in.read();
        if (value < 0) {
            throw new EOFException();
        }
        return value;
    }

    int readUnsignedShort() throws IOException {
        int low = readUnsignedByte();
        int high = readUnsignedByte();
        return low | (high << 8);
    }

    int readSignedShort() throws IOException {
        return (short) readUnsignedShort();
    }

    int readInt() throws IOException {
        int b0 = readUnsignedByte();
        int b1 = readUnsignedByte();
        int b2 = readUnsignedByte();
        int b3 = readUnsignedByte();
        return b0 | (b1 << 8) | (b2 << 16) | (b3 << 24);
    }

    String readString() throws IOException {
        int length = readInt();
        if (length < 0 || length > 1 << 20) {
            throw new IOException("Invalid string length: " + length);
        }
        byte[] bytes = new byte[length];
        int offset = 0;
        while (offset < length) {
            int read = in.read(bytes, offset, length - offset);
            if (read < 0) {
                throw new EOFException();
            }
            offset += read;
        }
        return new String(bytes, STRING_CHARSET);
    }

    void skip(int bytes) throws IOException {
        long skipped = in.skip(bytes);
        if (skipped != bytes) {
            throw new EOFException();
        }
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
