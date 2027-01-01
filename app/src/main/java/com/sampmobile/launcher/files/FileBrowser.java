package com.sampmobile.launcher.files;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** File operations confined to one root folder. Plain Java, so it is unit-testable. */
public final class FileBrowser {

    private final File root;

    public FileBrowser(File root) {
        this.root = root;
    }

    public File root() {
        return root;
    }

    /** True when the entry is the root or lies under it; the entry itself may be a symlink. */
    public boolean contains(File file) {
        try {
            String base = root.getCanonicalPath();
            if (file.equals(root)) return true;
            File parent = file.getParentFile();
            if (parent == null || file.getName().equals("..") || file.getName().equals(".")) return false;
            String path = parent.getCanonicalPath();
            return path.equals(base) || path.startsWith(base + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    /** Folders first, then by name; {@code query} filters names, ignoring case. */
    public List<File> list(File dir, String query) {
        List<File> result = new ArrayList<>();
        File[] children = contains(dir) ? dir.listFiles() : null;
        if (children == null) return result;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        for (File f : children) {
            if (q.isEmpty() || f.getName().toLowerCase(Locale.ROOT).contains(q)) result.add(f);
        }
        Collections.sort(result, (a, b) -> a.isDirectory() != b.isDirectory()
                ? (a.isDirectory() ? -1 : 1)
                : a.getName().compareToIgnoreCase(b.getName()));
        return result;
    }

    public static boolean isValidName(String name) {
        return name != null && !name.trim().isEmpty() && !name.equals(".") && !name.equals("..")
                && name.indexOf('/') < 0 && name.indexOf('\\') < 0 && name.indexOf('\0') < 0;
    }

    public boolean createFolder(File dir, String name) {
        if (!isValidName(name) || !contains(dir)) return false;
        return new File(dir, name.trim()).mkdir();
    }

    public boolean rename(File file, String name) {
        if (!isValidName(name) || file.equals(root) || !contains(file)) return false;
        File target = new File(file.getParentFile(), name.trim());
        return !target.exists() && file.renameTo(target);
    }

    public boolean delete(File file) {
        if (file.equals(root) || !contains(file)) return false;
        return deleteTree(file);
    }

    private static boolean deleteTree(File file) {
        // a symlinked folder is removed as a link: its target is not ours to delete
        if (!isLink(file)) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteTree(child);
            }
        }
        return file.delete();
    }

    // java.nio.file needs API 26 and the app supports 24, so links are told apart by their canonical path
    private static boolean isLink(File file) {
        try {
            File parent = file.getParentFile().getCanonicalFile();
            File here = new File(parent, file.getName());
            return !here.getCanonicalFile().equals(here);
        } catch (IOException e) {
            return true; // unreadable: do not walk into it
        }
    }

    /** A name in {@code dir} that does not overwrite anything: "a.txt", then "a (2).txt", ... */
    public File freeName(File dir, String name) {
        File target = new File(dir, name);
        int dot = name.lastIndexOf('.');
        String stem = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; target.exists(); i++) target = new File(dir, stem + " (" + i + ")" + ext);
        return target;
    }

    /** Copies a stream into a new file of {@code dir}; a failed copy leaves nothing behind. */
    public File importStream(File dir, String name, InputStream in) throws IOException {
        if (!isValidName(name) || !contains(dir)) throw new IOException("invalid name: " + name);
        File target = freeName(dir, name);
        File part = freeName(dir, target.getName() + ".importing");
        try {
            try (OutputStream out = new FileOutputStream(part)) {
                byte[] buffer = new byte[65536];
                int n;
                while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
            }
            if (!part.renameTo(target)) throw new IOException("cannot save " + name);
        } finally {
            if (part.exists()) part.delete();
        }
        return target;
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
    }
}
