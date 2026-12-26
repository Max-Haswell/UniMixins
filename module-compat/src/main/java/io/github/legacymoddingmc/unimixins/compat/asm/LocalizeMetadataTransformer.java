package io.github.legacymoddingmc.unimixins.compat.asm;

import static io.github.legacymoddingmc.unimixins.compat.CompatCore.LOGGER;
import static org.objectweb.asm.Opcodes.ALOAD;
import static org.objectweb.asm.Opcodes.ARETURN;
import static org.objectweb.asm.Opcodes.ASTORE;
import static org.objectweb.asm.Opcodes.INVOKESTATIC;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.Map;

/**
 * <p>FML 1.7.10 has no localisation support for {@code mcmod.info}
 * descriptions: the Mod List GUI shows the static {@code description}
 * string from the file, whatever the client's configured language is.
 * <p>To still show Russian descriptions when the client language is
 * Russian (and keep the original English ones otherwise), this transformer
 * hooks the return of {@code MetadataCollection.from(...)} - the single
 * point where every mod's {@code mcmod.info} is turned into metadata -
 * and rewrites the {@code description} field of UniMixins' own metadata
 * entries. Other mods' metadata is left untouched.
 */
public class LocalizeMetadataTransformer implements IClassTransformer {

    private static final String METADATA_COLLECTION = "cpw/mods/fml/common/discovery/MetadataCollection";
    private static final String HOOKS_OWNER = "io/github/legacymoddingmc/unimixins/compat/asm/LocalizeMetadataTransformer$Hooks";

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null) {
            return null;
        }
        if ("cpw.mods.fml.common.discovery.MetadataCollection".equals(transformedName)) {
            return doTransform(basicClass);
        }
        return basicClass;
    }

    private byte[] doTransform(byte[] bytes) {
        try {
            ClassNode classNode = new ClassNode();
            ClassReader classReader = new ClassReader(bytes);
            classReader.accept(classNode, 0);

            boolean patched = false;
            for (MethodNode m : classNode.methods) {
                if (!m.name.equals("from") || !Modifier.isStatic(m.access)) {
                    continue;
                }
                int resultVar = findCollectionVar(m);
                if (resultVar < 0) {
                    continue;
                }
                for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
                    if (i.getOpcode() == ARETURN) {
                        InsnList inject = new InsnList();
                        inject.add(new VarInsnNode(ALOAD, resultVar));
                        inject.add(new MethodInsnNode(INVOKESTATIC, HOOKS_OWNER, "localize", "(Ljava/lang/Object;)V", false));
                        m.instructions.insertBefore(i, inject);
                        patched = true;
                    }
                }
            }

            if (!patched) {
                LOGGER.warn("LocalizeMetadataTransformer: no MetadataCollection.from() return point found, descriptions will stay unlocalized");
                return bytes;
            }

            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            classNode.accept(writer);
            return writer.toByteArray();
        } catch (Exception e) {
            LOGGER.error("LocalizeMetadataTransformer: failed to transform MetadataCollection", e);
            return bytes;
        }
    }

    // Local variable holding the freshly constructed MetadataCollection:
    // the ASTORE right after its <init> call.
    private static int findCollectionVar(MethodNode m) {
        for (AbstractInsnNode i = m.instructions.getFirst(); i != null; i = i.getNext()) {
            if (i instanceof MethodInsnNode) {
                MethodInsnNode mi = (MethodInsnNode) i;
                if (mi.name.equals("<init>") && mi.owner.equals(METADATA_COLLECTION)) {
                    AbstractInsnNode next = i.getNext();
                    if (next instanceof VarInsnNode && next.getOpcode() == ASTORE) {
                        return ((VarInsnNode) next).var;
                    }
                }
            }
        }
        return -1;
    }

    public static class Hooks {

        // localize() runs once per discovered jar, so resolve the reflective
        // handles (and the language probe) once instead of per call. All
        // metadata entries share the single ModMetadata class.
        private static volatile Field metadataMapField;
        private static volatile Field modIdField;
        private static volatile Field versionField;
        private static volatile Field descriptionField;
        private static volatile Boolean russianCache;
        private static volatile boolean failureLogged;

        public static void localize(Object collection) {
            try {
                if (collection == null || !isRussian()) {
                    return;
                }

                Field mapField = metadataMapField;
                if (mapField == null) {
                    mapField = collection.getClass().getDeclaredField("metadataMap");
                    mapField.setAccessible(true);
                    metadataMapField = mapField;
                }
                Object metadataMapObj = mapField.get(collection);
                if (!(metadataMapObj instanceof Map)) {
                    return;
                }

                for (Object metadata : ((Map<?, ?>) metadataMapObj).values()) {
                    if (metadata == null) {
                        continue;
                    }
                    String russian = russianDescriptionFor(metadata);
                    if (russian != null) {
                        Field descField = descriptionField;
                        if (descField == null) {
                            descField = metadata.getClass().getField("description");
                            descriptionField = descField;
                        }
                        descField.set(metadata, russian);
                    }
                }
            } catch (Throwable t) {
                // Localisation is cosmetic; never break mod discovery over
                // it. Log only once: a persistent reflective failure would
                // otherwise repeat this warning for every discovered jar.
                if (!failureLogged) {
                    failureLogged = true;
                    LOGGER.warn("Failed to localize UniMixins mod metadata descriptions", t);
                }
            }
        }

        private static boolean isRussian() {
            Boolean cached = russianCache;
            if (cached != null && cached) {
                return true;
            }
            // Probe the game language first, then JVM/OS locale. Mod
            // discovery runs before the client's language files are fully
            // loaded in some launchers, so any Russian signal wins. Only a
            // positive result is cached: a negative one may simply mean the
            // client language was not set yet at first probe, and the probe
            // is cheap (three string checks) compared to mod discovery.
            boolean result = probeRussian();
            if (result) {
                russianCache = Boolean.TRUE;
            }
            return result;
        }

        private static boolean probeRussian() {
            String fmlLanguage = null;
            try {
                fmlLanguage = cpw.mods.fml.common.FMLCommonHandler.instance().getCurrentLanguage();
            } catch (Throwable ignored) {
            }
            if (isRussianTag(fmlLanguage)) {
                return true;
            }
            if (isRussianTag(System.getProperty("user.language"))) {
                return true;
            }
            return isRussianTag(Locale.getDefault().getLanguage());
        }

        // Package-private for tests. Exact "ru" or a "ru_"/"ru-" prefix:
        // a blanket startsWith("ru") would also fire for unrelated language
        // codes such as "run" (Rundi).
        static boolean isRussianTag(String tag) {
            if (tag == null) {
                return false;
            }
            String lower = tag.toLowerCase(Locale.ROOT);
            return lower.equals("ru") || lower.startsWith("ru_") || lower.startsWith("ru-");
        }

        private static String russianDescriptionFor(Object metadata) throws Exception {
            Field idField = modIdField;
            if (idField == null) {
                idField = metadata.getClass().getField("modId");
                modIdField = idField;
            }
            Object modIdObj = idField.get(metadata);
            if (!(modIdObj instanceof String)) {
                return null;
            }
            String modId = (String) modIdObj;

            // The version is only read for the modules whose Russian text
            // embeds it: localize() runs once per discovered jar, so reading
            // it reflectively for every other mod (and for the modules whose
            // text does not use it) was pure overhead.
            switch (modId) {
                case "unimixins":
                    return "UniMixins — единый (композитный) jar, состоящий из следующих модулей:\n"
                            + "Mixin (UniMix); Совместимость; Mixingasm; SpongeMixins; MixinBooterLegacy; GTNHMixins; MixinExtras.\n"
                            + "Авторы оригинала: makamys";
                case "unimixins-mixin":
                    return "Модуль UniMixins, предоставляющий форк Mixin — UniMix (версия: " + metadataVersion(metadata) + ").";
                case "unimixins-compat":
                    return "Модуль UniMixins, улучшающий совместимость и помогающий в отладке крашей.";
                case "unimixins-compatfuture":
                    return "Модуль UniMixins, делающий мод пригодным для использования на версиях 1.8.9 ~ 1.12.2.";
                case "mixingasm":
                    return "Модуль UniMixins, реализующий Mixingasm (версия: " + metadataVersion(metadata) + ").";
                case "spongemixins":
                    return "Модуль UniMixins, эмулирующий SpongeMixins (версия: " + metadataVersion(metadata) + ").";
                case "mixinbooterlegacy":
                    return "Модуль UniMixins, предоставляющий возможности MixinBooterLegacy и MixinExtras в пакете MixinBooterLegacy.";
                case "gtnhmixins":
                    return "Модуль UniMixins, предоставляющий дополнения GTNHMixins и MixinExtras в пакете GTNH.\nЗависит от: SpongeMixins";
                case "mixinextras":
                    return "Модуль UniMixins, предоставляющий MixinExtras (версия: " + metadataVersion(metadata) + ").";
                default:
                    return null;
            }
        }

        private static String metadataVersion(Object metadata) {
            try {
                Field verField = versionField;
                if (verField == null) {
                    verField = metadata.getClass().getField("version");
                    versionField = verField;
                }
                Object versionObj = verField.get(metadata);
                return versionObj instanceof String ? (String) versionObj : "";
            } catch (Exception ignored) {
                return "";
            }
        }
    }
}
