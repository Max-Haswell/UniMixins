package com.gtnewhorizon.gtnhmixins;

import java.io.File;

/**
 * Compatibility facade kept for API/binary compatibility with GTNHMixins.
 * The actual implementation lives in module-common
 * ({@code io.github.legacymoddingmc.unimixins.common.classpath.MinecraftURLClassPath},
 * relocated by shadow into {@code unimixins.gtnhmixins.repackage.common}) and is
 * shared with the SpongeMixins module; previously a full copy of the implementation
 * was vendored in both modules.
 */
public final class MinecraftURLClassPath {

    private MinecraftURLClassPath() {
    }

    /**
     * Get a jar within the minecraft mods directory
     */
    public static File getJarInModPath(final String jarname) {
        return io.github.legacymoddingmc.unimixins.common.classpath.MinecraftURLClassPath.getJarInModPath(jarname);
    }

    /**
     * Returns true if the given mod is found within the class path; generally useful for identifying if a mod has been loaded
     * while running in dev due to a compile dependency
     */
    public static boolean findJarInClassPath(final String jarname) {
        return io.github.legacymoddingmc.unimixins.common.classpath.MinecraftURLClassPath.findJarInClassPath(jarname);
    }

    /**
     * Adds a Jar to the Minecraft URL ClassPath
     *  - Needed when using mixins on classes outside of Minecraft or other coremods
     */
    public static void addJar(File pathToJar) throws Exception {
        io.github.legacymoddingmc.unimixins.common.classpath.MinecraftURLClassPath.addJar(pathToJar);
    }
}
