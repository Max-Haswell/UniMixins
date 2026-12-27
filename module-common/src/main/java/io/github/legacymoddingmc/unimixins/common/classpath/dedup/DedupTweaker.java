package io.github.legacymoddingmc.unimixins.common.classpath.dedup;

import io.github.legacymoddingmc.unimixins.common.classpath.TweakClassDeduplicator;
import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

import java.io.File;
import java.util.List;

/**
 * Tweaker whose only job is cleaning duplicate entries out of the launcher's
 * {@code TweakClasses} queue during the install phase. It is queued by
 * {@link UniMixinsRfbPlugin} before the launcher's tweaker loop starts, after
 * all command-line tweakers, so in the install round it always runs after
 * FMLTweaker - whose install appends every tweaker jar's manifest
 * {@code TweakClass} to the queue - but before the next construction round
 * warns about the duplicates queued there. See {@link TweakClassDeduplicator}
 * for the cleanup itself.
 * <p>
 * Must stay Java 8 bytecode: it is constructed by the launcher on whatever
 * JVM RFB booted the game with, and this implementation is also loaded by
 * RFB's plugin classloader machinery. Lives in its own package so the
 * classloader exclusion the launcher registers for this tweaker's package
 * cannot fence off unrelated classes.
 */
public final class DedupTweaker implements ITweaker {

    public DedupTweaker() {
    }

    @Override
    public void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        try {
            TweakClassDeduplicator.deduplicateQueuedTweakers();
        } catch (Throwable ignored) {
            // Cosmetic cleanup; never break tweaker installation over it.
        }
    }

    @Override
    public void injectIntoClassLoader(LaunchClassLoader classLoader) {
    }

    @Override
    public String getLaunchTarget() {
        return "";
    }

    @Override
    public String[] getLaunchArguments() {
        return new String[0];
    }
}
