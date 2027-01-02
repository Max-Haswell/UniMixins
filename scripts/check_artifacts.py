#!/usr/bin/env python3
"""Check class-file versions in collected jar artifacts.

The Java 8 variant must not contain classes newer than major 52. The Java 27
variant may contain major 71 classes, but its combined jar must actually
contain at least one of them; common/compat may intentionally remain at 52.
"""

import argparse
import glob
import os
import zipfile


CLASS_MAGIC = bytes.fromhex("cafebabe")


def _annotation_text(text):
    return text.replace("%", "%25").replace("\n", "%0A").replace("\r", "%0D")


def inspect_jar(path, max_major):
    """Return (summary, majors, errors) for one jar."""
    errors = []
    majors = set()
    with zipfile.ZipFile(path) as jar:
        names = jar.namelist()
        for name in names:
            if not name.endswith(".class"):
                continue
            data = jar.read(name)
            if len(data) < 8 or data[:4] != CLASS_MAGIC:
                errors.append(f"{os.path.basename(path)}:{name} (invalid class header)")
                continue
            major = int.from_bytes(data[6:8], "big")
            majors.add(major)
            if major > max_major:
                errors.append(
                    f"{os.path.basename(path)}:{name} (major {major}, maximum {max_major})"
                )
        minecraft_entries = sum(1 for name in names if name.startswith("net/minecraft/"))
    summary = (
        f"{os.path.basename(path)}: {os.path.getsize(path)} bytes, "
        f"{len(names)} entries, {minecraft_entries} minecraft entries, "
        f"class majors {sorted(majors)}"
    )
    return summary, majors, errors


def check_directory(directory, max_major, require_major=None):
    """Check all jars in directory, raising ValueError on incompatibility."""
    paths = sorted(glob.glob(os.path.join(str(directory), "*.jar")))
    if not paths:
        raise ValueError(f"no jars found in {directory}")

    lines = []
    errors = []
    combined_seen = False
    for path in paths:
        summary, majors, jar_errors = inspect_jar(path, max_major)
        lines.append(summary)
        errors.extend(jar_errors)
        if "-all-" in os.path.basename(path):
            combined_seen = True
            if require_major is not None and require_major not in majors:
                errors.append(
                    f"{os.path.basename(path)}: no class with required major {require_major}"
                )

    if require_major is not None and not combined_seen:
        errors.append(f"no combined -all jar found in {directory}")

    text = _annotation_text("; ".join(lines))
    print(f"::warning title=artifact-contents::{text}")
    if errors:
        detail = "; ".join(errors[:20])
        if len(errors) > 20:
            detail += f"; ... and {len(errors) - 20} more"
        raise ValueError("Java bytecode check failed: " + detail)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--directory", default="build/tmp/ci")
    parser.add_argument("--max-major", type=int, default=52)
    parser.add_argument(
        "--require-major",
        type=int,
        default=None,
        help="require this major in every combined -all jar",
    )
    args = parser.parse_args(argv)
    try:
        check_directory(args.directory, args.max_major, args.require_major)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        raise SystemExit(str(exc))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
