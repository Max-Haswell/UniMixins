package com.gtnewhorizon.gtnhmixins.core;

import com.google.common.collect.ImmutableMap;
import com.google.common.util.concurrent.Runnables;
import com.gtnewhorizon.gtnhmixins.GTNHMixins;
import com.gtnewhorizon.gtnhmixins.IEarlyMixinLoader;
import com.gtnewhorizon.gtnhmixins.Reflection;
import cpw.mods.fml.relauncher.IFMLLoadingPlugin;
import io.github.legacymoddingmc.unimixins.gtnhmixins.GTNHMixinsModule;
import net.minecraft.launchwrapper.Launch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.spongepowered.asm.mixin.transformer.Config;
import org.spongepowered.asm.service.MixinService;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@IFMLLoadingPlugin.MCVersion("1.7.10")
@IFMLLoadingPlugin.SortingIndex(Integer.MIN_VALUE + 5)
@IFMLLoadingPlugin.Name(GTNHMixinsCore.PLUGIN_NAME)
@IFMLLoadingPlugin.TransformerExclusions("com.gtnewhorizon.gtnhmixins.core")
@net.minecraftforge.fml.relauncher.IFMLLoadingPlugin.SortingIndex(Integer.MIN_VALUE + 5)
@net.minecraftforge.fml.relauncher.IFMLLoadingPlugin.Name(GTNHMixinsCore.PLUGIN_NAME)
@net.minecraftforge.fml.relauncher.IFMLLoadingPlugin.TransformerExclusions("com.gtnewhorizon.gtnhmixins.core")
public class GTNHMixinsCore implements IFMLLoadingPlugin {
    public static final String PLUGIN_NAME = "GTNHMixins Core Plugin";
    public static final Logger LOGGER = LogManager.getLogger(PLUGIN_NAME);
    private static boolean isObf;

    /**
     * Core mods we need to Manually look for:
     * (classNameToFind, coreModNameToUse)
     */
    public static final Map<String, String> MANUALLY_IDENTIFIED_COREMODS = ImmutableMap.<String, String>builder()
            .put("optifine.OptiFineForgeTweaker", "optifine.OptiFineForgeTweaker")
            .put("codechicken.lib.asm.ModularASMTransformer", "codechicken.lib")
            .put("org.bukkit.World", "Bukkit")
            .build();

    static {
        GTNHMixins.LOGGER.debug("Initializing GTNHMixins Core");
        GTNHMixinsModule.init();
    }

    @Override
    public String[] getASMTransformerClass() {
        return new String[0];
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    private Set<String> getLoadedCoremods(List<?> coremodList) {
        final Set<String> loadedCoremods = new HashSet<>();

        // Manual "Coremod" identification.  Be sure you're not loading classes too early
        // Presence-only probe: a resource lookup in the jar index, no class
        // loading and no ASM parse of the probed class (the old getClassNode
        // probe parsed the whole class when present, and paid for a thrown
        // ClassNotFoundException when absent - the common case for Bukkit).
        MANUALLY_IDENTIFIED_COREMODS.forEach((clsName, coreModIdentifier) -> {
            try (InputStream present = MixinService.getService().getResourceAsStream(clsName.replace('.', '/') + ".class")) {
                if (present != null) {
                    loadedCoremods.add(coreModIdentifier);
                } else {
                    LOGGER.debug("Manual coremod probe: class not present: {}", clsName);
                }
            } catch (Exception e) {
                LOGGER.debug("Manual coremod probe failed for {}", clsName, e);
            }
        });

        // Grab a list of tweakers (fastcraft)
        Object tweaks = Launch.blackboard.get("Tweaks");
        if (tweaks instanceof List) {
            for (Object tweak : (List<?>) tweaks) {
                final Object obj;
                try {
                    obj = Reflection.pluginWrapperClass.isInstance(tweak) ? Reflection.coreModInstanceField.get(tweak) : tweak;
                    if (obj != null) {
                        loadedCoremods.add(coremodName(obj));
                    }
                } catch (Exception e) {
                    LOGGER.debug("Failed to identify tweaker {}", tweak, e);
                }
            }
        }
        // Now coremods
        for (Object coremod : coremodList) {
            try {
                Object theMod = Reflection.coreModInstanceField.get(coremod);
                // A wrapper whose instance was not created yet yields null
                // here; skip it quietly instead of NPE-ing in coremodName.
                if (theMod != null) {
                    loadedCoremods.add(coremodName(theMod));
                }
            } catch (Exception e) {
                LOGGER.debug("Failed to identify coremod {}", coremod, e);
            }
        }
        return loadedCoremods;
    }

    // Default Object.toString() is "fully.qualified.Name@hashCode"; the
    // coremod identifier is the part before '@'. indexOf avoids compiling a
    // regex (String.split) for every tweak/coremod - same result, including
    // the no-'@' case where the whole string is the identifier.
    private static String coremodName(Object obj) {
        String s = obj.toString();
        int at = s.indexOf('@');
        return at >= 0 ? s.substring(0, at) : s;
    }

    @Override
    public void injectData(Map<String, Object> data) {
        Object runtimeDeobfuscationEnabled = data.get("runtimeDeobfuscationEnabled");
        isObf = runtimeDeobfuscationEnabled instanceof Boolean && (Boolean) runtimeDeobfuscationEnabled;
        GTNHMixins.log("Searching coremodList for IEarlyMixinLoaders");

        final Object coremodList = data.get("coremodList");
        if (coremodList instanceof List) {
            final Set<String> loadedCoremods = getLoadedCoremods((List<?>) coremodList);

            GTNHMixins.log("LoadedCoreMods {}", loadedCoremods.toString());
            for (Object coremod : (List<?>) coremodList) {
                // Identify any coremods that are `IEarlyMixinLoader`, and inject any relevant mixins 
                try {
                    Object theMod = Reflection.coreModInstanceField.get(coremod);
                    if (theMod instanceof IEarlyMixinLoader) {
                        GTNHMixins.log("Loading mixins from IEarlyMixinLoader [{}]", theMod.getClass().getName());
                        final IEarlyMixinLoader loader = (IEarlyMixinLoader) theMod;
                        final String mixinConfig = loader.getMixinConfig();
                        if (mixinConfig == null) {
                            GTNHMixins.LOGGER.warn("IEarlyMixinLoader {} returned a null mixin config, skipping it", loader.getClass().getName());
                            continue;
                        }
                        final Config config = Config.create(mixinConfig, null);
                        final List<String> mixins = loader.getMixins(loadedCoremods);
                        if (mixins == null) {
                            GTNHMixins.LOGGER.warn("IEarlyMixinLoader {} returned a null mixins list, treating it as empty", loader.getClass().getName());
                            continue;
                        }
                        for (String mixin : mixins) {
                            GTNHMixins.log("Loading [{}] {}", mixinConfig, mixin);
                        }
                        Reflection.mixinClassesField.set(Reflection.configField.get(config), mixins);
                        Reflection.registerConfigurationMethod.invoke(null, config);
                    }
                } catch (Exception e) {
                    // A misbehaving IEarlyMixinLoader (throwing from
                    // getMixinConfig()/getMixins(), or failing reflectively)
                    // must not abort injectData for the remaining coremods.
                    GTNHMixins.LOGGER.error("Failed to load mixins from IEarlyMixinLoader coremod {}, skipping it", coremod, e);
                }
            }
        }

        ((Runnable) Launch.blackboard.getOrDefault("unimixins.mixinModidDecorator.refresh", Runnables.doNothing())).run();
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }

    public static boolean isObf() {
        return isObf;
    }
}

