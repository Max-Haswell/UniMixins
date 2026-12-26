package io.github.legacymoddingmc.unimixins.compat.asm;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LocalizeMetadataTransformerTest {

    @Test
    public void russianTagsAreDetected() {
        assertTrue(LocalizeMetadataTransformer.Hooks.isRussianTag("ru"));
        assertTrue(LocalizeMetadataTransformer.Hooks.isRussianTag("RU"));
        assertTrue(LocalizeMetadataTransformer.Hooks.isRussianTag("ru_RU"));
        assertTrue(LocalizeMetadataTransformer.Hooks.isRussianTag("ru-RU"));
    }

    @Test
    public void lookalikeTagsStartingWithRuAreNotRussian() {
        // "run" is Rundi, not Russian: a plain startsWith("ru") would
        // wrongly localize descriptions for such a client.
        assertFalse(LocalizeMetadataTransformer.Hooks.isRussianTag("run"));
        assertFalse(LocalizeMetadataTransformer.Hooks.isRussianTag("rum"));
        assertFalse(LocalizeMetadataTransformer.Hooks.isRussianTag("en_US"));
        assertFalse(LocalizeMetadataTransformer.Hooks.isRussianTag(""));
        assertFalse(LocalizeMetadataTransformer.Hooks.isRussianTag(null));
    }
}
