#!/usr/bin/env python3
"""Check whether LegacyModdingMC/UniMixins has released a version newer
than the one synced into this fork (see upstream-version.txt).

Used by the weekly upstream-check workflow. Exit codes:
  0 - this fork is in sync with the latest upstream release
  1 - a newer upstream release exists (see docs/upstream-sync.md to port it)
  2 - error (network, missing file, ...)

Only the Python standard library is used.
"""

import argparse
import sys
from pathlib import Path

from check_upstream import isProbablyAVersion, lastVersionTag, version_key

UPSTREAM_REPO = "LegacyModdingMC/UniMixins"
DEFAULT_CURRENT_FILE = "upstream-version.txt"


def normalize_version(tag):
    """'v1.2.3' / 'releases/1.2.3' / '1.2.3' -> '1.2.3'"""
    core = tag.rsplit("/", 1)[-1]
    if core[:1] in ("v", "V"):
        core = core[1:]
    return core


def latest_tag_name(tag_names):
    """Pick the numerically greatest version-like tag from a list of names."""
    candidates = [t for t in tag_names if isProbablyAVersion(t)]
    if not candidates:
        raise ValueError("no version-like tags in: %r" % (tag_names,))
    return max(candidates, key=version_key)


def is_newer(latest, current):
    return version_key(normalize_version(latest)) > version_key(
        normalize_version(current))


def read_current_version(path):
    for line in Path(path).read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line and not line.startswith("#"):
            return line
    raise ValueError(f"no version found in {path}")


def fetch_latest_tag(owner_and_repo):
    # Reuse check_upstream's paginated tag walk: a single /tags page
    # (per_page=100) could silently miss the newest tag once a repo has
    # more than one page of tags.
    return lastVersionTag(owner_and_repo)


def repo_root():
    return Path(__file__).resolve().parent.parent


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--repo", default=UPSTREAM_REPO,
                        help=f"upstream GitHub repo (default: {UPSTREAM_REPO})")
    parser.add_argument("--current-file",
                        default=str(repo_root() / DEFAULT_CURRENT_FILE),
                        help=f"file with the synced version (default: {DEFAULT_CURRENT_FILE})")
    parser.add_argument("--current-version",
                        help="override the synced version instead of reading the file")
    args = parser.parse_args(argv)

    current = args.current_version or read_current_version(args.current_file)
    latest = fetch_latest_tag(args.repo)

    print(f"synced version: {normalize_version(current)}")
    print(f"latest {args.repo} release: {normalize_version(latest)}")

    if is_newer(latest, current):
        print()
        print(f"UPDATE AVAILABLE: {normalize_version(latest)} is newer than "
              f"{normalize_version(current)}.")
        print("See docs/upstream-sync.md for how to port it into this fork.")
        return 1

    print("Up to date.")
    return 0


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as e:
        print(f"check_unimixins_release: error: {e}", file=sys.stderr)
        sys.exit(2)
