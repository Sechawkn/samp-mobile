package com.sampmobile.launcher.gamedata;

import java.io.IOException;

/** Failure with a stable code so the UI can show a localized message. */
public final class GameDataException extends IOException {
    public enum Code {
        NO_SOURCE, BAD_MANIFEST, NETWORK, HTTP, INSUFFICIENT_STORAGE, SIZE_MISMATCH,
        CHECKSUM_MISMATCH, CORRUPT_ARCHIVE, UNSAFE_PATH, EXTRACTION, CANCELLED
    }

    public final Code code;

    public GameDataException(Code code, String detail) {
        super(code + (detail == null ? "" : ": " + detail));
        this.code = code;
    }
}
