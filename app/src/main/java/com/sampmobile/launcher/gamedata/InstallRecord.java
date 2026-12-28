package com.sampmobile.launcher.gamedata;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** What the downloader installed, stored in files/.gamedata/installed.json. */
public final class InstallRecord {
    public final PackageType type;
    public final String version;
    public final List<PackManifest.Entry> files;

    InstallRecord(PackageType type, String version, List<PackManifest.Entry> files) {
        this.type = type;
        this.version = version;
        this.files = files;
    }

    static File dir(File filesDir) {
        return new File(filesDir, ".gamedata");
    }

    static File file(File filesDir) {
        return new File(dir(filesDir), "installed.json");
    }

    /** @return the record, or null when there is none or it cannot be read */
    public static InstallRecord load(File filesDir) {
        File source = file(filesDir);
        if (!source.isFile()) return null;
        try {
            Map<?, ?> root = (Map<?, ?>) Json.parse(read(source));
            List<PackManifest.Entry> files = new ArrayList<>();
            for (Object item : (List<?>) root.get("files")) {
                Map<?, ?> entry = (Map<?, ?>) item;
                String path = (String) entry.get("path");
                // never act on a path the installer would not have written
                if (!GamePaths.isAllowed(path)) return null;
                files.add(new PackManifest.Entry(path, (Long) entry.get("size"), (String) entry.get("sha256")));
            }
            PackageType type = PackageType.fromId((String) root.get("package"));
            return type == null ? null : new InstallRecord(type, (String) root.get("version"), files);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** Forgets the record, for example after a manual ZIP import replaced files. */
    public static void clear(File filesDir) {
        //noinspection ResultOfMethodCallIgnored
        file(filesDir).delete();
    }

    void writeTo(File target) throws IOException {
        StringBuilder b = new StringBuilder("{\"package\":").append(Json.quote(type.id))
                .append(",\"version\":").append(Json.quote(version)).append(",\"files\":[");
        for (int i = 0; i < files.size(); i++) {
            PackManifest.Entry entry = files.get(i);
            if (i > 0) b.append(',');
            b.append("{\"path\":").append(Json.quote(entry.path))
                    .append(",\"size\":").append(entry.size)
                    .append(",\"sha256\":").append(Json.quote(entry.sha256)).append('}');
        }
        write(target, b.append("]}").toString());
    }

    static void write(File target, String text) throws IOException {
        File parent = target.getParentFile();
        if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create " + parent);
        File temp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temp)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        if (!temp.renameTo(target)) throw new IOException("cannot write " + target);
    }

    static String read(File source) throws IOException {
        try (java.io.InputStream in = new java.io.FileInputStream(source);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int n;
            while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
