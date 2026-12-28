package com.sampmobile.launcher.gamedata;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okio.Buffer;

/** Resume over real HTTP against a local server. */
public class OkHttpTransportTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    @Test
    public void resumesWithRangeRequest() throws Exception {
        byte[] data = new byte[100_000];
        new Random(2).nextBytes(data);
        File target = temp.newFile("pack.part");
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(data, 0, 40_000);
        }
        try (MockWebServer server = new MockWebServer()) {
            server.enqueue(new MockResponse().setResponseCode(206)
                    .setHeader("Content-Range", "bytes 40000-99999/100000")
                    .setBody(new Buffer().write(Arrays.copyOfRange(data, 40_000, data.length))));
            server.start();

            new Downloader(new OkHttpTransport(), millis -> {}, 2).download(
                    server.url("/pack.zip").toString(), data.length,
                    Hashes.hex(Hashes.sha256().digest(data)), target, new AtomicBoolean(), bytes -> {});

            RecordedRequest request = server.takeRequest();
            assertEquals("bytes=40000-", request.getHeader("Range"));
            assertArrayEquals(data, Files.readAllBytes(target.toPath()));
        }
    }
}
