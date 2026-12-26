package io.github.legacymoddingmc.unimixins.common.config;

import com.google.common.collect.ImmutableList;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class PropertyToken {

    private List<String> comment;
    private String key;
    private String value;
    private boolean dirty;

    public PropertyToken(List<String> comment, String propertyString) {
        this.comment = ImmutableList.copyOf(comment);
        // Split on the first '=' only, so values may themselves contain '='
        String[] pair = propertyString.split("=", 2);
        if (pair.length != 2) {
            throw new IllegalArgumentException("Invalid property string (expected key=value): " + propertyString);
        } else {
            // Trim around the separator: a hand-edited "key = value" line
            // must address the same key as the written "key=value", or the
            // loader silently falls back to the default for that key.
            key = pair[0].trim();
            value = pair[1].trim();
        }
    }

    public PropertyToken(List<String> comment, String key, String value) {
        this.comment = new ArrayList<>(comment);
        this.key = key;
        this.value = value;
    }

    public List<String> getComment() {
        return comment;
    }

    public void setComment(List<String> comment) {
        if(!Objects.equals(comment, this.comment)) {
            this.comment = comment == null ? ImmutableList.<String>of() : ImmutableList.copyOf(comment);
            this.dirty = true;
        }
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        if(!Objects.equals(key, this.key)) {
            this.key = key;
            this.dirty = true;
        }
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        if(!Objects.equals(value, this.value)) {
            this.value = value;
            this.dirty = true;
        }
    }

    public boolean isDirty() {
        return dirty;
    }

    public void setDirty() {
        dirty = true;
    }

    @Override
    public boolean equals(Object obj) {
        if (obj instanceof PropertyToken) {
            PropertyToken o = (PropertyToken) obj;
            return Objects.equals(comment, o.comment) && Objects.equals(key, o.key) && Objects.equals(value, o.value);
        }
        return super.equals(obj);
    }

    @Override
    public int hashCode() {
        // Consistent with equals() above (comment, key, value). List
        // hashCodes are implementation-independent, so the ImmutableList
        // vs ArrayList distinction does not matter here.
        return Objects.hash(comment, key, value);
    }
}
