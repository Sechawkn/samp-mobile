package com.sampmobile.launcher.gamedata;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import com.sampmobile.launcher.gamedata.GameDataException.Code;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

public class DownloaderTest {
    private static final String URL = "https://test/pack.zip";

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private final byte[] data = new byte[200_000];
    private final FakeTransport server = new FakeTransport();
    private final Downloader downloader = new Downloader(server, millis -> {}, 3);
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private File target;
    private String hash;

    @Before
    public void setUp() throws IOException {
        new Random(1).nextBytes(data);
        server.files.put(URL, data);
        target = new File(temp.getRoot(), "download/pack.part");
        hash = Hashes.hex(Hashes.sha256().digest(data));
    }

    private Code run(String sha, long size) {
        try {
            downloader.download(URL, size, sha, target, cancelled, n -> {});
            return null;
        } catch (GameDataException e) {
            return e.code;
        }
    }

    private void writePartial(int length) throws IOException {
        target.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(Arrays.copyOf(data, length));
        }
    }

    @Test
    public void downloadsAndVerifies() throws IOException {
        assertEquals(null, run(hash, data.length));
        assertArrayEquals(data, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void resumesPartialFile() throws IOException {
        writePartial(50_000);
        assertEquals(null, run(hash, data.length));
        assertEquals(Long.valueOf(50_000), server.offsets.get(0));
        assertArrayEquals(data, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void restartsWhenServerIgnoresRange() throws IOException {
        writePartial(50_000);
        server.supportsRange = false;
        assertEquals(null, run(hash, data.length));
        assertArrayEquals(data, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void retriesAndResumesAfterBrokenConnection() throws IOException {
        server.failingRequests = 1;
        server.breakAfter = 70_000;
        assertEquals(null, run(hash, data.length));
        assertEquals(Long.valueOf(70_000), server.offsets.get(server.offsets.size() - 1));
        assertArrayEquals(data, Files.readAllBytes(target.toPath()));
    }

    @Test
    public void givesUpAfterRepeatedNetworkFailure() {
        server.failingRequests = 10;
        assertEquals(Code.NETWORK, run(hash, data.length));
        assertEquals(3, server.offsets.size());
    }

    @Test
    public void missingFileFailsWithoutRetry() {
        server.files.clear();
        assertEquals(Code.HTTP, run(hash, data.length));
        assertEquals(1, server.offsets.size());
    }

    @Test
    public void cancelKeepsPartialFileForResume() {
        try {
            downloader.download(URL, data.length, hash, target, cancelled, n -> cancelled.set(true));
            fail();
        } catch (GameDataException e) {
            assertEquals(Code.CANCELLED, e.code);
        }
        long kept = target.length();
        cancelled.set(false);
        assertEquals(null, run(hash, data.length));
        assertEquals(Long.valueOf(kept), server.offsets.get(1));
    }

    @Test
    public void wrongHashDeletesFile() {
        assertEquals(Code.CHECKSUM_MISMATCH, run(hash.replace(hash.charAt(0), hash.charAt(0) == 'a' ? 'b' : 'a'), data.length));
        assertFalse(target.exists());
    }

    @Test
    public void largerThanDeclaredFails() {
        assertEquals(Code.SIZE_MISMATCH, run(hash, 1000));
        assertFalse(target.exists());
    }
}
