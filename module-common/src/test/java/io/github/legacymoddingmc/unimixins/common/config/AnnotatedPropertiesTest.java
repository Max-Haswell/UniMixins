package io.github.legacymoddingmc.unimixins.common.config;

import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class AnnotatedPropertiesTest {

    // The String-typed field makes setFieldValue throw
    // UnsupportedOperationException - it simulates a field that fails to
    // load between the two boolean fields (getFields() order is
    // unspecified, so the test cannot rely on the failing field coming
    // first or last).
    public static class TestConfig {
        @AnnotatedProperties.ConfigString(def = "true", com = "first", cat = "test")
        public static boolean first;

        @AnnotatedProperties.ConfigString(def = "unsupported", com = "bad", cat = "test")
        public static String unsupported;

        @AnnotatedProperties.ConfigString(def = "true", com = "second", cat = "test")
        public static boolean second;
    }

    @Before
    public void resetFields() {
        TestConfig.first = false;
        TestConfig.unsupported = null;
        TestConfig.second = false;
    }

    @Test
    public void failingFieldDoesNotPreventOtherFieldsFromLoading() throws Exception {
        File dir = Files.createTempDirectory("unimixins-annotated-test").toFile();
        File file = new File(dir, "test.properties");
        Files.write(file.toPath(),
                Arrays.asList("test.first=true", "test.second=true"),
                StandardCharsets.UTF_8);

        // Must not throw even though the String field cannot be applied.
        AnnotatedProperties.load(file, TestConfig.class);

        assertTrue(TestConfig.first);
        assertTrue(TestConfig.second);
        assertNull(TestConfig.unsupported);
    }

    @Test
    public void configValuesOverrideAnnotatedDefaults() throws Exception {
        File dir = Files.createTempDirectory("unimixins-annotated-test").toFile();
        File file = new File(dir, "test.properties");
        Files.write(file.toPath(),
                Arrays.asList("test.first=false", "test.second=false"),
                StandardCharsets.UTF_8);

        AnnotatedProperties.load(file, TestConfig.class);

        assertFalse(TestConfig.first);
        assertFalse(TestConfig.second);
    }
}
