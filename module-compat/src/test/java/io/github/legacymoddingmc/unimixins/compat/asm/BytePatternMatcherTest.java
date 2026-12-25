package io.github.legacymoddingmc.unimixins.compat.asm;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BytePatternMatcherTest {

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void containsFindsPatternInsideRegion() {
        BytePatternMatcher matcher = new BytePatternMatcher("asm", BytePatternMatcher.Mode.Contains);
        byte[] haystack = utf8("xxasmxx");
        assertTrue(matcher.matches(haystack, 0, haystack.length));
    }

    @Test
    public void containsRespectsOffsetWindow() {
        BytePatternMatcher matcher = new BytePatternMatcher("asm", BytePatternMatcher.Mode.Contains);
        byte[] haystack = utf8("xxasm");
        assertTrue(matcher.matches(haystack, 2, 3));
        assertFalse(matcher.matches(haystack, 0, 2));
    }

    @Test
    public void containsRejectsAbsentPattern() {
        BytePatternMatcher matcher = new BytePatternMatcher("xyz", BytePatternMatcher.Mode.Contains);
        byte[] haystack = utf8("xxasmxx");
        assertFalse(matcher.matches(haystack, 0, haystack.length));
    }

    @Test
    public void regionShorterThanShortestPatternNeverMatches() {
        BytePatternMatcher matcher = new BytePatternMatcher("asm", BytePatternMatcher.Mode.Contains);
        byte[] haystack = utf8("as");
        assertFalse(matcher.matches(haystack, 0, haystack.length));
    }

    @Test
    public void equalsRequiresExactRegion() {
        BytePatternMatcher matcher = new BytePatternMatcher("asm", BytePatternMatcher.Mode.Equals);
        assertTrue(matcher.matches(utf8("asm"), 0, 3));
        assertFalse(matcher.matches(utf8("xasm"), 0, 4));
        assertFalse(matcher.matches(utf8("asmx"), 0, 4));
        assertTrue(matcher.matches(utf8("xasmx"), 1, 3));
    }

    @Test
    public void startsWith() {
        BytePatternMatcher matcher = new BytePatternMatcher("asm", BytePatternMatcher.Mode.StartsWith);
        assertTrue(matcher.matches(utf8("asmxx"), 0, 5));
        assertFalse(matcher.matches(utf8("xasmx"), 0, 5));
        assertTrue(matcher.matches(utf8("xasmx"), 1, 4));
    }

    @Test
    public void multiplePatterns() {
        BytePatternMatcher matcher = new BytePatternMatcher(
                new String[]{"asm", "foo"}, BytePatternMatcher.Mode.Equals);
        assertTrue(matcher.matches(utf8("asm"), 0, 3));
        assertTrue(matcher.matches(utf8("foo"), 0, 3));
        assertFalse(matcher.matches(utf8("bar"), 0, 3));
    }

    @Test
    public void patternsSharingFirstByteWithDifferentLengths() {
        BytePatternMatcher matcher = new BytePatternMatcher(
                new String[]{"ab", "abcd"}, BytePatternMatcher.Mode.Contains);
        assertTrue(matcher.matches(utf8("xxabxx"), 0, 6));
        assertTrue(matcher.matches(utf8("xxabcdxx"), 0, 8));
        // short pattern at the very end of the region
        assertTrue(matcher.matches(utf8("xxab"), 0, 4));
        assertFalse(matcher.matches(utf8("xxacxx"), 0, 6));
    }

    @Test
    public void emptyPatternsAreIgnored() {
        BytePatternMatcher matcher = new BytePatternMatcher(
                new String[]{"", "asm"}, BytePatternMatcher.Mode.Contains);
        assertTrue(matcher.matches(utf8("xxasmxx"), 0, 7));
        assertFalse(matcher.matches(utf8("xxfooxx"), 0, 7));

        BytePatternMatcher onlyEmpty = new BytePatternMatcher("", BytePatternMatcher.Mode.Contains);
        assertFalse(onlyEmpty.matches(utf8("asm"), 0, 3));
    }

    @Test
    public void singleBytePattern() {
        BytePatternMatcher matcher = new BytePatternMatcher("a", BytePatternMatcher.Mode.Contains);
        assertTrue(matcher.matches(utf8("xyzaxyz"), 0, 7));
        assertFalse(matcher.matches(utf8("xyzxyz"), 0, 6));
    }

    // The Contains implementation anchors on a rare byte of the pattern
    // (e.g. 'j'/'b' inside "objectweb"/"lib") instead of the first byte;
    // these pin down boundary behaviour of that alignment.
    @Test
    public void containsAnchoredPatternAtRegionBoundaries() {
        BytePatternMatcher matcher = new BytePatternMatcher(
                new String[]{"org/objectweb/asm/", "org/spongepowered/asm/lib/"}, BytePatternMatcher.Mode.Contains);
        // match flush against the start and against the end of the region
        assertTrue(matcher.matches(utf8("org/objectweb/asm/Rest"), 0, 22));
        assertTrue(matcher.matches(utf8("xxorg/spongepowered/asm/lib/"), 0, 28));
        assertTrue(matcher.matches(utf8("org/objectweb/asm/"), 0, 18));
        // anchor bytes present ('j', 'b') but no full pattern around them
        assertFalse(matcher.matches(utf8("xxobjectwebxxlibxx"), 0, 18));
        assertFalse(matcher.matches(utf8("org/objectweb/asmX"), 0, 18));
        // pattern starting before the window must not match inside it,
        // and a window missing the pattern's last byte must not match
        assertFalse(matcher.matches(utf8("org/objectweb/asm/"), 4, 14));
        assertFalse(matcher.matches(utf8("org/objectweb/asm/"), 0, 17));
    }

    @Test
    public void containsMultiplePatternsWithDifferentAnchors() {
        BytePatternMatcher matcher = new BytePatternMatcher(
                new String[]{"objectweb", "spongepowered"}, BytePatternMatcher.Mode.Contains);
        assertTrue(matcher.matches(utf8("xxspongepoweredyy"), 0, 17));
        assertTrue(matcher.matches(utf8("xxobjectwebyy"), 0, 13));
        // both anchor bytes ('j' in objectweb, 'b' in spongepowered/objectweb)
        // occur, but neither pattern is fully present
        assertFalse(matcher.matches(utf8("xxobjectxxspongeyy"), 0, 18));
    }
}
