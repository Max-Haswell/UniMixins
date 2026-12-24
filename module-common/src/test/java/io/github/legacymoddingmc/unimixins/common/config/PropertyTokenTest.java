package io.github.legacymoddingmc.unimixins.common.config;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PropertyTokenTest {

    @Test
    public void parsesKeyAndValue() {
        PropertyToken token = new PropertyToken(Collections.<String>emptyList(), "key=value");
        assertEquals("key", token.getKey());
        assertEquals("value", token.getValue());
    }

    @Test
    public void valueMayContainEqualsSigns() {
        PropertyToken token = new PropertyToken(Collections.<String>emptyList(), "key=a=b=c");
        assertEquals("key", token.getKey());
        assertEquals("a=b=c", token.getValue());
    }

    @Test
    public void malformedPropertyWithoutEqualsThrows() {
        try {
            new PropertyToken(Collections.<String>emptyList(), "noEqualsHere");
            fail("expected IllegalArgumentException");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("noEqualsHere"));
        }
    }

    @Test
    public void commentIsPreserved() {
        PropertyToken token = new PropertyToken(Arrays.asList("a comment", "another"), "k=v");
        assertEquals(Arrays.asList("a comment", "another"), token.getComment());
    }

    @Test
    public void settersMarkDirtyOnlyOnChange() {
        PropertyToken token = new PropertyToken(Collections.<String>emptyList(), "k", "v");
        assertFalse(token.isDirty());

        token.setValue("v");
        assertFalse("setting the same value must not mark dirty", token.isDirty());

        token.setValue("w");
        assertTrue(token.isDirty());
    }
}
