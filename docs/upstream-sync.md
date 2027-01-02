# Syncing a new UniMixins release into this fork

This fork is based on upstream
[LegacyModdingMC/UniMixins](https://github.com/LegacyModdingMC/UniMixins).
The exact upstream release currently synced is recorded in
[`upstream-version.txt`](../upstream-version.txt).

## Detection

`.github/workflows/upstream-check.yml` runs weekly (and on manual dispatch):

* `scripts/check_upstream.py` — checks that the *vendored dependencies*
  (GTNHMixins, MixinBooterLegacy, Mixingasm, SpongeMixins, MixinExtras,
  Mixin forks) have not moved past the snapshots recorded in each module's
  `CREDITS` / `gradle.properties`.
* `scripts/check_unimixins_release.py` — checks whether UniMixins itself has
  a newer release tag than `upstream-version.txt`. It exits non-zero when an
  update is available, which fails the workflow and alerts maintainers.

It can also be run manually from the repository root:

```sh
python3 scripts/check_unimixins_release.py
```

> Note: these checks **detect and report** updates; they do not apply them
> automatically. Porting an upstream release into a diverged fork needs a
> merge with conflict resolution and a test pass (below), so it is done as a
> reviewed change set, not by unattended automation.

## Porting a new upstream release

1. Fetch upstream and look at what changed:

   ```sh
   git remote add upstream https://github.com/LegacyModdingMC/UniMixins.git # once
   git fetch upstream --tags
   git log --oneline <old-version>..upstream/<new-version>
   git diff --stat <old-version>..<new-version>
   ```

2. Merge/cherry-pick the upstream changes into the working branch. Expect
   conflicts in areas where this fork diverged from upstream — re-apply this
   fork's fixes on top of the new code rather than discarding either side:

   * `module-all/.../AllCore.java` (robust embedded-plugin parsing, no `newInstance()`)
   * `module-common` config/sanitycheck code (logging instead of `printStackTrace`,
     `PropertyToken` first-`=` split) and the unit tests under `src/test`
   * `MinecraftURLClassPath` deduplication (canonical implementation in
     `io.github.legacymoddingmc.unimixins.common.classpath`, thin facades in the
     GTNH/SpongeMixins packages; see both modules' `CREDITS`)
   * `module-gtnhmixins` debug logging in `GTNHMixinsCore`, constructor
     instantiation in the late-mixin loaders
   * root `build.gradle` (`copyLicenseFiles` task), `publish/build.gradle`
     (pinned Minotaur), `.github/workflows/*`, `scripts/*`

3. If upstream bumped any vendored snapshot, update that module's `CREDITS`
   (source URL/tag and the list of modifications, per `README.md`
   "Contributing") and its `gradle.properties` pins, and keep the comments
   explaining which version is the UniMixins packaging version vs upstream.

4. Update `upstream-version.txt` to the new release tag.

5. Verify before publishing:

   ```sh
   python3 -m unittest discover -s scripts
   ./gradlew build   # JDK 27 daemon + Java 8 compilation toolchain, includes the unit tests
   ./gradlew clean build -PbytecodeTarget=27   # optional Java 27 bytecode variant
   ```

   Then run through the manual test mods in [testing.md](testing.md)
   (Hodgepodge, BugTorch, GregTech 6, …) in a real 1.7.10 instance — the
   mixin/ASM behaviour cannot be fully covered by unit tests.

6. Ship it the usual way for this fork: just push - the `Release`
   workflow automatically cuts the next `v<N>` release (see
   `docs/developer-usage.md`).
