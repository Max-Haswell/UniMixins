package org.spongepowered.asm.launch;

import java.io.File;
import java.util.List;
import java.util.logging.Filter;
import java.util.logging.Logger;

import org.spongepowered.asm.launch.platform.CommandLineOptions;

import io.github.legacymoddingmc.unimixins.common.classpath.TweakClassDeduplicator;
import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.LaunchClassLoader;

/**
 * UniMixins replacement for the upstream {@code MixinTweaker} (same fully
 * qualified name, so the manifest {@code TweakClass} and Mixin's container
 * detection are unchanged; the upstream class is excluded from the flavor
 * mixin jars in {@code module-mixin/build.gradle}).
 * <p>
 * Why this class exists: {@code MixinServiceLaunchWrapper.init()} logs
 * "MixinBootstrap.doInit() called during a tweak constructor!" whenever
 * {@code findInStackTrace("net.minecraft.launchwrapper.Launch", "launch")}
 * returns a value {@code < 4}. That helper returns {@code 0} outright when
 * the current thread is not named {@code "main"} - and RetroFuturaBootstrap
 * runs the game on a thread named {@code "RFB-Main"}. The result is a false
 * positive on every RFB launch even when {@code doInit()} is called from
 * the perfectly correct place ({@link #acceptOptions}).
 * <p>
 * Two things follow from the launch lifecycle:
 * <ul>
 * <li>The constructor must not mutate the {@code TweakClasses} blackboard
 * list: RFB iterates that list with an explicit {@code Iterator} and calls
 * {@code Iterator.remove()} right after constructing each tweaker, so any
 * structural modification during construction throws
 * {@link java.util.ConcurrentModificationException}. (Upstream never adds
 * to the list from the constructor either - {@code start()} does not call
 * {@code service.init()}; the {@code EnvironmentStateTweaker} registration
 * happens inside {@code doInit()}'s {@code service.init()} call, which the
 * launchers' outer tweak loop then picks up.)</li>
 * <li>For the duration of {@code doInit()} the launch thread is temporarily
 * renamed back to {@code "main"}, so the guard evaluates the real stack
 * instead of short-circuiting to {@code 0}. The original name is restored
 * afterwards.</li>
 * <li>Many mods declare this very tweaker class in their manifest
 * {@code TweakClass}, so FML queues the name once per such jar and
 * LaunchWrapper warns "already been visited -- skipping" for every
 * duplicate. The constructor therefore installs a {@code java.util.logging}
 * filter on the LaunchWrapper logger that drops exactly that message.
 * Installing a filter does not touch the {@code TweakClasses} list, so it
 * is safe during construction (unlike list mutation); and it must happen
 * here, because the duplicates are warned about later in the very same
 * construction loop that instantiates this tweaker.</li>
 * <li>That filter only covers vanilla LaunchWrapper, which logs through
 * {@code java.util.logging}: RetroFuturaBootstrap logs its "Duplicate
 * tweaker class ..." warning through Log4j instead. The robust fix is at
 * the source: {@link #acceptOptions} runs in the install phase, after
 * FMLTweaker has appended every tweaker jar's manifest name to the queue
 * (standard FMLTweaker-first argument order) but before the next
 * construction round reaches the queued duplicates, so the queue can be
 * cleaned there. The install loop iterates the {@code Tweaks} list, not
 * {@code TweakClasses}, so removing entries is safe (unlike in the
 * constructor). {@code AllCore.injectData} repeats the cleanup as a
 * backstop for entries appended after this tweaker installed.</li>
 * </ul>
 */
public class MixinTweaker implements ITweaker {

    public MixinTweaker() {
        MixinBootstrap.start();
        suppressDuplicateTweakWarnings();
    }

    /**
     * Drops LaunchWrapper's "Tweak class name ... has already been visited
     * -- skipping" warnings, one per duplicate {@code TweakClass} entry
     * queued by FML from other mods' manifests. Every other LaunchWrapper
     * message keeps flowing through any previously installed filter. Purely
     * cosmetic: failures here must never break tweaker construction.
     */
    private static void suppressDuplicateTweakWarnings() {
        try {
            Logger launchWrapperLogger = Logger.getLogger("LaunchWrapper");
            final Filter previous = launchWrapperLogger.getFilter();
            launchWrapperLogger.setFilter(record -> {
                String message = record.getMessage();
                if (message != null && message.contains("already been visited")) {
                    return false;
                }
                return previous == null || previous.isLoggable(record);
            });
        } catch (Throwable ignored) {
            // Logging cosmetics only - never fail construction over them.
        }
    }

    @Override
    public final void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        try {
            // Drop redundant queued tweak class names now that FMLTweaker's
            // install appended every tweaker jar's manifest TweakClass, so
            // the launcher's next construction round does not warn about
            // duplicates (see class javadoc). Cosmetic only.
            TweakClassDeduplicator.deduplicateQueuedTweakers();
        } catch (Throwable ignored) {
            // Never let queue cleanup break tweaker installation.
        }
        Thread launchThread = Thread.currentThread();
        String originalName = launchThread.getName();
        if (!"main".equals(originalName)) {
            launchThread.setName("main");
        }
        try {
            MixinBootstrap.doInit(CommandLineOptions.ofArgs(args));
        } finally {
            if (!"main".equals(originalName)) {
                launchThread.setName(originalName);
            }
        }
    }

    @Override
    public final void injectIntoClassLoader(LaunchClassLoader classLoader) {
        MixinBootstrap.inject();
    }

    @Override
    public String getLaunchTarget() {
        return MixinBootstrap.getPlatform().getLaunchTarget();
    }

    @Override
    public String[] getLaunchArguments() {
        return new String[]{};
    }
}
