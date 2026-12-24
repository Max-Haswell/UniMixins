package io.github.legacymoddingmc.unimixins.common.classpath;

import com.google.common.io.Files;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;
import java.util.List;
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
            return stream
                .filter(p -> {
                    final String filename = p.toString();
                    final String extension = Files.getFileExtension(filename);

                    return Files.getNameWithoutExtension(filename).contains(jarname) && ("jar".equals(extension) || "litemod".equals(extension));
                })
                .map(Path::toFile)
                .findFirst()
                .orElse(null);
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
            final String filename = url.getFile();
            final String extension = Files.getFileExtension(filename);

            if (Files.getNameWithoutExtension(filename).contains(jarname) && ("jar".equals(extension) || "litemod".equals(extension))) {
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
        loader.addURL(pathToJar.toURI().toURL());
        // Act as-if we only added the mod to ucp
        List<URL> sources = loader.getSources();
        if (!sources.isEmpty()) {
            sources.remove(sources.size() - 1);
        }
    }
}
