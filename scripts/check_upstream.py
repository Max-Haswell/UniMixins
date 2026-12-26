# Checks upstream repositories and warns if UniMixins is out of sync with them.
#
# A GitHub API token can be provided either in the GITHUB_TOKEN environmental
# variable, or the ~/.tokens/github file.
# Using one is not necessary, but doing so will greatly increase rate limits.
#
# Only the Python standard library is used, so this runs anywhere
# (CI included) without pip-installing anything.

import json
import os
import re
import sys
import urllib.request
from pathlib import Path

cachedGithubToken = None
foundUpdates = 0


def _httpGetText(url):
    headers = {"User-Agent": "UniMixins-check_upstream"}
    token = githubToken()
    if token:
        headers["Authorization"] = "Bearer " + token
    request = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(request, timeout=30) as response:
        return response.read().decode("utf-8", errors="replace")


def compareVersions(rootName, comparisons):
    for comparison in comparisons:
        name, a, b = comparison
        compareVersion(f"{rootName} ({name})", a, b)


def compareVersion(name, a, b, required=True):
    global foundUpdates

    upToDate = a == b
    if upToDate:
        return
    if required:
        print(f"{name}: Out of sync! ({a} << {b})")
        foundUpdates += 1
    else:
        # Intentionally pinned (see module-mixin/gradle.properties): report
        # the drift without failing, so the signal does not become noise.
        print(f"{name}: pinned, differs from upstream main (warning only) ({a} != {b})")


def property(text, propName):
    props = {}
    for line in text.splitlines():
        line = line.strip()
        if not line or line.startswith("#") or line.startswith("!"):
            continue
        if "=" in line:
            key, value = line.split("=", 1)
            props[key.strip()] = value.strip()
    if propName not in props:
        raise ValueError(
            f"property '{propName}' not found (available: {sorted(props)})")
    return props[propName]


def localFile(path):
    with open(path, "r", encoding="utf8") as f:
        return f.read()


def githubFile(ownerAndRepo, branch, path):
    return _httpGetText(f"https://raw.githubusercontent.com/{ownerAndRepo}/{branch}/{path}")


def stripBuildIdentifiers(ver):
    return ver.split("+")[0]


def version_key(tag):
    """Turn a version-ish tag into a tuple suitable for max() comparisons.

    Handles an optional leading "v" and an optional "prefix/" segment
    (e.g. "releases/0.8.7"), and compares numeric components numerically
    (so 2.1.13 > 2.1.9, unlike a plain lexicographic max).
    """
    core = tag.rsplit("/", 1)[-1]
    if core[:1] in ("v", "V"):
        core = core[1:]
    parts = []
    for piece in core.split("."):
        digits = ""
        for ch in piece:
            if ch.isdigit():
                digits += ch
            else:
                break
        parts.append(int(digits) if digits else 0)
    parts.extend([0] * (6 - len(parts)))
    return tuple(parts[:6])


def lastVersionTag(ownerAndRepo):
    # some repos are missing releases, so we have to check tags. we'll have to guess which tags are versions.
    # The git/refs API paginates (100 per page by default, ~30 without
    # per_page): repos with more tags than one page would silently hide
    # their newest tags from a single-page fetch, so walk all pages until
    # a short/empty page ends the list.
    tags = []
    page = 1
    while True:
        batch = githubApi(f"/repos/{ownerAndRepo}/git/refs/tags?per_page=100&page={page}")
        if not batch:
            break
        tags.extend(tag["ref"][len("refs/tags/"):] for tag in batch)
        if len(batch) < 100:
            break
        page += 1
    candidates = [tag for tag in tags if isProbablyAVersion(tag)]
    if not candidates:
        raise Exception(f"No version-like tags found for {ownerAndRepo}: {tags}")
    return max(candidates, key=version_key)


def isProbablyAVersion(tag):
    return bool(re.match("(v|V)?\\d.*", tag) or re.search("/(v|V)?\\d", tag))


def creditsSources(moduleName):
    sources = [line.split(": ")[-1] for line in localFile(moduleName + "/CREDITS").splitlines() if line.startswith("Source: ")]
    out = []

    for source in sources:
        pattern = re.compile("https://github.com/(.+?)/(.+?)/tree/(.+)")
        match = pattern.match(source)
        if match:
            owner, repo, commitish = match.groups()
            ownerAndRepo = f"{owner}/{repo}"
            out.append([ownerAndRepo, commitish, lastVersionTag(ownerAndRepo)])
        else:
            raise Exception("Unknown source: " + source)

    return out


def githubMainBranch(ownerAndRepo):
    return githubApi(f"/repos/{ownerAndRepo}")["default_branch"]


def githubHash(ownerAndRepo, commitish):
    return githubApi(f"/repos/{ownerAndRepo}/commits/{commitish}")["commit"]["tree"]["sha"]


def githubApi(path):
    return json.loads(_httpGetText(f"https://api.github.com{path}"))


def githubToken():
    global cachedGithubToken
    if cachedGithubToken is None:
        tokenFile = Path.home() / ".tokens" / "github"
        if tokenFile.is_file():
            with open(tokenFile, "r", encoding="utf8") as f:
                cachedGithubToken = f.read().strip()
        else:
            cachedGithubToken = os.environ.get("GITHUB_TOKEN") or ""
    return cachedGithubToken


def main():
    if not Path("module-mixin").is_dir():
        print('''
    This script needs to be run from the root of the repository, e.g.:
        python3 scripts/check_upstream.py
''', file=sys.stderr)
        return 2

    compareVersion("Mixin (SpongePowered)",
        property(localFile("module-mixin/gradle.properties"), "spongepoweredMixinVersion"),
        property(githubFile("SpongePowered/Mixin", "master", "gradle.properties"), "buildVersion"))

    compareVersion("Mixin (Fabric)",
        stripBuildIdentifiers(property(localFile("module-mixin/gradle.properties"), "fabricMixinVersion")),
        property(githubFile("FabricMC/Mixin", "main", "gradle.properties"), "buildVersion"),
        required=False)

    compareVersion("Mixin (UniMix)",
        stripBuildIdentifiers(property(localFile("module-mixin/gradle.properties"), "unimixMixinVersion")),
        property(githubFile("LegacyModdingMC/UniMix", "main", "gradle.properties"), "buildVersion"))

    compareVersions("GTNHMixins",
        creditsSources("module-gtnhmixins"))

    compareVersions("MixinBooterLegacy",
        creditsSources("module-mixinbooterlegacy"))

    compareVersion("MixinExtras",
        property(localFile("module-mixinextras/gradle.properties"), "mixinExtrasVersion"),
        lastVersionTag("LlamaLad7/MixinExtras"))

    compareVersions("Mixingasm",
        creditsSources("module-mixingasm"))

    compareVersions("SpongeMixins",
        creditsSources("module-spongemixins"))

    if not foundUpdates:
        print("All modules up to date.")
        return 0

    print()
    print(foundUpdates, f"repositor{'y is' if foundUpdates == 1 else 'ies are'} out of sync.")
    return 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as e:
        # Network/API failures are errors (exit 2), distinct from
        # "out of sync" (exit 1) and "all up to date" (exit 0).
        print(f"check_upstream: error: {e}", file=sys.stderr)
        sys.exit(2)
