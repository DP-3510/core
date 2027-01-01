package io.github.dp3510.core.config;

import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static io.github.dp3510.core.config.DotConfTestSpec.SPEC;

// DotConfVariableFileWriterTest — hermetic @TempDir coverage of the
// LxVariableFileWriterInt adapter that binds $ var-set's file-layer
// persistence seam to DotConfWriter: the write lands ONLY in the user
// overlay .conf resolved through the spec's sysprop seams, declared
// secret var keys are refused BEFORE delegating (contract MUST),
// unmanaged and exception keys fail honestly, and the persisted pair
// round-trips through DotConfOverlay.resolveOverlay. No filesystem
// outside @TempDir, no real variables, no display.
class DotConfVariableFileWriterTest {

    @TempDir
    Path tempDir;

    private Path shippedDir;
    private Path overlayDir;

    private void restoreDirs(String priorDir, String priorOverlay) {
        restore(SPEC.configDirProperty(), priorDir);
        restore(SPEC.overlayDirProperty(), priorOverlay);
    }

    private static void restore(String key, String prior) {
        if (prior == null)
            System.clearProperty(key);
        else
            System.setProperty(key, prior);
    }

    // ==================== persist ====================

    @Test
    void setValuePersistsIntoTheOverlayAndResolves() throws IOException {
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        try {
            shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
            overlayDir = Files.createDirectories(tempDir.resolve("overlay"));
            System.setProperty(SPEC.configDirProperty(), shippedDir.toString());
            System.setProperty(SPEC.overlayDirProperty(), overlayDir.toString());

            DotConfVariableFileWriter writer = new DotConfVariableFileWriter(SPEC);

            ProcessingResult<Boolean> result = writer.setValue("UI_LAB_THEME", "dark");

            assertNotNull(result);
            assertTrue(result.getSuccess(), result.getMessage());
            assertEquals(Boolean.TRUE, result.getData());

            Path target = overlayDir.resolve("ui-component-lab.conf");
            assertTrue(Files.isRegularFile(target),
                "the pair must land in the manifest-routed overlay file");
            String content = Files.readString(target, StandardCharsets.UTF_8);
            assertTrue(content.contains("UI_LAB_THEME=\"dark\""), content);
            assertFalse(Files.exists(shippedDir.resolve("ui-component-lab.conf")),
                "the shipped read-only layer is never written");

            // end-to-end: the loader picks the persisted value up
            ProcessingResult<io.github.dp3510.core.interfaces.variables.LxVariablesInt> resolved =
                DotConfOverlay.resolveOverlay(
                    io.github.dp3510.core.tools.VariablesModule.of(new java.util.HashMap<>()),
                    shippedDir, overlayDir, SPEC);
            assertTrue(resolved.getSuccess(), resolved.getMessage());
            assertEquals("dark", resolved.getData().get("UI_LAB_THEME"));
        }
        finally {
            restoreDirs(priorDir, priorOverlay);
        }
    }

    // ==================== refusals ====================

    @Test
    void declaredSecretKeysAreRefusedBeforeDelegating() throws IOException {
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        try {
            shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
            overlayDir = Files.createDirectories(tempDir.resolve("overlay"));
            System.setProperty(SPEC.configDirProperty(), shippedDir.toString());
            System.setProperty(SPEC.overlayDirProperty(), overlayDir.toString());

            DotConfVariableFileWriter writer = new DotConfVariableFileWriter(SPEC);

            // a DECLARED secret var key — refused even though no
            // manifest prefix owns it (the secret guard runs first)
            ProcessingResult<Boolean> result =
                writer.setValue("VAULT_MODULE_SECRET_TOKEN", "s3cr3t");

            assertNotNull(result);
            assertFalse(result.getSuccess(),
                "declared secret var keys must never reach a file");
            assertEquals(Boolean.FALSE, result.getData());
            assertFalse(Files.exists(overlayDir.resolve("ui-component-lab.conf")),
                "a refused write must not create the overlay file");
        }
        finally {
            restoreDirs(priorDir, priorOverlay);
        }
    }

    @Test
    void unmanagedAndExceptionKeysFailHonestly() throws IOException {
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        try {
            shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
            overlayDir = Files.createDirectories(tempDir.resolve("overlay"));
            System.setProperty(SPEC.configDirProperty(), shippedDir.toString());
            System.setProperty(SPEC.overlayDirProperty(), overlayDir.toString());

            DotConfVariableFileWriter writer = new DotConfVariableFileWriter(SPEC);

            // no manifest prefix owns FOREIGN_KEY — honest error,
            // nothing written (DotConfWriter's own validation)
            ProcessingResult<Boolean> unmanaged = writer.setValue("FOREIGN_KEY", "x");
            assertNotNull(unmanaged);
            assertFalse(unmanaged.getSuccess());
            assertEquals(Boolean.FALSE, unmanaged.getData());

            // launcher/path seam — the denylist rejects it
            ProcessingResult<Boolean> exception = writer.setValue("UI_LAB_STORE_DIR", "/tmp/x");
            assertNotNull(exception);
            assertFalse(exception.getSuccess());
            assertEquals(Boolean.FALSE, exception.getData());

            // malformed key grammar — rejected before any file touch
            ProcessingResult<Boolean> malformed = writer.setValue("BAD-KEY", "x");
            assertNotNull(malformed);
            assertFalse(malformed.getSuccess());
            assertEquals(Boolean.FALSE, malformed.getData());

            assertFalse(Files.exists(overlayDir.resolve("ui-component-lab.conf")),
                "refused writes must not create the overlay file");
        }
        finally {
            restoreDirs(priorDir, priorOverlay);
        }
    }

    @Test
    void nullSpecIsRejectedAtConstruction() {
        assertThrows(IllegalArgumentException.class,
            () -> new DotConfVariableFileWriter(null));
    }
}
