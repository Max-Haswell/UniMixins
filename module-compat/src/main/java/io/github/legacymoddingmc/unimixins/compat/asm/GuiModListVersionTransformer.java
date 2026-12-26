package io.github.legacymoddingmc.unimixins.compat.asm;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static io.github.legacymoddingmc.unimixins.compat.CompatCore.LOGGER;

/**
 * <p>FML's mod list prints the version as {@code "Version: %s (%s)"} with the
 * display version followed by the internal version. For most mods the two
 * are identical, so the parenthetical just repeats the same value - and for
 * mcmod.info-style parent containers like ours the internal one even came
 * out mangled by token replacement ("@14@"). Rewriting the format string to
 * a single placeholder removes the redundant parenthetical;
 * {@link String#format} simply ignores the now-unused second argument, so
 * no stack manipulation is needed. If the literal is absent (a differently
 * built GuiModList), the class is returned unchanged.
 */
public class GuiModListVersionTransformer implements IClassTransformer {
    private static final String OLD_FORMAT = "Version: %s (%s)";
    private static final String NEW_FORMAT = "Version: %s";

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if(basicClass == null) return null;
        if(!"cpw.mods.fml.client.GuiModList".equals(name) && !"cpw.mods.fml.client.GuiModList".equals(transformedName)) return basicClass;

        try {
            return doTransform(basicClass);
        } catch (Exception e) {
            // Cosmetic fix only: never let it abort loading of GuiModList.
            LOGGER.error("Failed to transform GuiModList to drop the duplicated version; leaving it unchanged", e);
            return basicClass;
        }
    }

    private byte[] doTransform(byte[] basicClass) {
        ClassReader reader = new ClassReader(basicClass);
        ClassNode classNode = new ClassNode();
        reader.accept(classNode, 0);

        boolean patched = false;
        for(MethodNode method : classNode.methods) {
            for(int i = 0; i < method.instructions.size(); i++) {
                AbstractInsnNode insn = method.instructions.get(i);
                if(insn instanceof LdcInsnNode) {
                    LdcInsnNode ldc = (LdcInsnNode)insn;
                    if(OLD_FORMAT.equals(ldc.cst)) {
                        ldc.cst = NEW_FORMAT;
                        patched = true;
                    }
                }
            }
        }
        if(!patched) return basicClass;

        LOGGER.info("Transforming GuiModList to drop the duplicated version in the mod list");
        ClassWriter writer = new ClassWriter(reader, 0);
        classNode.accept(writer);
        return writer.toByteArray();
    }
}
