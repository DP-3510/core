package io.github.dp3510.core.tools;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class CoreVersionTest {

    @Test
    public void testCoreVersionIsLoadedFromBuildResource() {
        assertNotNull(CoreVersion.get());
        assertNotEquals("unknown", CoreVersion.get());
        assertFalse(CoreVersion.get().contains("${project.version}"));
    }
}
