package com.sampmobile.launcher.gamedata;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import com.sampmobile.launcher.gamedata.GameDataException.Code;
import com.sampmobile.launcher.utils.GameDataImporter;

/** One download-and-install of a package. Runs on a background thread. */
public final class GameDataSession {
    public enum Stage { MANIFEST, DOWNLOAD, EXTRACT, DONE }

    public interface Listener {
        void onProgress(Stage stage, String file, long done, long total);
    }

    public interface SpaceProbe {
        long usableBytes(File dir);
    }

    static final long SPACE_MARGIN = 64L * 1024 * 1024;
    private static final int MAX_MANIFEST_BYTES = 16 * 1024 * 1024;

    private final File filesDir;
    private final String baseUrl;
    private final Transport transport;
    private final SpaceProbe space;
    private final Downloader downloader;
    private final boolean requireHttps;
    private final AtomicBoolean cancelled = new AtomicBoolean();

    public GameDataSession(File filesDir, String baseUrl, Transport transport, SpaceProbe space) {
        this(filesDir, baseUrl, transport, space, Thread::sleep, true);
    }

    GameDataSession(File filesDir, String baseUrl, Transport transport, SpaceProbe space,
                    Downloader.Sleeper sleeper, boolean requireHttps) {
        this.filesDir = filesDir;
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.transport = transport;
        this.space = space;
        this.requireHttps = requireHttps;
        downloader = new Downloader(transport, sleeper, 5);
    }

    public void cancel() {
        cancelled.set(true);
        transport.abort();
    }

    public PackManifest fetchManifest(PackageType type) throws GameDataException {
        if (baseUrl.isEmpty()) throw new GameDataException(Code.NO_SOURCE, null);
        if (requireHttps && !baseUrl.startsWith("https://")) {
            throw new GameDataException(Code.BAD_MANIFEST, "URL is not HTTPS");
        }
        String url = (baseUrl.endsWith("/") ? baseUrl : baseUrl + "/") + type.id + ".json";
        try (Transport.Response response = transport.get(url, 0)) {
            if (response.status() != 200) throw new GameDataException(Code.HTTP, "status " + response.status());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InputStream in = response.body();
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = in.read(buffer)) != -1) {
                Downloader.checkCancelled(cancelled);
                out.write(buffer, 0, n);
                if (out.size() > MAX_MANIFEST_BYTES) throw new GameDataException(Code.BAD_MANIFEST, "too large");
            }
            return PackManifest.parse(new String(out.toByteArray(), StandardCharsets.UTF_8), url, type,
                    requireHttps, GameDataImporter.requiredCoreFiles());
        } catch (GameDataException e) {
            throw e;
        } catch (IOException | IllegalArgumentException e) {
            Downloader.checkCancelled(cancelled);
            throw new GameDataException(Code.NETWORK, e.getMessage());
        }
    }

    public void run(PackageType type, Listener listener) throws GameDataException {
        Installer installer = new Installer(filesDir);
        installer.recover();
        listener.onProgress(Stage.MANIFEST, type.id + ".json", 0, 0);
        PackManifest manifest = fetchManifest(type);

        File downloads = new File(InstallRecord.dir(filesDir), "download");
        List<File> archives = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (PackManifest.Part part : manifest.parts) {
            File file = new File(downloads, part.sha256 + ".part");
            archives.add(file);
            names.add(file.getName());
        }
        // partial files of another package or version are of no further use
        File[] stale = downloads.listFiles((dir, name) -> !names.contains(name));
        if (stale != null) {
            for (File file : stale) Installer.deleteTree(file);
        }

        long present = 0;
        for (File file : archives) present += file.length();
        // Old files are moved, not copied, so no extra room for a backup is needed.
        long needed = Math.max(0, manifest.downloadSize - present) + manifest.installedSize + SPACE_MARGIN;
        if (space.usableBytes(filesDir) < needed) {
            throw new GameDataException(Code.INSUFFICIENT_STORAGE, String.valueOf(needed));
        }

        long before = 0;
        for (int i = 0; i < manifest.parts.size(); i++) {
            PackManifest.Part part = manifest.parts.get(i);
            String name = part.url.substring(part.url.lastIndexOf('/') + 1);
            final long offset = before;
            downloader.download(part.url, part.size, part.sha256, archives.get(i), cancelled,
                    bytes -> listener.onProgress(Stage.DOWNLOAD, name, offset + bytes, manifest.downloadSize));
            before += part.size;
        }

        installer.install(manifest, archives, cancelled,
                (path, done, total) -> listener.onProgress(Stage.EXTRACT, path, done, total));
        Installer.deleteTree(downloads);
        listener.onProgress(Stage.DONE, "", manifest.installedSize, manifest.installedSize);
    }
}
