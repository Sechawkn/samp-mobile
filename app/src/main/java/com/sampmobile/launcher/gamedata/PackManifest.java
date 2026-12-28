package com.sampmobile.launcher.gamedata;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Description of one downloadable package (lite.json / full.json). */
public final class PackManifest {
    public static final int FORMAT = 1;
    private static final long MAX_BYTES = 20L * 1024 * 1024 * 1024;

    public static final class Part {
        public final String url;
        public final long size;
        public final String sha256;

        Part(String url, long size, String sha256) {
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    public static final class Entry {
        public final String path;
        public final long size;
        public final String sha256;

        Entry(String path, long size, String sha256) {
            this.path = path;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    public final PackageType type;
    public final String version;
    public final List<Part> parts;
    public final List<Entry> files;
    public final long downloadSize;
    public final long installedSize;

    private PackManifest(PackageType type, String version, List<Part> parts, List<Entry> files) {
        this.type = type;
        this.version = version;
        this.parts = Collections.unmodifiableList(parts);
        this.files = Collections.unmodifiableList(files);
        long download = 0;
        for (Part part : parts) download += part.size;
        long installed = 0;
        for (Entry file : files) installed += file.size;
        downloadSize = download;
        installedSize = installed;
    }

    /**
     * @param manifestUrl  used to resolve relative part URLs
     * @param requireHttps false only in tests
     * @param requiredCore files every package must contain
     */
    public static PackManifest parse(String json, String manifestUrl, PackageType expected,
                                     boolean requireHttps, List<String> requiredCore) throws GameDataException {
        try {
            Map<?, ?> root = (Map<?, ?>) Json.parse(json);
            if (number(root, "format") != FORMAT) throw bad("unsupported format");
            if (PackageType.fromId(text(root, "package")) != expected) throw bad("wrong package");

            List<Part> parts = new ArrayList<>();
            for (Object item : (List<?>) root.get("parts")) {
                Map<?, ?> part = (Map<?, ?>) item;
                URI url = URI.create(manifestUrl).resolve(text(part, "url"));
                String scheme = String.valueOf(url.getScheme()).toLowerCase(Locale.US);
                if (!scheme.equals("https") && (requireHttps || !scheme.equals("http"))) throw bad("URL is not HTTPS");
                parts.add(new Part(url.toString(), size(part), hash(part)));
            }

            List<Entry> files = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Object item : (List<?>) root.get("files")) {
                Map<?, ?> file = (Map<?, ?>) item;
                String path = text(file, "path");
                if (!GamePaths.isAllowed(path)) throw new GameDataException(GameDataException.Code.UNSAFE_PATH, path);
                // Android's shared storage ignores case, so these would be the same file.
                if (!seen.add(path.toLowerCase(Locale.US))) throw bad("duplicate " + path);
                files.add(new Entry(path, size(file), hash(file)));
            }
            if (parts.isEmpty() || files.isEmpty()) throw bad("empty package");

            for (String core : requiredCore) {
                if (!seen.contains(core.toLowerCase(Locale.US))) throw bad("missing " + core);
            }
            boolean sfx = false;
            boolean streams = false;
            for (String path : seen) {
                sfx |= path.startsWith("audio/sfx/");
                streams |= path.startsWith("audio/streams/");
            }
            if (expected == PackageType.FULL && !(sfx && streams)) throw bad("Full package has no SFX/STREAMS audio");
            if (expected == PackageType.LITE && (sfx || streams)) throw bad("Lite package contains full audio");

            return new PackManifest(expected, text(root, "version"), parts, files);
        } catch (GameDataException e) {
            throw e;
        } catch (RuntimeException e) {
            throw bad(e.getMessage());
        }
    }

    private static GameDataException bad(String detail) {
        return new GameDataException(GameDataException.Code.BAD_MANIFEST, detail);
    }

    private static String text(Map<?, ?> map, String key) throws GameDataException {
        Object value = map.get(key);
        if (!(value instanceof String) || ((String) value).isEmpty()) throw bad("missing " + key);
        return (String) value;
    }

    private static long number(Map<?, ?> map, String key) throws GameDataException {
        Object value = map.get(key);
        if (!(value instanceof Long)) throw bad("missing " + key);
        return (Long) value;
    }

    private static long size(Map<?, ?> map) throws GameDataException {
        long size = number(map, "size");
        if (size < 0 || size > MAX_BYTES) throw bad("size out of range");
        return size;
    }

    private static String hash(Map<?, ?> map) throws GameDataException {
        String hash = text(map, "sha256").toLowerCase(Locale.US);
        if (!hash.matches("[0-9a-f]{64}")) throw bad("invalid sha256");
        return hash;
    }
}
