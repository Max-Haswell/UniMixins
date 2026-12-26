package io.github.legacymoddingmc.unimixins.mixin;

import org.junit.Test;

import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class MixinModidDecoratorTest {

    private static URL urlOf(String content) throws Exception {
        File file = File.createTempFile("mcmod-info", ".json");
        file.deleteOnExit();
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file.toURI().toURL();
    }

    @Test
    public void readsFirstModidFromArrayForm() throws Exception {
        // modid is not the first key, and a second entry must be ignored
        String json = "[{\"name\":\"Foo\",\"modid\":\"foo\",\"version\":\"1.0\"},{\"modid\":\"bar\"}]";
        assertEquals("foo", MixinModidDecorator.readFirstModid(urlOf(json)));
    }

    @Test
    public void readsFirstModidFromModListForm() throws Exception {
        String json = "{\"modList\":[{\"name\":\"X\",\"modid\":\"baz\"},{\"modid\":\"qux\"}]}";
        assertEquals("baz", MixinModidDecorator.readFirstModid(urlOf(json)));
    }

    @Test
    public void ignoresModidKeyInsideNestedObject() throws Exception {
        String json = "[{\"nested\":{\"modid\":\"wrong\"},\"modid\":\"right\"}]";
        assertEquals("right", MixinModidDecorator.readFirstModid(urlOf(json)));
    }

    @Test
    public void skipsNestedStructuresBeforeModid() throws Exception {
        String json = "[{\"authorList\":[\"a\",\"b\"],\"dependencies\":{\"required-after\":[\"x\"]},\"modid\":\"deep\"}]";
        assertEquals("deep", MixinModidDecorator.readFirstModid(urlOf(json)));
    }

    @Test
    public void emptyFormsYieldNull() throws Exception {
        assertNull(MixinModidDecorator.readFirstModid(urlOf("[]")));
        assertNull(MixinModidDecorator.readFirstModid(urlOf("{}")));
        assertNull(MixinModidDecorator.readFirstModid(urlOf("{\"modList\":[]}")));
        assertNull(MixinModidDecorator.readFirstModid(urlOf("[{\"name\":\"no-id\"}]")));
    }

    @Test
    public void uniqueModidSanitizesAndSuffixes() {
        Set<String> used = new HashSet<String>();
        // '-' is not a valid identifier char here and becomes '_'
        assertEquals("foo_bar", MixinModidDecorator.createUniqueModid("foo-bar", used));
        // leading digit is invalid too and becomes '_'
        assertEquals("_abc", MixinModidDecorator.createUniqueModid("1abc", used));
        // digits and underscores past the first character stay
        assertEquals("a_1", MixinModidDecorator.createUniqueModid("a_1", used));

        used.add("foo_bar");
        assertEquals("foo_bar_2", MixinModidDecorator.createUniqueModid("foo-bar", used));
        used.add("foo_bar_2");
        assertEquals("foo_bar_3", MixinModidDecorator.createUniqueModid("foo-bar", used));
        assertEquals("plain", MixinModidDecorator.createUniqueModid("plain",
                Collections.<String>emptySet()));
    }

    @Test
    public void unexpectedShapesFallBackToFullParseAndYieldNull() throws Exception {
        // modList not an array: streaming rejects it, the legacy full parse
        // also fails on this shape, so the result is null (no modid entry)
        assertNull(MixinModidDecorator.readFirstModid(urlOf("{\"modList\":{\"modid\":\"notarray\"}}")));
        assertNull(MixinModidDecorator.readFirstModid(urlOf("this is not json")));
    }
}
