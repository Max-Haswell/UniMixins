package io.github.legacymoddingmc.unimixins.compat.asm;

import static io.github.legacymoddingmc.unimixins.compat.CompatCore.LOGGER;

import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraft.launchwrapper.Launch;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * <p>The ASM package name used by Mixin differs between mixin loaders. This transformer remaps references to ASM to use the
 * correct package name for the current runtime environment, allowing mods to work regardless of what mixin loader they
 * were compiled against.</p>
 * <p>The following packages are remapped:</p>
 * <li><code>org.spongepowered.libraries.org.objectweb.asm</code> (MixinBooterLegacy, GTNHMixins) in all classes</li>
 * <li><code>org.spongepowered.asm.lib</code> (Mixin 0.7, UniMixins) in all classes</li>
 * <li><code>org.objectweb.asm</code> (Mixin 0.8) in classes implementing {@link org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin} or annotated with {@link io.github.legacymoddingmc.unimixins.compat.api.RemapASMForMixin}</li>
 * <p>Implemented as a direct constant-pool rewrite instead of driving an ASM library: the ASM version on the
 * LaunchWrapper classpath varies (5.x on stock LaunchWrapper, 9.x under RetroFuturaBootstrap) and old versions reject
 * newer class files ("Unsupported class major version 71" for the Java 27 bytecode this fork targets). Rewriting the
 * Utf8 constants that hold internal names and type descriptors needs no ASM at all, keeps every other constant-pool
 * index stable, and works for any class-file major version. Any parse failure fails open (the class is returned
 * unchanged) instead of aborting its loading.</p>
 */

public class ASMRemapperTransformer implements IClassTransformer {

    private static final String ASM_PACKAGE_UNSHADED = "org/objectweb/asm/";
    private static final String ASM_PACKAGE_LEGACY = "org/spongepowered/asm/lib/";
    private static final String ASM_PACKAGE_MBL = "org/spongepowered/libraries/org/objectweb/asm/";
    private static final String REMAP_ANNOTATION = "Lio/github/legacymoddingmc/unimixins/compat/api/RemapASMForMixin;";
    private static final String MIXIN_CONFIG_PLUGIN = "org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin";

    private static final List<String> ASM_PACKAGE_PREFIXES = Arrays.asList(
            ASM_PACKAGE_UNSHADED,
            ASM_PACKAGE_LEGACY,
            ASM_PACKAGE_MBL
    );

    private static volatile String realASMPackagePrefix;
    private final BytePatternMatcher wrongAsmMatcher;
    private final BytePatternMatcher shadedAsmMatcher;
    private final BytePatternMatcher remapAnnotationMatcher;

    public ASMRemapperTransformer() {
        final String[] wrongAsmPackagePrefixes = ASM_PACKAGE_PREFIXES.stream()
                .filter(x -> !x.equals(getRealASMPackagePrefix()))
                .toArray(String[]::new);

        final String[] shadedAsmPackagePrefixes = new String[] { ASM_PACKAGE_LEGACY, ASM_PACKAGE_MBL };

        this.wrongAsmMatcher = new BytePatternMatcher(wrongAsmPackagePrefixes, BytePatternMatcher.Mode.Contains);
        this.shadedAsmMatcher = new BytePatternMatcher(shadedAsmPackagePrefixes, BytePatternMatcher.Mode.Contains);
        this.remapAnnotationMatcher = new BytePatternMatcher(REMAP_ANNOTATION, BytePatternMatcher.Mode.Equals);
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null) {
            return null;
        }
        if (transformedName == null) {
            return basicClass;
        }
        // The runtime's own Mixin/ASM classes (org.spongepowered.*) and the
        // ASM library classes themselves (org.objectweb.asm.*) are compiled
        // against the real ASM package by construction, so they can never
        // need remapping - skip scanning their (often large) bytecode. The
        // same applies to the libraries that ship with the game/launcher.
        if (transformedName.startsWith("io.github.legacymoddingmc.unimixins.compat.asm.")
            || transformedName.startsWith("com.google.")
            || transformedName.startsWith("org.apache.")
            || transformedName.startsWith("org.objectweb.asm.")
            || transformedName.startsWith("org.spongepowered.")
        ) {
            return basicClass;
        }

