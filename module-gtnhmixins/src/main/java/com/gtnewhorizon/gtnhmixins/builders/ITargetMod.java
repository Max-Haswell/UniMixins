package com.gtnewhorizon.gtnhmixins.builders;

// Common abstraction (relocated into this module by shadow), NOT
// net.minecraftforge.fml.common.versioning.ComparableVersion: that class
// only exists on 1.8.9+ and is a compileOnly stub here, so referencing it
// directly would throw NoClassDefFoundError on a 1.7.10 runtime.
import io.github.legacymoddingmc.unimixins.common.abstraction.ComparableVersion;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;

import javax.annotation.Nonnull;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * This interface is used to identify mods targeted by the {@link com.gtnewhorizon.gtnhmixins.builders.IMixins}
 * and {@link com.gtnewhorizon.gtnhmixins.builders.ITransformers} system. It provides a flexible mechanism for
 * conditionally applying mixins or asm transformers based on the presence or absence of other mods during runtime.
 * You can declare your targeted mods in an enum, although it's not required to be an enum.
 * <pre>
 * {@code
 * public enum TargetMods implements ITargetMod {
 *
 *     COFHCORE("cofh.asm.LoadingPlugin", "CoFHCore"),
 *     OPTIFINE("optifine.OptiFineForgeTweaker", "Optifine");
 *
 *     private final TargetModBuilder builder;
 *
 *     TargetMods(String coreModClass, String modId) {
 *         this.builder = new TargetModBuilder().setCoreModClass(coreModClass).setModId(modId);
 *     }
 *
 *     @Override
 *     public TargetModBuilder getBuilder() {
 *         return builder;
 *     }
 * }
 * }
 * </pre>
 */
public interface ITargetMod {

    @Nonnull
    TargetModBuilder getBuilder();

    class Predicates {

        public static Predicate<String> equals(String str) {
            return s -> Objects.equals(s, str);
        }

        public static Predicate<String> contains(String str) {
            return s -> s != null && str != null && s.contains(str);
        }

        public static Predicate<String> endsWith(String str) {
            return s -> s != null && str != null && s.endsWith(str);
        }

        public static Predicate<String> startsWith(String str) {
            return s -> s != null && str != null && s.startsWith(str);
        }

        public static Predicate<String> matches(String str) {
            return s -> s != null && str != null && s.matches(str);
        }

        /**
         * Returns a predicate that is true if the version being tested is greater than the version provided.
         */
        public static Predicate<String> versionGreater(String version) {
            return s -> s != null && version != null && new ComparableVersion(s).compareTo(new ComparableVersion(version)) > 0;
        }

        /**
         * Returns a predicate that is true if the version being tested is lower than the version provided.
         */
        public static Predicate<String> versionLower(String version) {
            return s -> s != null && version != null && new ComparableVersion(s).compareTo(new ComparableVersion(version)) < 0;
        }

        /**
         * If the class targeted by this test has a {@link cpw.mods.fml.common.Mod} annotation, this test will parse the annotation and
         * test it against the predicates. At least one of the predicates must be non-null, this test will return true if all the predicates are true.
         */
        public static Predicate<ClassNode> testModAnnotation(Predicate<String> modIdTest, Predicate<String> modNameTest, Predicate<String> modVersionTest) {
            if (modIdTest == null && modNameTest == null && modVersionTest == null) {
                throw new IllegalArgumentException("At least one of the Mod Annotation test predicates must be non null");
            }
            return cn -> {
                if (cn.visibleAnnotations == null) return false;
                for (AnnotationNode annotation : cn.visibleAnnotations) {
                    if ("Lcpw/mods/fml/common/Mod;".equals(annotation.desc)) {
                        if (annotation.values != null) {
                            String modId = "";
                            String modName = "";
                            String modVersion = "";
                            final List<Object> values = annotation.values;
                            final int size = values.size();
                            for (int i = 0; i < size - 1; i += 2) {
                                Object name = values.get(i);
                                Object value = values.get(i + 1);
                                if (name instanceof String && value instanceof String) {
                                    if ("modid".equals(name)) {
                                        modId = (String) value;
                                    } else if ("name".equals(name)) {
                                        modName = (String) value;
                                    } else if ("version".equals(name)) {
                                        modVersion = (String) value;
                                    }
                                }
                            }
                            boolean test = true;
                            if (modIdTest != null) {
                                test = /*test &&*/ modIdTest.test(modId);
                            }
                            if (modNameTest != null) {
                                test = test && modNameTest.test(modName);
                            }
                            if (modVersionTest != null) {
                                test = test && modVersionTest.test(modVersion);
                            }
                            return test;
                        }
                    }
                }
                return false;
            };
        }
    }
}
