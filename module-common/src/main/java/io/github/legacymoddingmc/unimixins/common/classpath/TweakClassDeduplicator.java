package io.github.legacymoddingmc.unimixins.common.classpath;

import net.minecraft.launchwrapper.Launch;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * Removes redundant entries from the launcher's blackboard {@code TweakClasses}
 * queue.
 * <p>
 * FML appends the manifest {@code TweakClass} of every tweaker jar it scans
 * during coremod discovery, without deduplication, and launchers are given
 * the same name again when it also appears in the {@code --tweakClass}
 * arguments. LaunchWrapper-family launchers (including
 * RetroFuturaBootstrap) construct tweakers in rounds and warn
 * "Duplicate tweaker class ..." for every queued name they have already
 * constructed in an earlier round. Many mods declare
 * {@code org.spongepowered.asm.launch.MixinTweaker}, so without cleanup the
 * log fills with one warning per such jar.
 * <p>
 * Called from the tweakers' install phase and again from
 * {@code AllCore.injectData} as a backstop. The install-phase hooks are
 * {@code MixinTweaker.acceptOptions} (which in the standard
 * FMLTweaker-first argument order runs right after FMLTweaker appended all
 * manifest names but before the next construction round reaches them) and,
 * on RetroFuturaBootstrap, the dedicated {@code DedupTweaker} queued by
 * {@code UniMixinsRfbPlugin} after all launcher arguments - the latter also
 * covers launchers that pass no {@code --tweakClass} for Mixin at all, where
 * MixinTweaker is only constructed in a later round, after the warnings
 * would already have fired. Never throws: the warnings are cosmetic and
 * this runs on the startup hot path.
 */
public final class TweakClassDeduplicator {

    private static final Logger LOGGER = LogManager.getLogger("unimixins");

    static final String FML_TWEAKER = "cpw.mods.fml.common.launcher.FMLTweaker";
    static final String MIXIN_TWEAKER = "org.spongepowered.asm.launch.MixinTweaker";

    private static final String BLACKBOARD_TWEAK_CLASSES = "TweakClasses";
    private static final String BLACKBOARD_TWEAKS = "Tweaks";
    private static final String BLACKBOARD_MIXIN_INITIALISED = "mixin.initialised";

    private TweakClassDeduplicator() {
    }

    public static void deduplicateQueuedTweakers() {
        try {
            Object value = Launch.blackboard.get(BLACKBOARD_TWEAK_CLASSES);
            if (!(value instanceof List)) {
                return;
            }
            int[] removed = deduplicate((List<?>) value, getAlreadyConstructedTweakerNames());
            if (removed[0] + removed[1] > 0) {
                LOGGER.info("Removed {} duplicate TweakClasses entries queued by mods declaring the same TweakClass"
                                + " and {} entries naming tweakers the launcher has already constructed",
                        removed[0], removed[1]);
            }
        } catch (Throwable t) {
            LOGGER.debug("Failed to deduplicate the TweakClasses blackboard list", t);
        }
    }

    /**
     * Names of tweakers the launcher has already constructed, from the two
     * signals available during the install phase:
     * <ul>
     * <li>the blackboard {@code Tweaks} list of constructed tweaker
     * instances (launchers construct a whole round of tweakers before
     * installing any of them, so an arguments-provided MixinTweaker is
     * sitting in this list while FMLTweaker installs);</li>
     * <li>the {@code mixin.initialised} marker, covering the opposite
     * ordering where MixinTweaker was already installed (and removed from
     * {@code Tweaks}) before coremod loading reached this hook.</li>
     * </ul>
     */
    static Set<String> getAlreadyConstructedTweakerNames() {
        Set<String> names = new HashSet<>();
        Object tweaks = Launch.blackboard.get(BLACKBOARD_TWEAKS);
        if (tweaks instanceof List) {
            for (Object tweaker : (List<?>) tweaks) {
                if (tweaker instanceof String) {
                    names.add((String) tweaker);
                } else if (tweaker != null) {
                    names.add(tweaker.getClass().getName());
                }
            }
        }
        if (Launch.blackboard.containsKey(BLACKBOARD_MIXIN_INITIALISED)) {
            names.add(MIXIN_TWEAKER);
        }
        return names;
    }

    /**
     * In-place, order-preserving cleanup of the queued tweak class names.
     * Removes every queued entry naming an already-constructed tweaker (the
     * launcher tracks those itself and would only warn about the copy) and
     * every later duplicate of the remaining names. Returns
     * {@code {duplicatesRemoved, alreadyConstructedRemoved}}.
     * <p>
     * Guard: if {@link #FML_TWEAKER} is still queued, this launcher keeps
     * already-processed entries in the list and advances by index - removing
     * a first occurrence at or before the cursor would shift upcoming
     * entries left and make the cursor skip one. Two-phase launchers remove
     * each entry as they construct it, so FMLTweaker is long gone by the
     * time any hook of ours runs. For such index-based launchers only later
     * duplicates are dropped, which is safe under every iteration style.
     */
    static int[] deduplicate(List<?> raw, Set<String> alreadyConstructed) {
        boolean keepFirstOccurrences = raw.contains(FML_TWEAKER);
        Set<Object> seen = new HashSet<>();
        int duplicatesRemoved = 0;
        int constructedRemoved = 0;
        Iterator<?> it = raw.iterator();
        while (it.hasNext()) {
            Object entry = it.next();
            if (!keepFirstOccurrences && entry instanceof String && alreadyConstructed.contains(entry)) {
                it.remove();
                constructedRemoved++;
            } else if (!seen.add(entry)) {
                it.remove();
                duplicatesRemoved++;
            }
        }
        return new int[]{duplicatesRemoved, constructedRemoved};
    }
}
