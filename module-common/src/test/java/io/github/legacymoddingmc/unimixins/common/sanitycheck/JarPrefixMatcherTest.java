package io.github.legacymoddingmc.unimixins.common.sanitycheck;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
    public void matchesPercentEncodedNames() {
        // URL paths percent-encode '[' as %5B and spaces as %20: without
        // decoding, the leading strip stops at the 'B' of "%5B".
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("%5Bspongemixins-1.0.jar", PREFIXES));
        assertTrue(JarPrefixMatcher.jarNameMatchesAnyPrefix("/mods/%5B%5Dgasstation-0.1.jar", PREFIXES));
    }

    @Test
    public void percentDecodingKeepsPlusAndBarePercent() {
        // '+' is a literal in URL paths (not form encoding), and a '%'
        // without two following hex digits is kept verbatim.
        assertEquals("a+b.jar", JarPrefixMatcher.decodePercentEscapes("a+b.jar"));
        assertEquals("100%.jar", JarPrefixMatcher.decodePercentEscapes("100%.jar"));
        assertEquals("%zz", JarPrefixMatcher.decodePercentEscapes("%zz"));
        assertEquals("My Mod.jar", JarPrefixMatcher.decodePercentEscapes("My%20Mod.jar"));
        assertEquals("[x].jar", JarPrefixMatcher.decodePercentEscapes("%5Bx%5D.jar"));
        assertNull(JarPrefixMatcher.decodePercentEscapes(null));
    }

    @Test
    public void handlesNullAndEmptyInput() {
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix(null, PREFIXES));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins-1.jar", null));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("spongemixins-1.jar", Collections.<String>emptyList()));
        assertFalse(JarPrefixMatcher.jarNameMatchesAnyPrefix("", PREFIXES));
    }
}
