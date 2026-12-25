package io.github.legacymoddingmc.unimixins.mixin;

import org.junit.Test;

import java.io.File;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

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
    public void unexpectedShapesFallBackToFullParseAndYieldNull() throws Exception {
        // modList not an array: streaming rejects it, the legacy full parse
        // also fails on this shape, so the result is null (no modid entry)
        assertNull(MixinModidDecorator.readFirstModid(urlOf("{\"modList\":{\"modid\":\"notarray\"}}")));
        assertNull(MixinModidDecorator.readFirstModid(urlOf("this is not json")));
    }
}
