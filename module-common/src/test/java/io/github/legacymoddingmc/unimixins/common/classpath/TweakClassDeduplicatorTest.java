package io.github.legacymoddingmc.unimixins.common.classpath;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class TweakClassDeduplicatorTest {

    private static List<Object> list(Object... entries) {
        return new ArrayList<>(Arrays.asList(entries));
    }

    private static Set<String> set(String... names) {
        return new HashSet<>(Arrays.asList(names));
    }

    @Test
    public void keepsFirstOccurrenceOfDuplicates() {
        List<Object> raw = list("a", "b", "a", "c", "b");
        int[] removed = TweakClassDeduplicator.deduplicate(raw, Collections.<String>emptySet());
        assertEquals(Arrays.<Object>asList("a", "b", "c"), raw);
        assertArrayEquals(new int[]{2, 0}, removed);
    }

    @Test
    public void removesEveryCopyOfAlreadyConstructedTweakers() {
        String mixin = TweakClassDeduplicator.MIXIN_TWEAKER;
        List<Object> raw = list("isa", mixin, "foo", mixin, mixin, "foo");
        int[] removed = TweakClassDeduplicator.deduplicate(raw, set(mixin));
        assertEquals(Arrays.<Object>asList("isa", "foo"), raw);
        assertArrayEquals(new int[]{1, 3}, removed);
    }

    @Test
    public void fmlTweakerStillQueuedDisablesConstructedRemoval() {
        // Index-based launchers keep already-processed entries in the list
        // (FMLTweaker still queued = such a launcher): first occurrences
        // must survive - removing one at or before the cursor would shift
        // upcoming entries left and make the cursor skip one. Only later
        // duplicates may be dropped.
        String mixin = TweakClassDeduplicator.MIXIN_TWEAKER;
        String fml = TweakClassDeduplicator.FML_TWEAKER;
        List<Object> raw = list(fml, mixin, "isa", mixin, mixin);
        int[] removed = TweakClassDeduplicator.deduplicate(raw, set(mixin, fml));
        assertEquals(Arrays.<Object>asList(fml, mixin, "isa"), raw);
        assertArrayEquals(new int[]{2, 0}, removed);
    }

    @Test
    public void toleratesNonStringAndNullEntries() {
        List<Object> raw = list("a", null, "a", null, 42, 42);
        int[] removed = TweakClassDeduplicator.deduplicate(raw, set("a"));
        assertEquals(Arrays.<Object>asList(null, 42), raw);
        assertArrayEquals(new int[]{2, 2}, removed);
    }

    @Test
    public void emptyQueueStaysEmpty() {
        List<Object> raw = list();
        int[] removed = TweakClassDeduplicator.deduplicate(raw, set(TweakClassDeduplicator.MIXIN_TWEAKER));
        assertEquals(Collections.emptyList(), raw);
        assertArrayEquals(new int[]{0, 0}, removed);
    }
}
