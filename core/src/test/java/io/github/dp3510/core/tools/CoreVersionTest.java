package io.github.dp3510.core.tools;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.configs.MainConfigurations;

public class CoreVersionTest {

    private static final String EXPECTED_CORE_VERSION = "1.5.1-beta-01-SNAPSHOT";

    @Test
    public void testCoreVersionIsFilteredFromBuild() {
        assertNotNull(CoreVersion.get());
        assertNotEquals("unknown", CoreVersion.get());
        assertFalse(CoreVersion.get().contains("${project.version}"));
    }

    @Test
    public void testCoreVersionIsExactlyOneFiveOneBetaOneSnapshot() {
        assertEquals(EXPECTED_CORE_VERSION, CoreVersion.get());
    }

    @Test
    public void testMainConfigurationsExposesSameRuntimeVersion() {
        assertEquals(EXPECTED_CORE_VERSION, new MainConfigurations().CORE_VERSION);
        assertEquals(CoreVersion.get(), new MainConfigurations().CORE_VERSION);
    }
}
