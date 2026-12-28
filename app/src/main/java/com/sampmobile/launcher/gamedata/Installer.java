package com.sampmobile.launcher.gamedata;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.sampmobile.launcher.gamedata.GameDataException.Code;

/**
 * Extracts verified archives into a staging folder, then swaps the files into place.
 * Nothing under filesDir changes until every new file has been checked, and a journal
 * lets an interrupted swap be undone.
 */
public final class Installer {
    public interface Progress {
        void onFile(String path, long bytesDone, long bytesTotal);
    }

    /** Test seam: throws to simulate the process dying during the swap. */
    interface CommitHook {
        void beforeMove(String path) throws IOException;
    }

    private final File filesDir;
    private final File work;
    CommitHook hook = path -> {};

    public Installer(File filesDir) {
        this.filesDir = filesDir;
        work = new File(InstallRecord.dir(filesDir), "work");
    }

    private File staging() {
        return new File(work, "staging");
    }

    private File backup() {
        return new File(work, "backup");
    }

    private File journal() {
        return new File(work, "journal.txt");
    }

    private File committed() {
        return new File(work, "committed.txt");
    }

    private File newRecord() {
        return new File(work, "installed.new.json");
    }

    public void install(PackManifest manifest, List<File> archives, AtomicBoolean cancelled,
                        Progress progress) throws GameDataException {
        recover();
        try {
            extract(manifest, archives, cancelled, progress);
            Downloader.checkCancelled(cancelled);
            // the swap is short and is not cancellable
            commit(manifest);
        } finally {
            if (!journal().isFile() && !committed().isFile()) deleteTree(work);
        }
    }

    private void extract(PackManifest manifest, List<File> archives, AtomicBoolean cancelled,
                         Progress progress) throws GameDataException {
        Map<String, PackManifest.Entry> wanted = new HashMap<>();
        for (PackManifest.Entry entry : manifest.files) wanted.put(entry.path, entry);
        Set<String> done = new HashSet<>();
        long written = 0;
        byte[] buffer = new byte[64 * 1024];

        for (File archive : archives) {
            try (ZipInputStream zip = new ZipInputStream(new FileInputStream(archive))) {
                ZipEntry item;
                int entries = 0;
                while ((item = zip.getNextEntry()) != null) {
                    Downloader.checkCancelled(cancelled);
                    entries++;
                    String name = item.getName();
                    if (item.isDirectory()) continue;
                    if (!GamePaths.isSafe(name)) throw new GameDataException(Code.UNSAFE_PATH, name);
                    PackManifest.Entry entry = wanted.get(name);
                    if (entry == null || !done.add(name)) {
                        throw new GameDataException(Code.CORRUPT_ARCHIVE, "unexpected " + name);
                    }

                    File out = new File(staging(), name);
                    mkdirs(out.getParentFile());
                    MessageDigest digest = Hashes.sha256();
                    long size = 0;
                    try (FileOutputStream stream = new FileOutputStream(out)) {
                        int n;
                        while ((n = zip.read(buffer)) > 0) {
                            Downloader.checkCancelled(cancelled);
                            size += n;
                            // stops a "zip bomb" before it fills the storage
                            if (size > entry.size) throw new GameDataException(Code.SIZE_MISMATCH, name);
                            digest.update(buffer, 0, n);
                            stream.write(buffer, 0, n);
                            written += n;
                            progress.onFile(name, written, manifest.installedSize);
                        }
                    }
                    if (size != entry.size) throw new GameDataException(Code.SIZE_MISMATCH, name);
                    if (!Hashes.hex(digest.digest()).equals(entry.sha256)) {
                        throw new GameDataException(Code.CHECKSUM_MISMATCH, name);
                    }
                }
                if (entries == 0) throw new GameDataException(Code.CORRUPT_ARCHIVE, archive.getName());
            } catch (GameDataException e) {
                throw e;
            } catch (java.util.zip.ZipException | java.io.EOFException | IllegalArgumentException e) {
                throw new GameDataException(Code.CORRUPT_ARCHIVE, e.getMessage());
            } catch (IOException e) {
                throw new GameDataException(Code.EXTRACTION, e.getMessage());
            }
        }
        if (done.size() != wanted.size()) {
            throw new GameDataException(Code.CORRUPT_ARCHIVE, (wanted.size() - done.size()) + " files missing");
        }
    }

    private void commit(PackManifest manifest) throws GameDataException {
        InstallRecord old = InstallRecord.load(filesDir);
        List<String> removals = new ArrayList<>();
        if (old != null) {
            Set<String> keep = new HashSet<>();
            for (PackManifest.Entry entry : manifest.files) keep.add(entry.path.toLowerCase(Locale.US));
            for (PackManifest.Entry entry : old.files) {
                if (keep.contains(entry.path.toLowerCase(Locale.US))) continue;
                File file = new File(filesDir, entry.path);
                try {
                    // a file the user changed stays
                    if (file.isFile() && Hashes.of(file).equals(entry.sha256)) removals.add(entry.path);
                } catch (IOException ignored) {
                }
            }
        }
        try {
            new InstallRecord(manifest.type, manifest.version, manifest.files).writeTo(newRecord());

            // Journal line: "R" replaces or removes an existing file, "N" adds a new one.
            StringBuilder plan = new StringBuilder();
            for (PackManifest.Entry entry : manifest.files) {
                plan.append(new File(filesDir, entry.path).exists() ? 'R' : 'N').append(entry.path).append('\n');
            }
            for (String path : removals) plan.append('R').append(path).append('\n');
            InstallRecord.write(journal(), plan.toString());

            for (PackManifest.Entry entry : manifest.files) {
                hook.beforeMove(entry.path);
                File target = new File(filesDir, entry.path);
                if (target.exists()) move(target, new File(backup(), entry.path));
                move(new File(staging(), entry.path), target);
            }
            for (String path : removals) move(new File(filesDir, path), new File(backup(), path));

            // commit point
            move(journal(), committed());
            finish();
        } catch (IOException e) {
            recover();
            throw new GameDataException(Code.EXTRACTION, e.getMessage());
        }
    }

    /** Undoes an unfinished swap, or completes one that passed the commit point. */
    public void recover() throws GameDataException {
        try {
            if (committed().isFile()) {
                finish();
            } else if (journal().isFile()) {
                for (String line : InstallRecord.read(journal()).split("\n")) {
                    if (line.length() < 2) continue;
                    String path = line.substring(1);
                    if (!GamePaths.isAllowed(path)) continue;
                    File target = new File(filesDir, path);
                    File saved = new File(backup(), path);
                    if (saved.isFile()) {
                        if (target.exists() && !target.delete()) throw new IOException("cannot restore " + path);
                        move(saved, target);
                    } else if (line.charAt(0) == 'N' && !new File(staging(), path).exists() && target.exists()) {
                        if (!target.delete()) throw new IOException("cannot remove " + path);
                    }
                }
                if (!journal().delete()) throw new IOException("cannot remove journal");
                deleteTree(work);
            } else {
                deleteTree(work);
            }
        } catch (IOException e) {
            throw new GameDataException(Code.EXTRACTION, e.getMessage());
        }
    }

    private void finish() throws IOException {
        if (newRecord().isFile()) {
            InstallRecord.clear(filesDir);
            move(newRecord(), InstallRecord.file(filesDir));
        }
        deleteTree(work);
    }

    private static void mkdirs(File dir) throws IOException {
        if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
    }

    private static void move(File from, File to) throws IOException {
        mkdirs(to.getParentFile());
        if (!from.renameTo(to)) throw new IOException("cannot move " + from);
    }

    static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteTree(child);
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}
