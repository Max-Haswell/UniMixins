package io.github.legacymoddingmc.unimixins.compat.asm;

import static io.github.legacymoddingmc.unimixins.compat.CompatCore.LOGGER;

import net.minecraft.launchwrapper.IClassTransformer;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * <p>Debug aid for {@code MixinTargetAlreadyLoadedException} hunts: when the
 * system property {@code unimixins.trackClassLoads} lists comma-separated
 * fully-qualified class names (e.g.
 * {@code -Dunimixins.trackClassLoads=net.minecraft.client.Minecraft,com.example.Foo}),
 * the first transformation of each listed class logs the current thread's
 * stack trace - i.e. exactly which code triggered loading that class.
 * <p>Disabled entirely (not even registered) unless the property is set.
 */
public class TrackClassLoadsTransformer implements IClassTransformer {

    private static final Set<String> TRACKED = parseTracked();
    private static final Set<String> SEEN = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());

    public static boolean isEnabled() {
        return !TRACKED.isEmpty();
    }

    private static Set<String> parseTracked() {
        Set<String> tracked = new HashSet<String>();
        String property = System.getProperty("unimixins.trackClassLoads", "");
        for (String name : property.split(",")) {
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) {
                tracked.add(trimmed);
            }
        }
        return Collections.unmodifiableSet(tracked);
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass != null && TRACKED.contains(transformedName) && SEEN.add(transformedName)) {
            StringBuilder stack = new StringBuilder();
            for (StackTraceElement element : Thread.currentThread().getStackTrace()) {
                stack.append("\n\tat ").append(element);
            }
            LOGGER.info("Tracked class {} was loaded/transformed with stack trace:{}", transformedName, stack);
        }
        return basicClass;
    }
}
