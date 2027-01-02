# Developer usage

Releases are fully automatic in this fork: every push to any branch triggers the `Release` workflow, which computes the next numeric tag (`v<N>` after the highest existing one), builds both bytecode variants, and publishes a GitHub release named `UniMixins-All - v<N>` with two combined assets: `+UniMixins.All-v<N>.jar` (Java 8/default) and `+UniMixins.All-v<N>-jdk27.jar` (Java 27). Install only one of them. Pushing a tag manually also works (the pushed tag becomes the release version as-is), and a release can be cut on demand via the workflow's `workflow_dispatch` trigger. No manual tagging, drafts, or attaching assets are needed.

The release notes are generated from the commit subjects since the previous `v<N>` tag, so write commit subjects as the descriptions you want to see in the release table.

## Required companion mod: our LWJGL3ify fork

UniMixins must stay compatible with our LWJGL3ify fork: <https://github.com/Max-Haswell/LWJGL3ify> (branch `arena/dd7d2fbf-lwjgl3ify`, releases `v<N>`). It is the primary live-integration target for this fork: any UniMixins change touching startup - tweakers, transformer registration or exclusions, coremod `injectData` ordering, the GTNH early/late loader APIs, ASM package remapping - must be verified in a real client running the current LWJGL3ify release jar next to the new UniMixins build. (The LWJGL3ify mod jar version must also match its `forgePatches` library jar: v15 with the old patches jar broke the Pack200 redirect, v20 with it works.)

Integration points that must keep working:

- `Lwjgl3ifyCoremod` implements GTNH's `IEarlyMixinLoader`, and `GTNHMixinsCore` registers `mixins.lwjgl3ify.early.json` from it. The builders API the fork compiles against - `IMixins.getEarlyMixins`/`getLateMixins`, `MixinBuilder(String)`/`addExcludedMod`/`setPhase`, `TargetModBuilder` - is vendored in `module-gtnhmixins`; keep its signatures in sync with what the fork uses.
- `Lwjgl3ifyLateMixins` (`@LateMixin` + GTNH `ILateMixinLoader`) is discovered through FML's ASMData by `LateMixinOrchestrationMixin`.
- The fork transformer-excludes its own packages (`me.eigenraven.lwjgl3ify.mixins.` etc. in `Lwjgl3ifyRfbPlugin`) because its production mixin classes ship pre-remapped. The resulting `PACKAGE_TRANSFORMER_EXCLUSION` must not be treated as a failure or spam the log - `FilteringClassTracker` in our `MixinServiceLaunchWrapper` drops exactly that restriction and keeps `PACKAGE_CLASSLOADER_EXCLUSION`.
- The fork's RFB transformers redirect `java.util.jar.Pack200` (removed in JDK 14+) and patch FML's `ClassPatchManager`. Our `ASMRemapperTransformer` only remaps ASM package prefixes and must not interfere with those redirects.
- LWJGL3ify's relauncher tweaker manually loads its coremod and transformer-excludes the coremod class; tweaker construction order versus our `MixinTweaker` (including the launch-thread rename workaround) must keep working under RetroFuturaBootstrap.

An example mod showcasing the mod's various features is available in the `example-*` branches of the repo:
- [`example-fg-g4`](https://github.com/LegacyModdingMC/UniMixins/tree/example-fg-g4) - ForgeGradle-based build script with Gradle 4
- [`example-fg-g6`](https://github.com/LegacyModdingMC/UniMixins/tree/example-fg-g6) - ForgeGradle-based build script with Gradle 6

Below are instructions for migrating build scripts to use UniMixins.

## RetroFuturaGradle

The easiest way to use UniMixins is to use [GTNH's ExampleMod](https://github.com/GTNewHorizons/ExampleMod1.7.10), which has UniMixins integration built-in.

## ForgeGradle

Refer to the example mod's build script ([Gradle 4](https://github.com/LegacyModdingMC/UniMixins/blob/example-fg-g4/build.gradle#L79) | [Gradle 6](https://github.com/LegacyModdingMC/UniMixins/blob/example-fg-g6/build.gradle#L91)).

You can also depend on modules individually:

```gradle
dependencies {
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-mixin-1.7.10:$unimixinsVersion")
    
    // You don't need all the modules, only the ones your mod requires.
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-compat-1.7.10:$unimixinsVersion:dev")
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-spongemixins-1.7.10:$unimixinsVersion:dev")
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-mixinbooterlegacy-1.7.10:$unimixinsVersion:dev")
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-mixinextras-1.7.10:$unimixinsVersion:dev")
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-gtnhmixins-1.7.10:$unimixinsVersion:dev")
    implementation("com.github.LegacyModdingMC.UniMixins:unimixins-mixingasm-1.7.10:$unimixinsVersion:dev")
}
```

<details>
<summary>Testing info</summary>

If you want to depend on a local build, you need to use `io.github.legacymoddingmc.unimixins` instead of `com.github.LegacyModdingMC.UniMixins`.

And here's how you depend on the Very Optional modules (not published on Jitpack).
```gradle
    //implementation("io.github.legacymoddingmc.unimixins:unimixins-mixin-1.7.10-spongepowered:$unimixinsVersion")
    //implementation("io.github.legacymoddingmc.unimixins:unimixins-mixin-1.7.10-fabric:$unimixinsVersion")
    //implementation("io.github.legacymoddingmc.unimixins:unimixins-mixin-1.7.10-gtnh:$unimixinsVersion")
```

Note: If you are *not* using UniMix or GTNH's Mixin fork, you will need to add the compat module and set the `-Dunimixins.compat.hackClasspathModDiscovery=true` JVM flag, or Forge may fail to discover your mod or its dependencies.
</details>

## Tricks

### Hot swapping

Mixin hot swapping can be enabled in a similar way to how it works on [Fabric](https://fabricmc.net/wiki/tutorial:mixin_hotswaps). You just have to add the UniMixins jar (or the matching UniMix jar) as a java agent.

Here's a buildscript snippet that will set it up for you (tested with the GTNH ExampleMod):

```gradle
afterEvaluate {
    File uni = configurations.compileClasspath.findAll { it.name.contains("unimixins-all-") || it.name.contains("unimixins-mixin-") || it.name.contains("unimixins-0.") }.first()
    runClient {
        extraJvmArgs.add(
                '-javaagent:' + uni.getPath()
        )
    }
}
```

## Pitfalls

### Shaded ASM package name

Mods which depend on MixinBooterLegacy or GTNHMixins use the MixinBooterLegacy-style shaded ASM package name (`org.spongepowered.libraries.org.objectweb.asm`), whereas UniMix uses the legacy name (`org.spongepowered.asm.lib`). You will have to switch to the latter to make your mod compile.

```patch
-import org.spongepowered.libraries.org.objectweb.asm.tree.ClassNode;
+import org.spongepowered.asm.lib.tree.ClassNode;
```

### `--mods` hack

Some build scripts use the `--mods` program argument to add a duplicate of the mod in order to work around Mixin [preventing mixin mods on the class path from getting loaded as Forge mods.](https://github.com/SpongePowered/Mixin/issues/207) In UniMix and GTNH's Mixin fork, this issue was fixed, so this workaround should be removed since it only causes problems.

```patch
-       arguments += [
-               "--mods=../build/libs/$archivesBaseName-${version}.jar"
-       ]
```