        // Fast pre-filter: the wrong-ASM package prefixes are plain ASCII, and
        // class-file UTF8 constants store ASCII verbatim, so if the prefix does
        // not occur anywhere in the raw bytes it cannot occur in the constant
        // pool either. Only a positive hit (a superset of the real check below)
        // falls through to the exact constant-pool logic, so remapping
        // behaviour is unchanged - this merely avoids parsing the overwhelming
        // majority of classes that reference no foreign ASM package at all.
        if (!wrongAsmMatcher.matches(basicClass, 0, basicClass.length)) {
            return basicClass;
        }

        try {
            ParsedClassFile parsed = parseClassFile(basicClass);

            if (!anyUtf8Matches(parsed, wrongAsmMatcher)) return basicClass;

            boolean doRemap = anyUtf8Matches(parsed, shadedAsmMatcher)
                    || parsed.interfaces.contains(MIXIN_CONFIG_PLUGIN)
                    || anyUtf8Matches(parsed, remapAnnotationMatcher);

            if (!doRemap) {
                return basicClass;
            }

            LOGGER.info("Transforming class {} to fit current mixin environment.", transformedName);
            return remapClassFile(basicClass, parsed);
        } catch (Exception e) {
            // Fail open: an exception escaping transform() would abort loading
            // of this class (and likely the whole game); leaving it unremapped
            // at least lets classes that merely mention a foreign ASM prefix
            // in passing load normally.
            LOGGER.warn("Failed to remap ASM references in class {}, leaving it unchanged", transformedName, e);
            return basicClass;
        }
    }

    private static boolean anyUtf8Matches(ParsedClassFile parsed, BytePatternMatcher matcher) {
        for (CpEntry entry : parsed.entries) {
            if (entry != null && entry.tag == 1 && matcher.matches(entry.utf8, 0, entry.utf8.length)) {
                return true;
            }
        }
        return false;
    }

    private byte[] remapClassFile(byte[] bytes, ParsedClassFile parsed) {
        final String realPrefix = getRealASMPackagePrefix();
        final byte[] realPrefixBytes = realPrefix.getBytes(StandardCharsets.UTF_8);

        final List<byte[]> wrongPrefixes = new ArrayList<byte[]>();
        for (String prefix : ASM_PACKAGE_PREFIXES) {
            if (!prefix.equals(realPrefix)) {
                wrongPrefixes.add(prefix.getBytes(StandardCharsets.UTF_8));
            }
        }
        final byte[][] wrongPrefixBytes = wrongPrefixes.toArray(new byte[0][]);

        final ByteArrayOutputStream out = new ByteArrayOutputStream(bytes.length + 256);
        // Header (magic, minor, major, constant_pool_count) is unchanged:
        // remapping only rewrites Utf8 entry contents in place, so every
        // constant-pool index keeps pointing at the same entry.
        out.write(bytes, 0, 10);
        for (int i = 1; i < parsed.entries.size(); i++) {
            CpEntry entry = parsed.entries.get(i);
            if (entry == null) {
                continue; // second slot of a long/double entry: no bytes of its own
            }
            if (entry.tag == 1) {
                byte[] remapped = remapUtf8Bytes(entry.utf8, wrongPrefixBytes, realPrefixBytes);
                if (remapped != entry.utf8) {
                    if (remapped.length > 0xFFFF) {
                        throw new IllegalArgumentException("Remapped constant pool entry exceeds the Utf8 length limit");
                    }
                    out.write(1);
                    out.write((remapped.length >>> 8) & 0xFF);
                    out.write(remapped.length & 0xFF);
                    out.write(remapped, 0, remapped.length);
                    continue;
                }
            }
            out.write(bytes, entry.offset, entry.length);
        }
        // Everything after the constant pool (access flags, fields, methods,
        // attributes) references pool entries by index, not by byte offset.
        out.write(bytes, parsed.cpEnd, bytes.length - parsed.cpEnd);
        return out.toByteArray();
    }

    /**
     * Replaces wrong ASM package prefixes in one Utf8 constant. Internal names
     * appear at the very start of the entry; type descriptors and signatures
     * carry them right after an {@code 'L'} (e.g.
     * {@code "(Lorg/objectweb/asm/tree/ClassNode;)V"}), so both forms are
     * rewritten. Returns the input array unchanged when nothing matched.
     */
    private static byte[] remapUtf8Bytes(byte[] utf8, byte[][] wrongPrefixes, byte[] realPrefix) {
        ByteArrayOutputStream out = null;
        int copiedUpTo = 0;
        int i = 0;
        while (i < utf8.length) {
            int prefixLength = -1;
            boolean afterL = false;
            if (i == 0) {
                prefixLength = wrongPrefixLengthAt(utf8, 0, wrongPrefixes);
            }
            if (prefixLength < 0 && utf8[i] == 'L') {
                prefixLength = wrongPrefixLengthAt(utf8, i + 1, wrongPrefixes);
                afterL = prefixLength >= 0;
            }
            if (prefixLength >= 0) {
                if (out == null) {
                    out = new ByteArrayOutputStream(utf8.length + 32);
                }
                // For the 'L' form, copy up to and including the 'L' itself;
                // for the at-start form, copy nothing before the prefix.
                out.write(utf8, copiedUpTo, i - copiedUpTo + (afterL ? 1 : 0));
                out.write(realPrefix, 0, realPrefix.length);
                i += prefixLength + (afterL ? 1 : 0);
                copiedUpTo = i;
                continue;
            }
            i++;
        }
        if (out == null) {
            return utf8;
        }
        out.write(utf8, copiedUpTo, utf8.length - copiedUpTo);
        return out.toByteArray();
    }

    private static int wrongPrefixLengthAt(byte[] bytes, int offset, byte[][] wrongPrefixes) {
        for (byte[] prefix : wrongPrefixes) {
            if (startsWith(bytes, offset, prefix)) {
                return prefix.length;
            }
        }
        return -1;
    }

    private static boolean startsWith(byte[] bytes, int offset, byte[] prefix) {
        if (offset < 0 || offset + prefix.length > bytes.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (bytes[offset + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String getRealASMPackagePrefix() {
        if(realASMPackagePrefix == null) {
            try {
                byte[] bytes = Launch.classLoader.getClassBytes("org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin");
                if (bytes == null) {
                    throw new IllegalArgumentException("IMixinConfigPlugin class bytes not found");
                }
                ParsedClassFile parsed = parseClassFile(bytes);
                String desc = findMethodDescriptor(bytes, parsed, "preApply");
                if (desc == null) {
                    // Fail fast instead of silently generating remapped names with a bogus "UNKNOWN" prefix
                    throw new IllegalStateException("IMixinConfigPlugin.preApply not found; cannot determine the package prefix of Mixin's shaded ASM");
                }
                String prefix = asmPackagePrefixOfDescriptor(desc);
                if (prefix == null) {
                    throw new IllegalStateException("IMixinConfigPlugin.preApply descriptor has no ClassNode parameter: " + desc);
                }
                realASMPackagePrefix = prefix;
            } catch (IllegalStateException e) {
                throw e;
            } catch (Exception e) {
                LOGGER.error("Failed to determine real package prefix of Mixin's shaded ASM", e);
                throw new IllegalStateException("Failed to determine real package prefix of Mixin's shaded ASM", e);
            }

            LOGGER.debug("Resolved real package prefix to: " + realASMPackagePrefix);
        }
        return realASMPackagePrefix;
    }

    private static String findMethodDescriptor(byte[] bytes, ParsedClassFile parsed, String methodName) {
        int pos = parsed.cpEnd;
        require(bytes, pos, 8);
        pos += 6; // access_flags, this_class, super_class
        int interfacesCount = readUnsignedShort(bytes, pos);
        pos += 2 + 2 * interfacesCount;
        pos = skipMembers(bytes, pos); // fields

        require(bytes, pos, 2);
        int methodsCount = readUnsignedShort(bytes, pos);
        pos += 2;
        for (int i = 0; i < methodsCount; i++) {
            require(bytes, pos, 6);
            int nameIndex = readUnsignedShort(bytes, pos + 2);
            int descIndex = readUnsignedShort(bytes, pos + 4);
            pos += 6;
            if (methodName.equals(utf8Of(parsed.entries, nameIndex))) {
                return utf8Of(parsed.entries, descIndex);
            }
            pos = skipAttributes(bytes, pos);
        }
        return null;
    }

    private static int skipMembers(byte[] bytes, int pos) {
        require(bytes, pos, 2);
        int count = readUnsignedShort(bytes, pos);
        pos += 2;
        for (int i = 0; i < count; i++) {
            require(bytes, pos, 6);
            pos += 6;
            pos = skipAttributes(bytes, pos);
        }
        return pos;
    }

    private static int skipAttributes(byte[] bytes, int pos) {
        require(bytes, pos, 2);
        int count = readUnsignedShort(bytes, pos);
        pos += 2;
        for (int i = 0; i < count; i++) {
            require(bytes, pos, 6);
            long length = readUnsignedInt(bytes, pos + 2);
            pos += 6;
            if (length > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Attribute length out of range: " + length);
            }
            require(bytes, pos, (int) length);
            pos += (int) length;
        }
        return pos;
    }

    private static String classNameOf(List<CpEntry> entries, int index) {
        CpEntry entry = cpEntry(entries, index);
        if (entry.tag != 7) {
            throw new IllegalArgumentException("Constant pool entry " + index + " is not a class");
        }
        return utf8Of(entries, entry.index1);
    }

    private static String utf8Of(List<CpEntry> entries, int index) {
        CpEntry entry = cpEntry(entries, index);
        if (entry.tag != 1) {
            throw new IllegalArgumentException("Constant pool entry " + index + " is not a Utf8");
        }
        return new String(entry.utf8, StandardCharsets.UTF_8);
    }

    private static CpEntry cpEntry(List<CpEntry> entries, int index) {
        if (index <= 0 || index >= entries.size()) {
            throw new IllegalArgumentException("Constant pool index out of range: " + index);
        }
        CpEntry entry = entries.get(index);
        if (entry == null) {
            throw new IllegalArgumentException("Constant pool index " + index + " has no entry (second slot of a long/double)");
        }
        return entry;
    }

    private static ParsedClassFile parseClassFile(byte[] bytes) {
        if (bytes.length < 10 || readInt(bytes, 0) != 0xCAFEBABE) {
            throw new IllegalArgumentException("Not a class file");
        }
        int cpCount = readUnsignedShort(bytes, 8);
        List<CpEntry> entries = new ArrayList<CpEntry>(cpCount);
        entries.add(null); // index 0 is unused

        int pos = 10;
        int i = 1;
        while (i < cpCount) {
            int entryOffset = pos;
            require(bytes, pos, 1);
            int tag = bytes[pos] & 0xFF;
            pos++;

            CpEntry entry = new CpEntry();
            entry.tag = tag;
            entry.offset = entryOffset;

            switch (tag) {
                case 1: { // CONSTANT_Utf8
                    require(bytes, pos, 2);
                    int len = readUnsignedShort(bytes, pos);
                    pos += 2;
                    require(bytes, pos, len);
                    entry.utf8 = Arrays.copyOfRange(bytes, pos, pos + len);
                    pos += len;
                    break;
                }
                case 3: // CONSTANT_Integer
                case 4: // CONSTANT_Float
                    require(bytes, pos, 4);
                    pos += 4;
                    break;
                case 5: // CONSTANT_Long
                case 6: // CONSTANT_Double
                    require(bytes, pos, 8);
                    pos += 8;
                    break;
                case 7:  // CONSTANT_Class
                case 8:  // CONSTANT_String
                case 16: // CONSTANT_MethodType
                case 19: // CONSTANT_Module
                case 20: // CONSTANT_Package
                    require(bytes, pos, 2);
                    entry.index1 = readUnsignedShort(bytes, pos);
                    pos += 2;
                    break;
                case 9:  // CONSTANT_Fieldref
                case 10: // CONSTANT_Methodref
                case 11: // CONSTANT_InterfaceMethodref
                case 12: // CONSTANT_NameAndType
                case 17: // CONSTANT_Dynamic
                case 18: // CONSTANT_InvokeDynamic
                    require(bytes, pos, 4);
                    entry.index1 = readUnsignedShort(bytes, pos);
                    entry.index2 = readUnsignedShort(bytes, pos + 2);
                    pos += 4;
                    break;
                case 15: // CONSTANT_MethodHandle
                    require(bytes, pos, 3);
                    entry.index1 = bytes[pos] & 0xFF;
                    entry.index2 = readUnsignedShort(bytes, pos + 1);
                    pos += 3;
                    break;
                default:
                    throw new IllegalArgumentException("Unknown constant pool tag " + tag + " at offset " + entryOffset);
            }

            entry.length = pos - entryOffset;
            entries.add(entry);
            if (tag == 5 || tag == 6) {
                entries.add(null); // long/double entries occupy two pool slots
                i++;
            }
            i++;
        }

        int cpEnd = pos;
        require(bytes, pos, 6);
        pos += 6; // access_flags, this_class, super_class
        int interfacesCount = readUnsignedShort(bytes, pos);
        pos += 2;
        List<String> interfaces = new ArrayList<String>(interfacesCount);
        for (int k = 0; k < interfacesCount; k++) {
            require(bytes, pos, 2);
            int index = readUnsignedShort(bytes, pos);
            pos += 2;
            interfaces.add(classNameOf(entries, index));
        }

        return new ParsedClassFile(entries, cpEnd, interfaces);
    }

    /**
     * Extracts the shaded ASM package prefix from a {@code preApply}
     * descriptor: the internal name of its ClassNode parameter is
     * {@code "<prefix>tree/ClassNode"}, and the prefix in front of it is the
     * ASM package this runtime actually uses. The parameter tokens are
     * walked and matched by name instead of counting {@code 'L'} tokens
     * positionally, so a signature with extra parameters before ClassNode
     * (or array parameters) cannot shift the extraction onto the wrong type
     * and fail transformer registration. Package-private for tests.
     */
    static String asmPackagePrefixOfDescriptor(String desc) {
        final String classNodeSuffix = "tree/ClassNode";
        int i = desc.indexOf('(');
        if (i < 0) {
            return null;
        }
        i++;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == ')') {
                break;
            }
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi < 0) {
                    return null;
                }
                String name = desc.substring(i + 1, semi);
                if (name.endsWith(classNodeSuffix)) {
                    return name.substring(0, name.length() - classNodeSuffix.length());
                }
                i = semi + 1;
            } else {
                // Primitive type letter, '[' array marker, or (after '[')
                // the element type handled by the 'L' branch above.
                i++;
            }
        }
        return null;
    }

    private static void require(byte[] bytes, int offset, int length) {
        if (offset < 0 || length < 0 || offset + length > bytes.length) {
            throw new IllegalArgumentException("Truncated class file at offset " + offset);
        }
    }

    private static int readUnsignedShort(byte[] bytes, int offset) {
        require(bytes, offset, 2);
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static int readInt(byte[] bytes, int offset) {
        require(bytes, offset, 4);
        return ((bytes[offset] & 0xFF) << 24)
                | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static long readUnsignedInt(byte[] bytes, int offset) {
        require(bytes, offset, 4);
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (long) (bytes[offset + 3] & 0xFF);
    }

    private static class CpEntry {
        int tag;
        int offset;
        int length;
        byte[] utf8;
        int index1;
        int index2;
    }

    private static class ParsedClassFile {
        final List<CpEntry> entries;
        final int cpEnd;
        final List<String> interfaces;

        ParsedClassFile(List<CpEntry> entries, int cpEnd, List<String> interfaces) {
            this.entries = entries;
            this.cpEnd = cpEnd;
            this.interfaces = interfaces;
        }
    }
}
