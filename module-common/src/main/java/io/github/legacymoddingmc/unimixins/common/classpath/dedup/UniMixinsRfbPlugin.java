package io.github.legacymoddingmc.unimixins.common.classpath.dedup;

import com.gtnewhorizons.retrofuturabootstrap.api.PluginContext;
import com.gtnewhorizons.retrofuturabootstrap.api.RfbPlugin;
import net.minecraft.launchwrapper.Launch;

import java.util.List;

/**
 * RFB plugin that queues {@link DedupTweaker} before the launcher's tweaker
 * loop starts.
 * <p>
 * Why: FML appends the manifest {@code TweakClass} of every tweaker jar to
 * the {@code TweakClasses} queue without deduplication, and launchers warn
 * "Duplicate tweaker class ..." for every queued name they already
 * constructed in an earlier round. Warning happens in a <em>construction</em>
 * round, so cleaning the queue from any mod-side construction hook is
 * impossible (structural modification mid-iteration throws
 * {@code ConcurrentModificationException}). RFB constructs its plugins
 * before the tweaker loop, which makes this the one place a mod can get a
 * tweaker into the queue at a position that is installed after FMLTweaker
 * (whose install performs the appends) but before the next construction
 * round. {@link DedupTweaker} then removes the duplicates during its
 * install-phase {@code acceptOptions}.
 * <p>
 * Declared in the combined jar via a generated
 * {@code META-INF/rfb-plugin/unimixins.properties} (see module-all's build
 * script; the class name there is the relocated one). On launchers without
 * RFB the properties file is ignored and {@link DedupTweaker} is simply
 * never queued.
 * <p>
 * Must stay Java 8 bytecode: PluginLoader loads plugin classes on whatever
 * JVM RFB booted the game with, and a class-version error there is fatal to
 * startup. Keep it that way even when module-common's temporary Java 8 pin
 * is lifted for the rest of the module.
 */
public final class UniMixinsRfbPlugin implements RfbPlugin {

    public UniMixinsRfbPlugin() {
    }

    @Override
    public void onConstruction(PluginContext ctx) {
        try {
            // No classpath work needed here: before constructing any plugin,
            // RFB's PluginLoader already added every plugin jar (including
            // this combined jar, found by scanning the mods directory) to
            // both the compat/system classloader and the LaunchClassLoader
            // via addSilentClasspathUrl, so DedupTweaker is resolvable in
            // the tweaker loop (its package also gets a classloader
            // exclusion, delegating to the parent which has the jar).
            // Adding the URL again via LaunchClassLoader.addURL would be
            // redundant and would append a duplicate entry to the
            // loader's sources list (silent adds do not touch that list),
            // which FML's own mods scan then duplicates.
            Object value = Launch.blackboard.get("TweakClasses");
            if (value instanceof List) {
                @SuppressWarnings("unchecked")
                List<Object> queue = (List<Object>) value;
                String name = DedupTweaker.class.getName();
                if (!queue.contains(name)) {
                    queue.add(name);
                }
            }
        } catch (Throwable ignored) {
            // The plugin must never break RFB startup; queue cleanup is
            // cosmetic and the other dedup hooks remain as backstops.
        }
    }
}
