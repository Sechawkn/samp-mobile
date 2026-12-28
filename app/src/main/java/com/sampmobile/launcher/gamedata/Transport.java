package com.sampmobile.launcher.gamedata;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;

/** HTTP access, separated so the download logic can be tested without a network. */
public interface Transport {
    interface Response extends Closeable {
        int status();

        /** First byte offset of a 206 response, or -1. */
        long rangeStart();

        InputStream body() throws IOException;

        @Override
        void close();
    }

    /** Requests url, asking for bytes from offset when offset is above zero. */
    Response get(String url, long offset) throws IOException;

    /** Aborts the request in flight so a cancel does not wait for a timeout. */
    void abort();
}
