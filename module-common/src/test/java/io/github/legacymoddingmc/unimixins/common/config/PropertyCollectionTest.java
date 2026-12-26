package io.github.legacymoddingmc.unimixins.common.config;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PropertyCollectionTest {

    @Test
    public void missingFileYieldsEmptyCollection() {
        File missing = new File(System.getProperty("java.io.tmpdir"),
                "unimixins-test-definitely-missing-" + System.nanoTime() + ".properties");
        PropertyCollection coll = PropertyCollection.fromFile(missing);
        assertNull(coll.get("anything"));
    }

    @Test
    public void writeThenReadRoundTrip() throws Exception {
        File dir = Files.createTempDirectory("unimixins-config-test").toFile();
        File file = new File(dir, "test.properties");

        PropertyCollection coll = PropertyCollection.fromFile(file);
        coll.put("alpha", new PropertyToken(Arrays.asList("a comment"), "alpha", "1"));
        coll.put("beta", new PropertyToken(Collections.<String>emptyList(), "beta", "x=y"));
        coll.writeToFile(file);

        PropertyCollection reread = PropertyCollection.fromFile(file);
        assertEquals("1", reread.get("alpha").getValue());
        assertEquals(Arrays.asList("a comment"), reread.get("alpha").getComment());
        assertEquals("x=y", reread.get("beta").getValue());
        assertNull(reread.get("missing"));
    }

    @Test
    public void readsCommentsAndBlankLines() throws Exception {
        File dir = Files.createTempDirectory("unimixins-config-test").toFile();
        File file = new File(dir, "test.properties");
        Files.write(file.toPath(),
                Arrays.asList("# hello", "key=value", "", "# second", "other=2"),
                StandardCharsets.UTF_8);

        PropertyCollection coll = PropertyCollection.fromFile(file);
        assertEquals("value", coll.get("key").getValue());
        assertEquals(Arrays.asList("hello"), coll.get("key").getComment());
        assertEquals("2", coll.get("other").getValue());
        assertEquals(Arrays.asList("second"), coll.get("other").getComment());
    }

    @Test
    public void whitespaceOnlyLinesAndSpacedSeparatorsAreTolerated() throws Exception {
        File dir = Files.createTempDirectory("unimixins-config-test").toFile();
        File file = new File(dir, "test.properties");
        // Lines consisting only of spaces/tabs must be skipped silently
        // (not parsed as invalid properties), and a hand-edited
        // "key = value" line must address the same key as "key=value".
        Files.write(file.toPath(),
                Arrays.asList("# hello", "   ", "key = value", "\t", "  other=2  "),
                StandardCharsets.UTF_8);

        PropertyCollection coll = PropertyCollection.fromFile(file);
        assertEquals("value", coll.get("key").getValue());
        assertEquals(Arrays.asList("hello"), coll.get("key").getComment());
        assertEquals("2", coll.get("other").getValue());
    }

    @Test
    public void trailingCommentsSurviveRewrite() throws Exception {
        File dir = Files.createTempDirectory("unimixins-config-test").toFile();
        File file = new File(dir, "test.properties");
        Files.write(file.toPath(),
                Arrays.asList("key=value", "", "# a note about future keys"),
                StandardCharsets.UTF_8);

        PropertyCollection coll = PropertyCollection.fromFile(file);
        // Force a rewrite by adding a new key; the trailing comment
        // block belongs to no token but must not be lost.
        coll.put("newkey", new PropertyToken(Collections.<String>emptyList(), "newkey", "1"));
        coll.writeToFile(file);

        String content = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertTrue(content.contains("# a note about future keys"));
        assertTrue(content.contains("key=value"));
        assertTrue(content.contains("newkey=1"));
    }

    @Test
    public void puttingUnchangedTokenDoesNotMarkItDirty() {
        File missing = new File(System.getProperty("java.io.tmpdir"),
                "unimixins-test-definitely-missing-" + System.nanoTime() + ".properties");
        PropertyCollection coll = PropertyCollection.fromFile(missing);
        coll.put("k", new PropertyToken(Collections.<String>emptyList(), "k", "v"));

        PropertyToken same = new PropertyToken(Collections.<String>emptyList(), "k", "v");
        coll.put("k", same);
        assertFalse(same.isDirty());

        PropertyToken changed = new PropertyToken(Collections.<String>emptyList(), "k", "other");
        coll.put("k", changed);
        assertTrue(changed.isDirty());
        assertEquals("other", coll.get("k").getValue());
    }
}
