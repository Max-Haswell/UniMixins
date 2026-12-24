package io.github.legacymoddingmc.unimixins.common.sanitycheck;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class JarPrefixMatcherTest {

    private static final List<String> PREFIXES = Arrays.asList("gasstation-", "mixinbooterlegacy-", "spongemixins-");

    @Test
    public void matchesPlainPrefix() {
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins-1.0.jar", PREFIXES));
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("gasstation-0.1.jar", PREFIXES));
    }

    @Test
    public void skipsLeadingNonLetterCharacters() {
        // e.g. "+unimixins-...jar": the first letter is what counts
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("+spongemixins-1.0.jar", PREFIXES));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("+unimixins-all-1.7.10.jar", PREFIXES));
    }

    @Test
    public void isCaseInsensitive() {
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("SpongeMixins-1.0.JAR", PREFIXES));
    }

    @Test
    public void acceptsPaths() {
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("/home/user/mods/mixinbooterlegacy-1.2.jar", PREFIXES));
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("C:\\games\\mods\\gasstation-1.jar", PREFIXES));
    }

    @Test
    public void doesNotMatchUnrelatedJars() {
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("gregtech-6.jar", PREFIXES));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins.jar", PREFIXES));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("12345", PREFIXES));
    }

    @Test
    public void handlesNullAndEmptyInput() {
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix(null, PREFIXES));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins-1.jar", null));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins-1.jar", Collections.<String>emptyList()));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("", PREFIXES));
    }
}
