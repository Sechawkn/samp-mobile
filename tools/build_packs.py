#!/usr/bin/env python3
"""Turn a full game-data folder into the Lite and Full download packages.

Input: the files/ directory made by `tools/build_gamedata.py --keep-audio`.
Output: lite.json, full.json and their .zip parts. Upload all of them to the same
folder of an HTTPS server and enter that folder's address in the launcher.

Only distribute game files you have the right to distribute.
"""
import argparse
import hashlib
import json
import sys
import zipfile
from pathlib import Path

from build_gamedata import MINIMAL_AUDIO_CONFIG

ROOTS = {"samp", "anim", "audio", "data", "models", "texdb"}
USER_FILES = {"samp/settings.json", "servers.json", "recent.json"}


def is_game_file(rel):
    low = rel.lower()
    if low in USER_FILES or low.startswith("logcat/"):
        return False
    return low == "stream.ini" or ("/" in low and low.split("/")[0] in ROOTS)


def in_lite(rel):
    low = rel.lower()
    if not low.startswith("audio/"):
        return True
    return low.startswith("audio/config/") and low.rsplit("/", 1)[1] in MINIMAL_AUDIO_CONFIG


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def build(src, out, name, files, version, part_size):
    groups, size = [[]], 0
    for rel in files:
        length = (src / rel).stat().st_size
        if groups[-1] and size + length > part_size:
            groups.append([])
            size = 0
        groups[-1].append(rel)
        size += length

    parts = []
    for number, group in enumerate(groups, 1):
        target = out / f"{name}-{version}-{number:02d}.zip"
        with zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED, allowZip64=True) as z:
            for rel in group:
                z.write(src / rel, rel)
        parts.append({"url": target.name, "size": target.stat().st_size, "sha256": sha256(target)})

    entries = [{"path": rel, "size": (src / rel).stat().st_size, "sha256": sha256(src / rel)}
               for rel in files]
    manifest = {"format": 1, "package": name, "version": version, "parts": parts, "files": entries}
    (out / f"{name}.json").write_text(json.dumps(manifest, indent=1), encoding="utf-8")
    total = sum(p["size"] for p in parts)
    print(f"{name}: {len(files)} files, {len(parts)} part(s), {total / 1048576:.1f} MB download")


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("source", type=Path, help="files/ directory with full audio")
    ap.add_argument("output", type=Path)
    ap.add_argument("--version", required=True, help="for example 1.0")
    ap.add_argument("--part-mb", type=int, default=256, help="maximum uncompressed MB per part")
    args = ap.parse_args()

    files = sorted(rel for rel in (p.relative_to(args.source).as_posix()
                                   for p in args.source.rglob("*") if p.is_file())
                   if is_game_file(rel))
    for needed in ("audio/sfx/", "audio/streams/"):
        if not any(f.lower().startswith(needed) for f in files):
            sys.exit(f"No files under {needed} - build the source with --keep-audio")
    args.output.mkdir(parents=True, exist_ok=True)
    part_size = args.part_mb * 1024 * 1024
    build(args.source, args.output, "lite", [f for f in files if in_lite(f)], args.version, part_size)
    build(args.source, args.output, "full", files, args.version, part_size)


if __name__ == "__main__":
    main()
