package com.sampmobile.launcher.gamedata;

import com.sampmobile.launcher.utils.GameDataImporter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Which relative paths a downloaded package may write. */
final class GamePaths {
    private static final List<String> ROOTS = Arrays.asList("samp", "anim", "audio", "data", "models", "texdb");

    private GamePaths() {}

    static boolean isSafe(String path) {
        if (path == null || path.isEmpty() || path.startsWith("/") || path.endsWith("/")
                || path.indexOf('\\') >= 0 || path.indexOf(':') >= 0) {
            return false;
        }
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) < 0x20) return false;
        }
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) return false;
        }
        return true;
    }

    /** Safe, inside a game folder, and not one of the user's own files. */
    static boolean isAllowed(String path) {
        if (!isSafe(path) || GameDataImporter.shouldPreserveExisting(path)) return false;
        String low = path.toLowerCase(Locale.US);
        int slash = low.indexOf('/');
        return slash < 0 ? low.equals("stream.ini") : ROOTS.contains(low.substring(0, slash));
    }
}
