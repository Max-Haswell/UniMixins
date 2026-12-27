package io.github.legacymoddingmc.unimixins.common.classpath.dedup;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

public class DedupTweakerTest {

    @Test
    public void hooksAreHarmlessNoOpsWithoutLauncherState() {
        // Without a running launcher (no blackboard tweaks queued) the
        // tweaker's hooks must simply do nothing instead of throwing -
        // startup must never depend on queue cleanup succeeding.
        DedupTweaker tweaker = new DedupTweaker();
        try {
            tweaker.acceptOptions(null, null, null, null);
            tweaker.injectIntoClassLoader(null);
        } catch (Throwable t) {
            fail("DedupTweaker hooks must not throw: " + t);
        }
        assertNotNull(tweaker.getLaunchArguments());
        assertEquals(0, tweaker.getLaunchArguments().length);
    }
}
