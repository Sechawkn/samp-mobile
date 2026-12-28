package com.sampmobile.launcher.gamedata;

import com.sampmobile.launcher.utils.GameDataImporter;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Tells which game data is present and whether it is intact. */
public final class GameDataStatus {
    public enum Kind { MISSING, LITE, FULL, MANUAL, DAMAGED }

    public final Kind kind;
    /** Missing or damaged files. */
    public final List<String> problems;
    /** The package the record names, also when damaged; null without a record. */
    public final PackageType recorded;

    private GameDataStatus(Kind kind, List<String> problems, PackageType recorded) {
        this.kind = kind;
        this.problems = problems;
        this.recorded = recorded;
    }

    public boolean playable() {
        return kind == Kind.LITE || kind == Kind.FULL || kind == Kind.MANUAL;
    }

    /**
     * @param verifyHashes false checks presence and size only (fast, for app start);
     *                     true also reads every file (check and repair)
     */
    public static GameDataStatus inspect(File filesDir, boolean verifyHashes) {
        InstallRecord record = InstallRecord.load(filesDir);
        List<String> problems = new ArrayList<>(GameDataImporter.findMissingCoreFiles(filesDir));
        if (record == null) {
            return new GameDataStatus(problems.isEmpty() ? Kind.MANUAL : Kind.MISSING, problems, null);
        }
        for (PackManifest.Entry entry : record.files) {
            File file = new File(filesDir, entry.path);
            boolean ok = file.isFile() && file.length() == entry.size;
            if (ok && verifyHashes) {
                try {
                    ok = Hashes.of(file).equals(entry.sha256);
                } catch (IOException e) {
                    ok = false;
                }
            }
            if (!ok && !problems.contains(entry.path)) problems.add(entry.path);
        }
        Kind kind = !problems.isEmpty() ? Kind.DAMAGED
                : record.type == PackageType.FULL ? Kind.FULL : Kind.LITE;
        return new GameDataStatus(kind, problems, record.type);
    }
}
