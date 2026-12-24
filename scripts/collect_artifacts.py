#!/usr/bin/env python3
"""Collect built jars into CI artifact directories.

Replaces the fragile shell `mv`-by-glob logic that used to be duplicated in
.github/workflows/gradle.yml and release.yml. The selection rules reproduce
that logic exactly:

  * every module-*/build/libs/*.jar is considered;
  * *-sources.jar go to the sources directory;
  * *-dev.jar are excluded, EXCEPT the -all and -compat dev jars, which are
    included in the main directory in *addition* to their obfuscated
    counterparts (the original shell moved them out, deleted the other dev
    jars, then moved these back in);
  * *-all.jar are excluded (the shadow plugin's default classifier; the
    combined UniMixins jar is "+unimixins-all-..." and never ends in
    "-all.jar");
  * *-common-*.jar are excluded from the main directory (they are internal
    and shadowed into the other modules);
  * everything else goes to the main directory.

Unlike the shell version, missing categories are treated as warnings rather
than fatal glob failures, and two jars with the same file name coming from
different modules are a hard error instead of a silent overwrite.
"""

import argparse
import shutil
import sys
from pathlib import Path


def classify(jar_name):
    """Return 'sources', 'main' or 'exclude' for a jar file name."""
    if jar_name.endswith("-sources.jar"):
        return "sources"
    if jar_name.endswith("-dev.jar"):
        if "-all-" in jar_name or "-compat-" in jar_name:
            return "main"
        return "exclude"
    if jar_name.endswith("-all.jar"):
        # Shadow plugin default-classifier output (bundles the runtime
        # classpath incl. Minecraft); never a release artifact. The
        # combined jar is "+unimixins-all-<mcversion>-<version>.jar".
        return "exclude"
    if "-common-" in jar_name:
        return "exclude"
    return "main"


def select_artifacts(paths):
    """Split jar paths into (main, sources) lists, rejecting duplicate names."""
    main, sources = [], []
    seen = set()
    for path in paths:
        name = Path(path).name
        if name in seen:
            raise ValueError(
                "duplicate artifact name from different modules: " + name)
        seen.add(name)
        kind = classify(name)
        if kind == "main":
            main.append(Path(path))
        elif kind == "sources":
            sources.append(Path(path))
    return sorted(main, key=lambda p: p.name), sorted(sources, key=lambda p: p.name)


def _reset_dir(path):
    if path.exists():
        shutil.rmtree(path)
    path.mkdir(parents=True)


def collect(root, main_out, sources_out):
    root = Path(root)
    main_out = Path(main_out)
    sources_out = Path(sources_out)

    candidates = sorted(root.glob("module-*/build/libs/*.jar"))
    if not candidates:
        raise SystemExit(
            "collect_artifacts: no jars found under "
            + str(root / "module-*" / "build" / "libs")
            + " (did the Gradle build run?)")

    main, sources = select_artifacts(candidates)

    _reset_dir(main_out)
    _reset_dir(sources_out)
    for src in main:
        shutil.copy2(src, main_out / src.name)
        print("main     " + src.name)
    for src in sources:
        shutil.copy2(src, sources_out / src.name)
        print("sources  " + src.name)

    excluded = len(candidates) - len(main) - len(sources)
    print("collected {} main, {} sources ({} excluded) from {}".format(
        len(main), len(sources), excluded, root))
    if not main:
        raise SystemExit("collect_artifacts: no main artifacts selected")
    return main, sources


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--root", default=".",
                        help="repository root containing module-*/ (default: .)")
    parser.add_argument("--main-out", default="build/tmp/ci",
                        help="output directory for main jars (default: build/tmp/ci)")
    parser.add_argument("--sources-out", default="build/tmp/ci-sources",
                        help="output directory for sources jars (default: build/tmp/ci-sources)")
    args = parser.parse_args(argv)
    collect(args.root, args.main_out, args.sources_out)
    return 0


if __name__ == "__main__":
    sys.exit(main())
