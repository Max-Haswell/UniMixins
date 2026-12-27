package io.github.legacymoddingmc.unimixins.compat.asm;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ASMRemapperTransformerTest {

    @Test
    public void prefixFromFourParamPreApplyDescriptor() {
        // The signature shipped by both UniMix and stock Mixin 0.8.7.
        String desc = "(Ljava/lang/String;"
                + "Lorg/spongepowered/asm/lib/tree/ClassNode;"
                + "Ljava/lang/String;"
                + "Lorg/spongepowered/asm/mixin/extensibility/IMixinInfo;)V";
        assertEquals("org/spongepowered/asm/lib/",
                ASMRemapperTransformer.asmPackagePrefixOfDescriptor(desc));
    }

    @Test
    public void prefixFromPreApplyDescriptorWithTypeParameter() {
        // A signature with an extra Type parameter before ClassNode must not
        // shift the extraction onto the wrong type.
        String desc = "(Ljava/lang/String;"
                + "Lorg/spongepowered/asm/lib/Type;"
                + "Lorg/spongepowered/asm/lib/tree/ClassNode;"
                + "Ljava/lang/String;"
                + "Lorg/spongepowered/asm/mixin/extensibility/IMixinInfo;)V";
        assertEquals("org/spongepowered/asm/lib/",
                ASMRemapperTransformer.asmPackagePrefixOfDescriptor(desc));
    }

    @Test
    public void prefixFromUnshadedAndMixinBooterLegacyDescriptors() {
        assertEquals("org/objectweb/asm/",
                ASMRemapperTransformer.asmPackagePrefixOfDescriptor(
                        "(Ljava/lang/String;Lorg/objectweb/asm/tree/ClassNode;Ljava/lang/String;)V"));
        assertEquals("org/spongepowered/libraries/org/objectweb/asm/",
                ASMRemapperTransformer.asmPackagePrefixOfDescriptor(
                        "(Ljava/lang/String;Lorg/spongepowered/libraries/org/objectweb/asm/tree/ClassNode;Ljava/lang/String;)V"));
    }

    @Test
    public void prefixFromArrayParameterDescriptor() {
        assertEquals("org/spongepowered/asm/lib/",
                ASMRemapperTransformer.asmPackagePrefixOfDescriptor(
                        "(Ljava/lang/String;[[Lorg/spongepowered/asm/lib/tree/ClassNode;)V"));
    }

    @Test
    public void noClassNodeParameterYieldsNull() {
        assertNull(ASMRemapperTransformer.asmPackagePrefixOfDescriptor("(Ljava/lang/String;I)V"));
        assertNull(ASMRemapperTransformer.asmPackagePrefixOfDescriptor("Ljava/lang/String;"));
        assertNull(ASMRemapperTransformer.asmPackagePrefixOfDescriptor(
                "(Ljava/lang/String;Lorg/spongepowered/asm/lib/tree/ClassNode"));
    }
}
