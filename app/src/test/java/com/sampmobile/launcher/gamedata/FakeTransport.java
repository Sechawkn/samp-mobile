package com.sampmobile.launcher.gamedata;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** In-memory server with optional failures. */
final class FakeTransport implements Transport {
    final Map<String, byte[]> files = new HashMap<>();
    final List<Long> offsets = new ArrayList<>();
    boolean supportsRange = true;
    int failingRequests;
    /** When set, the next response breaks after this many bytes. */
    int breakAfter = -1;

    @Override
    public Response get(String url, long offset) throws IOException {
        offsets.add(offset);
        if (failingRequests > 0) {
            failingRequests--;
            throw new IOException("unreachable");
        }
        byte[] data = files.get(url);
        boolean partial = data != null && supportsRange && offset > 0;
        int status = data == null ? 404 : partial ? 206 : 200;
        byte[] payload = data == null ? new byte[0]
                : partial ? Arrays.copyOfRange(data, (int) offset, data.length) : data;
        InputStream in = new ByteArrayInputStream(payload);
        if (breakAfter >= 0) {
            final int limit = breakAfter;
            breakAfter = -1;
            in = new InputStream() {
                private final ByteArrayInputStream source = new ByteArrayInputStream(payload);
                private int sent;

                @Override
                public int read() {
                    throw new UnsupportedOperationException();
                }

                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    if (sent >= limit) throw new IOException("connection reset");
                    int n = source.read(b, off, Math.min(len, limit - sent));
                    sent += Math.max(n, 0);
                    return n;
                }
            };
        }
        final InputStream body = in;
        return new Response() {
            @Override
            public int status() {
                return status;
            }

            @Override
            public long rangeStart() {
                return partial ? offset : -1;
            }

            @Override
            public InputStream body() {
                return body;
            }

            @Override
            public void close() {
            }
        };
    }

    @Override
    public void abort() {
    }
}
