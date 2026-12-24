package io.github.legacymoddingmc.unimixins.common.abstraction;

import org.junit.Assume;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The implementation delegates to Forge's ComparableVersion (1.7.10 "old" or
 * 1.12.2 "new", depending on what is on the classpath), so these tests only
 * assert ordering semantics that both implementations share. They are skipped
 * (not failed) in environments without either Forge version on the classpath.
 */
public class ComparableVersionTest {

    private static void assumeForgePresent() {
        boolean oldPresent = ComparableVersion.class.getResource(
                "/cpw/mods/fml/common/versioning/ComparableVersion.class") != null;
        boolean newPresent = ComparableVersion.class.getResource(
                "/net/minecraftforge/fml/common/versioning/ComparableVersion.class") != null;
        Assume.assumeTrue("no Forge ComparableVersion on test classpath", oldPresent || newPresent);
    }

    private static int compare(String a, String b) {
        return new ComparableVersion(a).compareTo(new ComparableVersion(b));
    }

    @Test
    public void numericComponentsCompareNumericallyNotLexically() {
        assumeForgePresent();
        assertTrue(compare("1.9", "1.10") < 0);
        assertTrue(compare("1.10", "1.9") > 0);
        assertTrue(compare("2.0", "1.999") > 0);
    }

    @Test
    public void missingTrailingComponentsAreZero() {
        assumeForgePresent();
        assertEquals(0, compare("1.0", "1.0.0"));
        assertTrue(compare("1.0", "1.0.1") < 0);
        assertTrue(compare("1.0.1", "1.0") > 0);
    }

    @Test
    public void equalVersionsCompareEqual() {
        assumeForgePresent();
        assertEquals(0, compare("1.2.3", "1.2.3"));
    }
}
