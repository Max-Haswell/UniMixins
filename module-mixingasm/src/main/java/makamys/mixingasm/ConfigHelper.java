package makamys.mixingasm;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.launchwrapper.Launch;

public class ConfigHelper {
    
    private final String MODID;
    private final Logger LOGGER;
    
    public ConfigHelper(String modid) {
        this.MODID = modid;
        this.LOGGER = LogManager.getLogger(MODID);
    }
    
    public Path getDefaultConfigFilePath(Path relPath) throws IOException {
        String resourceRelPath = Paths.get("assets/" + MODID + "/default_config/").resolve(relPath).toString().replace('\\', '/');
        URL resourceURL = new Object() { }.getClass().getEnclosingClass().getClassLoader().getResource(resourceRelPath);

        if(resourceURL == null) {
            // Missing bundled default: fail with IOException (which callers
            // handle) instead of an uncaught NullPointerException.
            throw new IOException("Missing default config resource: " + resourceRelPath);
        }

        switch(resourceURL.getProtocol()) {
        case "jar":
            String urlString = resourceURL.getPath();
            int lastExclamation = urlString.lastIndexOf('!');
            if (lastExclamation < 0) {
                // A jar: URL without the "!/entry" separator would make the
                // substring below throw StringIndexOutOfBoundsException -
                // a runtime error the IOException handling in
                // createDefaultConfigFileIfMissing cannot catch, aborting
                // startup instead of degrading to "no default config".
                throw new IOException("Malformed jar URL for default config resource " + resourceRelPath + ": " + resourceURL);
            }
            String newURLString = urlString.substring(0, lastExclamation);
            // NOTE: the returned path lives in a new zip FileSystem that the
            // caller must close (see createDefaultConfigFileIfMissing).
            // Cast disambiguates the null: since Java 9 there is also a
            // newFileSystem(Path, Map) overload next to (Path, ClassLoader).
            return FileSystems.newFileSystem(new File(URI.create(newURLString)).toPath(), (ClassLoader) null).getPath(resourceRelPath);
        case "file":
            return new File(URI.create(resourceURL.toString())).toPath();
        default:
            throw new IOException("Unsupported protocol for default config resource " + resourceRelPath + ": " + resourceURL.getProtocol());
        }
    }

    private static void closeJarFileSystemIfNeeded(Path path) {
        try {
            FileSystem fs = path.getFileSystem();
            if(!"file".equals(fs.provider().getScheme())) {
                fs.close();
            }
        } catch (IOException ignored) {
            // Best effort: closing the temporary zip filesystem only.
        }
    }
    
    private void copyDefaultConfigFile(Path src, Path dest) throws IOException {
        Files.createDirectories(getParentSafe(dest));
        LOGGER.debug("Copying " + src + " -> " + dest);
        Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
    }
    
    public boolean createDefaultConfigFileIfMissing(File configFile, boolean overwrite) {
        File minecraftHome = Launch.minecraftHome != null ? Launch.minecraftHome : new File(".");
        // Normalize both sides to absolute paths first: with a relative
        // minecraftHome (the "." fallback) against an absolute config file
        // (or vice versa) the containment check below would fail even
        // though both paths denote the same location.
        Path configFolderPath = Paths.get(new File(minecraftHome, "config").getPath()).toAbsolutePath();
        Path configFilePath = Paths.get(configFile.getPath()).toAbsolutePath();

        // Check containment before relativize(): relativize() throws
        // IllegalArgumentException for paths on different roots (e.g.
        // different Windows drives).
        if (!configFilePath.startsWith(configFolderPath)) {
            LOGGER.debug("Invalid argument for creating default config file: " + configFilePath
                    + " (file is not in the config directory)");
            return false;
        }

        Path relPath = configFolderPath.relativize(configFilePath);

        Path defaultConfigPath = null;
        try {
            defaultConfigPath = getDefaultConfigFilePath(relPath);
            if(Files.isRegularFile(defaultConfigPath)) {
                if(!configFile.exists() || overwrite) {
                    copyDefaultConfigFile(defaultConfigPath, configFile.toPath());
                }
            } else if(Files.isDirectory(defaultConfigPath)) {
                Files.createDirectories(Paths.get(configFile.getPath()));
                // create contents of directory as well
                Path[] entries;
                try (Stream<Path> walk = Files.walk(defaultConfigPath)) {
                    entries = walk.toArray(Path[]::new);
                }
                for(Path po : entries) {
                    Path destPath = configFile.toPath().resolve(
                            defaultConfigPath.toAbsolutePath().relativize(po.toAbsolutePath()).toString());
                    if(Files.isRegularFile(po)) {
                        if(!Files.exists(destPath) || overwrite) {
                            copyDefaultConfigFile(po, destPath);
                        }
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.error("Failed to create default config file for " + relPath.toString() + ": " + e.getMessage());
            return false;
        } finally {
            if(defaultConfigPath != null) {
                closeJarFileSystemIfNeeded(defaultConfigPath);
            }
        }
        return true;
    }
    
    public Path getParentSafe(Path p) {
        if(p == null || p.getParent() == null) {
            return Paths.get("");
        } else {
            return p.getParent();
        }
    }
}
