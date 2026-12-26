package io.github.legacymoddingmc.unimixins.common.classpath;

import com.google.common.io.Files;
import io.github.legacymoddingmc.unimixins.common.sanitycheck.JarPrefixMatcher;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Canonical implementation of the Minecraft URL classpath utilities.
 *
 * <p>This is the single implementation shared by the {@code com.gtnewhorizon.gtnhmixins}
 * and {@code ru.timeconqueror.spongemixins} compatibility facades (which are kept as
 * thin delegating wrappers for API/binary compatibility, and relocated into each
 * module's own {@code *.repackage.common} by the shadow plugin). Previously the full
 * implementation was copy-pasted into both modules and had to be kept in sync manually.
 */
public final class MinecraftURLClassPath {

    private static final Logger LOGGER = LogManager.getLogger("unimixins");

    private MinecraftURLClassPath() {
    }

    private static Path modDirectoryPath() {
        File minecraftHome = Launch.minecraftHome;
        return minecraftHome == null ? null : new File(minecraftHome, "mods/").toPath();
    }

    private static boolean isExactJarName(String filename, String jarname) {
        return jarname != null && Files.getNameWithoutExtension(filename).equalsIgnoreCase(jarname);
    }

    /**
     * Boundary-aware jar name match: either an exact name, or the searched name
     * immediately followed by a separator ('-', '_', '.', ' ') - e.g. "OptiFine"
     * matches "OptiFine_1.7.10_HD_U.jar" but not "OptiFineHelper.jar".
     */
    private static boolean jarNameMatches(String filename, String jarname) {
        if (jarname == null || jarname.isEmpty()) {
            return false;
        }
        final String base = Files.getNameWithoutExtension(filename);
        if (base.equalsIgnoreCase(jarname)) {
            return true;
        }
        if (base.length() <= jarname.length() || !base.regionMatches(true, 0, jarname, 0, jarname.length())) {
            return false;
        }
        final char next = base.charAt(jarname.length());
        return next == '-' || next == '_' || next == '.' || next == ' ';
    }

    /**
     * Get a jar within the minecraft mods directory
     */
    @SuppressWarnings("All")
    public static File getJarInModPath(final String jarname) {
        Path modDirectory = modDirectoryPath();
        if (modDirectory == null) {
            return null;
        }
        try (Stream<Path> stream = java.nio.file.Files.walk(modDirectory)) {
            List<Path> matches = stream
                .filter(p -> {
                    final String filename = p.toString();
                    final String extension = Files.getFileExtension(filename);

                    return jarNameMatches(filename, jarname) && ("jar".equalsIgnoreCase(extension) || "litemod".equalsIgnoreCase(extension));
                })
                .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                .collect(Collectors.toList());
            // Deterministic choice: prefer an exact name match, else the first match in sorted order
            for (Path p : matches) {
                if (isExactJarName(p.toString(), jarname)) {
                    return p.toFile();
                }
            }
            return matches.isEmpty() ? null : matches.get(0).toFile();
        } catch (IOException e) {
            LOGGER.warn("Failed to search for jar '{}' in mods directory {}", jarname, modDirectory, e);
            return null;
        }
    }

    /**
     * Returns true if the given mod is found within the class path; generally useful for identifying if a mod has been loaded
     * while running in dev due to a compile dependency
     */
    @SuppressWarnings("All")
    public static boolean findJarInClassPath(final String jarname) {
        for (URL url : Launch.classLoader.getURLs()) {
            // URL file names are percent-encoded ("My%20Mod.jar"): decode so
            // the boundary-aware name match sees the real jar name.
            final String filename = JarPrefixMatcher.decodePercentEscapes(url.getFile());
            final String extension = Files.getFileExtension(filename);

            if (jarNameMatches(filename, jarname) && ("jar".equalsIgnoreCase(extension) || "litemod".equalsIgnoreCase(extension))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a Jar to the Minecraft URL ClassPath
     *  - Needed when using mixins on classes outside of Minecraft or other coremods
     */
    public static void addJar(File pathToJar) throws Exception {
        final LaunchClassLoader loader = Launch.classLoader;
        final URL url = pathToJar.toURI().toURL();
        final List<URL> sources = loader.getSources();
        final int sizeBefore = sources.size();
        loader.addURL(url);
        // Act as-if we only added the mod to ucp: drop exactly the entry addURL appended.
        // (addURL may de-duplicate an already-present URL instead of appending;
        //  blindly removing the last source would then delete an unrelated entry.)
        if (sources.size() > sizeBefore) {
            final int idx = sources.lastIndexOf(url);
            if (idx >= sizeBefore) {
                sources.remove(idx);
            }
        }
    }
}
