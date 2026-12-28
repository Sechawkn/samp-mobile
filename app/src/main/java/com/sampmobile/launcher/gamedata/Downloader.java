package com.sampmobile.launcher.gamedata;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import com.sampmobile.launcher.gamedata.GameDataException.Code;

/** Downloads one file with resume, retry, cancel, and size + SHA-256 checks. */
public final class Downloader {
    public interface Progress {
        void onBytes(long fileBytes);
    }

    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final Transport transport;
    private final Sleeper sleeper;
    private final int maxAttempts;

    public Downloader(Transport transport, Sleeper sleeper, int maxAttempts) {
        this.transport = transport;
        this.sleeper = sleeper;
        this.maxAttempts = maxAttempts;
    }

    /**
     * The file is kept when the download is cancelled or the network fails, so the
     * next call resumes it. It is deleted when its content is wrong.
     */
    public void download(String url, long size, String sha256, File target,
                         AtomicBoolean cancelled, Progress progress) throws GameDataException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new GameDataException(Code.EXTRACTION, "cannot create " + parent);
        }
        int failures = 0;
        while (true) {
            checkCancelled(cancelled);
            long before = target.length();
            if (before > size) {
                delete(target);
                before = 0;
            }
            if (before == size && target.isFile()) break;

            GameDataException failure;
            try {
                failure = attempt(url, size, before, target, cancelled, progress);
            } catch (GameDataException e) {
                throw e;
            } catch (IOException e) {
                checkCancelled(cancelled);
                failure = new GameDataException(Code.NETWORK, e.getMessage());
            }
            if (target.length() == size) break;
            if (failure == null) failure = new GameDataException(Code.NETWORK, "connection closed early");

            // a connection that still makes progress does not use up the retries
            failures = target.length() > before ? 1 : failures + 1;
            if (failures >= maxAttempts) throw failure;
            try {
                sleeper.sleep(Math.min(30_000L, 1000L << (failures - 1)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GameDataException(Code.CANCELLED, null);
            }
        }

        progress.onBytes(size);
        String actual;
        try {
            actual = Hashes.of(target);
        } catch (IOException e) {
            throw new GameDataException(Code.EXTRACTION, e.getMessage());
        }
        if (!actual.equals(sha256)) {
            delete(target);
            throw new GameDataException(Code.CHECKSUM_MISMATCH, target.getName());
        }
    }

    /** @return a retryable failure, or null */
    private GameDataException attempt(String url, long size, long offset, File target,
                                      AtomicBoolean cancelled, Progress progress) throws IOException {
        try (Transport.Response response = transport.get(url, offset)) {
            int status = response.status();
            boolean append = status == 206 && offset > 0 && response.rangeStart() == offset;
            if (!append && status != 200) {
                if (status == 206 || status == 416) {
                    delete(target);
                    return new GameDataException(Code.HTTP, "bad range reply " + status);
                }
                GameDataException error = new GameDataException(Code.HTTP, "status " + status);
                if (status >= 500 || status == 408 || status == 429) return error;
                throw error;
            }

            long total = append ? offset : 0;
            byte[] buffer = new byte[64 * 1024];
            InputStream in = response.body();
            try (FileOutputStream out = openForWrite(target, append)) {
                int n;
                while ((n = in.read(buffer)) != -1) {
                    checkCancelled(cancelled);
                    total += n;
                    if (total > size) {
                        delete(target);
                        throw new GameDataException(Code.SIZE_MISMATCH, target.getName());
                    }
                    try {
                        out.write(buffer, 0, n);
                    } catch (IOException e) {
                        throw new GameDataException(Code.INSUFFICIENT_STORAGE, e.getMessage());
                    }
                    progress.onBytes(total);
                }
            }
            return null;
        }
    }

    private static FileOutputStream openForWrite(File target, boolean append) throws GameDataException {
        try {
            return new FileOutputStream(target, append);
        } catch (IOException e) {
            throw new GameDataException(Code.EXTRACTION, e.getMessage());
        }
    }

    static void checkCancelled(AtomicBoolean cancelled) throws GameDataException {
        if (cancelled.get()) throw new GameDataException(Code.CANCELLED, null);
    }

    private static void delete(File file) {
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
