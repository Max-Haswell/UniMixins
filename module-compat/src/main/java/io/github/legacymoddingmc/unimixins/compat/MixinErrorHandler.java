package io.github.legacymoddingmc.unimixins.compat;

import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class MixinErrorHandler implements IMixinErrorHandler {

    // Written from Mixin's transformer, which can run on class-loading
    // threads other than the main thread - hence a concurrent map with
    // synchronized lists, and defensive copies on read.
    private static final Map<String, List<String>> caughtMixinErrors = new ConcurrentHashMap<String, List<String>>();

    @Override
    public ErrorAction onPrepareError(IMixinConfig config, Throwable th, IMixinInfo mixin, ErrorAction action) {
        if (mixin != null) {
            for(String className : mixin.getTargetClasses()) {
                putError(className, th);
            }
        }
        return null;
    }

    @Override
    public ErrorAction onApplyError(String targetClassName, Throwable th, IMixinInfo mixin, ErrorAction action) {
        putError(targetClassName, th);
        return null;
    }

    private static void putError(String className, Throwable th) {
        if (className == null || th == null) {
            return;
        }
        List<String> errors = caughtMixinErrors.computeIfAbsent(className,
                k -> Collections.synchronizedList(new ArrayList<String>()));
        errors.add(th.toString());
    }

    public static List<String> getErrorsForClass(String className) {
        if (className == null) {
            return Collections.emptyList();
        }
        List<String> errors = caughtMixinErrors.get(className);
        if (errors == null) {
            return Collections.emptyList();
        }
        synchronized (errors) {
            return new ArrayList<String>(errors);
        }
    }
}
