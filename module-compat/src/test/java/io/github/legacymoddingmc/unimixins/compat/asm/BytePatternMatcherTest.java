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
}
