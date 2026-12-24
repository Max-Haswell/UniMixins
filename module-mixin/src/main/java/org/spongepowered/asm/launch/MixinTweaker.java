package org.spongepowered.asm.launch;

import java.io.File;
import java.util.List;

import org.spongepowered.asm.launch.platform.CommandLineOptions;

import net.minecraft.launchwrapper.ITweaker;
import net.minecraft.launchwrapper.Launch;
import net.minecraft.launchwrapper.LaunchClassLoader;

/**
 * UniMixins replacement for the upstream {@code MixinTweaker}.
 * <p>
 * The upstream tweaker calls {@link MixinBootstrap#start()} from its
 * constructor. {@code start()} initialises the Mixin service
 * ({@code MixinService.getService().init()}), and
 * {@code MixinServiceLaunchWrapper.init()} logs
 * "MixinBootstrap.doInit() called during a tweak constructor!" when the
 * {@code Launch.launch} frame is within the top few stack frames - which
 * depends on how shallow the launcher's tweak-instantiation stack is
 * (e.g. RetroFuturaBootstrap instantiates tweakers with far fewer
 * intermediate frames than vanilla LaunchWrapper's reflective
 * {@code Class.newInstance()} path, so the error fires there even though
 * the same code is silent under vanilla launchers).
 * <p>
 * Starting the bootstrap from {@link #acceptOptions} instead - the
 * lifecycle point {@code doInit()} was designed for - removes the cause
 * rather than the symptom. The one thing that must still happen during
 * construction is registering {@code EnvironmentStateTweaker} in the
 * "TweakClasses" blackboard list, exactly what
 * {@code MixinServiceLaunchWrapper.init()} would have done: LaunchWrapper
 * is still iterating that list while tweakers are being constructed, so
 * the state tweaker appended here is picked up by the same loop.
 */
public class MixinTweaker implements ITweaker {

    private static final String BLACKBOARD_KEY_TWEAKCLASSES = "TweakClasses";
    private static final String STATE_TWEAKER = "org.spongepowered.asm.mixin.EnvironmentStateTweaker";

    public MixinTweaker() {
        // Register the environment state tweaker now (it must be in the
        // tweak list before LaunchWrapper finishes instantiating tweakers),
        // but defer the actual bootstrap/service initialisation to
        // acceptOptions() - see class javadoc.
        Object tweakClassesObj = Launch.blackboard.get(BLACKBOARD_KEY_TWEAKCLASSES);
        if (tweakClassesObj instanceof List) {
            @SuppressWarnings("unchecked")
            List<String> tweakClasses = (List<String>) tweakClassesObj;
            if (!tweakClasses.contains(STATE_TWEAKER)) {
                tweakClasses.add(STATE_TWEAKER);
            }
        }
    }

    @Override
    public final void acceptOptions(List<String> args, File gameDir, File assetsDir, String profile) {
        MixinBootstrap.start();
        MixinBootstrap.doInit(CommandLineOptions.ofArgs(args));
    }

    @Override
    public final void injectIntoClassLoader(LaunchClassLoader classLoader) {
        MixinBootstrap.inject();
    }

    @Override
    public String getLaunchTarget() {
        return MixinBootstrap.getPlatform().getLaunchTarget();
    }

    @Override
    public String[] getLaunchArguments() {
        return new String[]{};
    }
}
