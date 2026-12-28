package com.sampmobile.launcher.gamedata;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.sampmobile.launcher.gamedata.GameDataException.Code;
import com.sampmobile.launcher.utils.GameDataImporter;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class GameDataSessionTest {
    private static final String BASE = "https://test/data/";

    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private final FakeTransport server = new FakeTransport();
    private long freeSpace = Long.MAX_VALUE;
    private File files;

    @Before
    public void setUp() throws IOException {
        files = temp.newFolder("files");
    }

    private static Map<String, String> content(String tag, boolean audio) {
        Map<String, String> map = new LinkedHashMap<>();
        for (String core : GameDataImporter.requiredCoreFiles()) map.put(core, tag + " " + core);
        map.put("audio/CONFIG/trkhead.dat", tag + " config");
        if (audio) {
            map.put("audio/SFX/a.dat", tag + " sfx");
            map.put("audio/streams/b.dat", tag + " stream");
        }
        return map;
    }

    private static byte[] zip(Map<String, String> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
            }
        }
        return bytes.toByteArray();
    }

    private static String sha(byte[] data) {
        return Hashes.hex(Hashes.sha256().digest(data));
    }

    private void publish(PackageType type, Map<String, String> listed, byte[] archive) {
        List<String> entries = new ArrayList<>();
        for (Map.Entry<String, String> e : listed.entrySet()) {
            byte[] data = e.getValue().getBytes(StandardCharsets.UTF_8);
            entries.add("{\"path\":" + Json.quote(e.getKey()) + ",\"size\":" + data.length
                    + ",\"sha256\":\"" + sha(data) + "\"}");
        }
        String manifest = "{\"format\":1,\"package\":\"" + type.id + "\",\"version\":\"1\",\"parts\":["
                + "{\"url\":\"" + type.id + ".zip\",\"size\":" + archive.length + ",\"sha256\":\"" + sha(archive)
                + "\"}],\"files\":[" + String.join(",", entries) + "]}";
        server.files.put(BASE + type.id + ".json", manifest.getBytes(StandardCharsets.UTF_8));
        server.files.put(BASE + type.id + ".zip", archive);
    }

    private void publish(PackageType type, Map<String, String> entries) throws IOException {
        publish(type, entries, zip(entries));
    }

    private GameDataSession session() {
        return new GameDataSession(files, BASE, server, dir -> freeSpace, millis -> {}, true);
    }

    private Code install(PackageType type) {
        try {
            session().run(type, (stage, file, done, total) -> {});
            return null;
        } catch (GameDataException e) {
            return e.code;
        }
    }

    private String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(files, path).toPath()), StandardCharsets.UTF_8);
    }

    private void write(String path, String text) throws IOException {
        File file = new File(files, path);
        file.getParentFile().mkdirs();
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    private GameDataStatus.Kind kind() {
        return GameDataStatus.inspect(files, true).kind;
    }

    @Test
    public void installsLite() throws IOException {
        publish(PackageType.LITE, content("lite", false));
        assertEquals(null, install(PackageType.LITE));
        assertEquals(GameDataStatus.Kind.LITE, kind());
        assertEquals("lite SAMP/main.scm", read("SAMP/main.scm"));
        assertFalse(new File(files, ".gamedata/download").exists());
        assertFalse(new File(files, ".gamedata/work").exists());
    }

    @Test
    public void installsFull() throws IOException {
        publish(PackageType.FULL, content("full", true));
        assertEquals(null, install(PackageType.FULL));
        assertEquals(GameDataStatus.Kind.FULL, kind());
    }

    @Test
    public void detectsMissingManualAndDamaged() throws IOException {
        assertEquals(GameDataStatus.Kind.MISSING, kind());
        for (String core : GameDataImporter.requiredCoreFiles()) write(core, "own");
        assertEquals(GameDataStatus.Kind.MANUAL, kind());
        publish(PackageType.LITE, content("lite", false));
        install(PackageType.LITE);
        write("SAMP/main.scm", "LITE SAMP/main.scm"); // same size, different content
        assertEquals(GameDataStatus.Kind.LITE, GameDataStatus.inspect(files, false).kind);
        assertEquals(GameDataStatus.Kind.DAMAGED, kind());
        assertEquals(null, install(PackageType.LITE));
        assertEquals(GameDataStatus.Kind.LITE, kind());
    }

    @Test
    public void switchingKeepsUserFiles() throws IOException {
        publish(PackageType.FULL, content("full", true));
        publish(PackageType.LITE, content("lite", false));
        install(PackageType.FULL);
        write("audio/streams/b.dat", "changed by user");
        write("SAMP/settings.json", "settings");
        write("modloader/mine.txt", "mod");
        assertEquals(null, install(PackageType.LITE));
        assertEquals(GameDataStatus.Kind.LITE, kind());
        assertFalse(new File(files, "audio/SFX/a.dat").exists());
        assertEquals("changed by user", read("audio/streams/b.dat"));
        assertEquals("settings", read("SAMP/settings.json"));
        assertEquals("mod", read("modloader/mine.txt"));
    }

    @Test
    public void noSourceAndPlainHttpAreRefused() {
        try {
            new GameDataSession(files, "", server, dir -> freeSpace).fetchManifest(PackageType.LITE);
            fail();
        } catch (GameDataException e) {
            assertEquals(Code.NO_SOURCE, e.code);
        }
        try {
            new GameDataSession(files, "http://test/", server, dir -> freeSpace).fetchManifest(PackageType.LITE);
            fail();
        } catch (GameDataException e) {
            assertEquals(Code.BAD_MANIFEST, e.code);
        }
        assertTrue(server.offsets.isEmpty());
    }

    @Test
    public void insufficientStorageStopsBeforeDownload() throws IOException {
        publish(PackageType.LITE, content("lite", false));
        freeSpace = 1000;
        assertEquals(Code.INSUFFICIENT_STORAGE, install(PackageType.LITE));
        assertEquals(1, server.offsets.size());
    }

    /** A failed update must leave the previous installation as it was. */
    private void assertOldKept(Code expected) throws IOException {
        assertEquals(expected, install(PackageType.LITE));
        assertEquals(GameDataStatus.Kind.LITE, kind());
        assertEquals("old SAMP/main.scm", read("SAMP/main.scm"));
        assertFalse(new File(files, ".gamedata/work").exists());
    }

    private void installOld() throws IOException {
        publish(PackageType.LITE, content("old", false));
        assertEquals(null, install(PackageType.LITE));
    }

    @Test
    public void failedDownloadKeepsOldData() throws IOException {
        installOld();
        publish(PackageType.LITE, content("new", false));
        server.files.remove(BASE + "lite.zip");
        assertOldKept(Code.HTTP);
    }

    @Test
    public void corruptZipKeepsOldData() throws IOException {
        installOld();
        publish(PackageType.LITE, content("new", false), "not a zip at all".getBytes(StandardCharsets.UTF_8));
        assertOldKept(Code.CORRUPT_ARCHIVE);
    }

    @Test
    public void truncatedZipKeepsOldData() throws IOException {
        installOld();
        byte[] whole = zip(content("new", false));
        publish(PackageType.LITE, content("new", false), java.util.Arrays.copyOf(whole, whole.length / 2));
        Code code = install(PackageType.LITE);
        assertTrue(String.valueOf(code), code == Code.CORRUPT_ARCHIVE || code == Code.EXTRACTION);
        assertEquals("old SAMP/main.scm", read("SAMP/main.scm"));
    }

    @Test
    public void wrongFileHashKeepsOldData() throws IOException {
        installOld();
        publish(PackageType.LITE, content("new", false), zip(content("bad", false)));
        assertOldKept(Code.CHECKSUM_MISMATCH);
    }

    @Test
    public void zipTraversalIsRejected() throws IOException {
        installOld();
        Map<String, String> evil = content("new", false);
        Map<String, String> entries = new LinkedHashMap<>();
        entries.put("../evil.txt", "x");
        entries.putAll(evil);
        publish(PackageType.LITE, evil, zip(entries));
        assertOldKept(Code.UNSAFE_PATH);
        assertFalse(new File(temp.getRoot(), "evil.txt").exists());
        assertFalse(new File(files, ".gamedata/evil.txt").exists());
    }

    @Test
    public void manifestTraversalIsRejected() throws IOException {
        Map<String, String> evil = content("new", false);
        evil.put("data/../../evil.txt", "x");
        publish(PackageType.LITE, evil);
        assertEquals(Code.UNSAFE_PATH, install(PackageType.LITE));
    }

    @Test
    public void extractionFailureKeepsOldData() throws IOException {
        installOld();
        // "data/x" is both a file and a folder, so writing the second entry fails
        Map<String, String> next = content("new", false);
        next.put("data/x", "file");
        next.put("data/x/y", "inside");
        publish(PackageType.LITE, next);
        assertOldKept(Code.EXTRACTION);
    }

    @Test
    public void failureDuringSwapKeepsOldData() throws IOException {
        installOld();
        write("anim", "a file where a folder is needed");
        Map<String, String> next = content("new", false);
        next.put("anim/new.dat", "new");
        publish(PackageType.LITE, next);
        assertOldKept(Code.EXTRACTION);
    }

    @Test
    public void cancelDuringExtractionKeepsOldData() throws IOException {
        installOld();
        publish(PackageType.LITE, content("new", false));
        GameDataSession session = session();
        try {
            session.run(PackageType.LITE, (stage, file, done, total) -> {
                if (stage == GameDataSession.Stage.EXTRACT) session.cancel();
            });
            fail();
        } catch (GameDataException e) {
            assertEquals(Code.CANCELLED, e.code);
        }
        assertEquals("old SAMP/main.scm", read("SAMP/main.scm"));
        assertEquals(GameDataStatus.Kind.LITE, kind());
    }

    @Test
    public void interruptedSwapIsRolledBack() throws IOException {
        installOld();
        Map<String, String> next = content("new", false);
        next.put("data/added.dat", "added");
        publish(PackageType.LITE, next);
        PackManifest manifest = session().fetchManifest(PackageType.LITE);
        File archive = temp.newFile("next.zip");
        Files.write(archive.toPath(), server.files.get(BASE + "lite.zip"));
        Installer installer = new Installer(files);
        installer.hook = path -> {
            if (path.equals("data/added.dat")) throw new Error("process died");
        };
        try {
            installer.install(manifest, java.util.Collections.singletonList(archive),
                    new java.util.concurrent.atomic.AtomicBoolean(), (p, d, t) -> {});
            fail();
        } catch (Error expected) {
            assertEquals("process died", expected.getMessage());
        }
        assertEquals("new SAMP/main.scm", read("SAMP/main.scm")); // half swapped
        new Installer(files).recover(); // next app start
        assertEquals("old SAMP/main.scm", read("SAMP/main.scm"));
        assertFalse(new File(files, "data/added.dat").exists());
        assertEquals(GameDataStatus.Kind.LITE, kind());
    }
}
