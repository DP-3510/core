package io.github.dp3510.core.core;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.modules.MainModule;

public class CoreVersionTest {

    private static final String EXPECTED_CORE_VERSION = "2.0.0-beta-01-SNAPSHOT";

    @Test
    public void testCoreVersionIsFilteredFromBuild() {
        assertNotNull(CoreVersion.get());
        assertNotEquals("unknown", CoreVersion.get());
        assertFalse(CoreVersion.get().contains("${project.version}"));
    }

    @Test
    public void testCoreVersionIsExactlyTwoZeroBetaOneSnapshot() {
        assertEquals(EXPECTED_CORE_VERSION, CoreVersion.get());
    }

    @Test
    public void testMainModuleExposesSameRuntimeVersion() {
        assertEquals(EXPECTED_CORE_VERSION, new MainModule().CORE_VERSION);
        assertEquals(CoreVersion.get(), new MainModule().CORE_VERSION);
    }
}
