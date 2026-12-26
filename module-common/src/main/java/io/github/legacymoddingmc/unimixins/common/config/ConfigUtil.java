package io.github.legacymoddingmc.unimixins.common.config;

import net.minecraft.launchwrapper.Launch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;

public class ConfigUtil {

    private static final Logger LOGGER = LogManager.getLogger("unimixins");

    public static void load(Class<?> cls) {
        File minecraftHome = Launch.minecraftHome != null ? Launch.minecraftHome : new File(".");
        File configDir = new File(minecraftHome, "config");
        File oldConfigFile = new File(configDir, "unimixins.cfg");
        if(oldConfigFile.exists()) {
            File archived = new File(configDir, "unimixins.old.delete_me.cfg");
            // renameTo() silently fails when the destination already exists
            // (Windows) - surface that instead of retrying the migration
            // silently on every launch.
            if(!oldConfigFile.renameTo(archived)) {
                LOGGER.warn("Failed to rename legacy config {} to {}; rename or delete the old file manually",
                        oldConfigFile, archived);
            }
        }

        AnnotatedProperties.load(new File(configDir, "unimixins.properties"), cls);
    }

}
