package io.github.dp3510.core.config;

import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static io.github.dp3510.core.config.DotConfTestSpec.SPEC;

// DotConfWriterTest — hermetic @TempDir coverage of the S4
// runtime config WRITE path (PLAN §S4 + the two-layer contract):
// writes land ONLY in the user overlay dir (the shipped dir is
// never touched), the target file is resolved through the loader's
// own prefix manifest, exception keys and unmanaged keys are
// rejected, an existing malformed overlay is refused BEFORE any
// write, an existing KEY= line is replaced in place (comments and
// every other line preserved — never an in-file duplicate), the
// written line round-trips through DotConfParser/DotConfOverlay,
// and the overlay dir/file auto-create. No filesystem outside
// @TempDir, no real variables, no display.
class DotConfWriterTest {

    @TempDir
    Path tempDir;

    private Path shippedDir;
    private Path overlayDir;

    private void dirs() throws IOException {
        shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
        overlayDir = Files.createDirectories(tempDir.resolve("overlay"));
    }

    private void writeConf(Path dir, String name, String content) throws IOException {
        Path file = dir.resolve(name);
        if (file.getParent() != null)
            Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static LxVariablesInt emptyBase() {
        return VariablesModule.of(new HashMap<>());
    }

    private ProcessingResult<LxVariablesInt> resolve() {
        return DotConfOverlay.resolveOverlay(emptyBase(), shippedDir, overlayDir, SPEC);
    }

    // ==================== write + auto-create ====================

    @Test
    void setValueCreatesTheOverlayFileAndResolves() throws IOException {
        dirs();

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC);

        assertNotNull(result);
        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(overlayDir.resolve("ui-component-lab.conf"), result.getData());

        String content = Files.readString(result.getData(), StandardCharsets.UTF_8);
        assertTrue(content.contains("UI_LAB_THEME=\"dark\""), content);

        // end-to-end: the loader picks the written value up
        ProcessingResult<LxVariablesInt> resolved = resolve();
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("dark", resolved.getData().get("UI_LAB_THEME"));
    }

    @Test
    void setValueCreatesMissingOverlayDir() throws IOException {
        shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
        overlayDir = tempDir.resolve("deep").resolve("overlay"); // does not exist

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "UI_LAB_GPU_TEST", "true", shippedDir, overlayDir, SPEC);

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(Files.isRegularFile(result.getData()));
        assertEquals("true", resolve().getData().get("UI_LAB_GPU_TEST"));
    }

    @Test
    void prefixManifestRoutesEachKeyToItsOwnFile() throws IOException {
        dirs();

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "paper", shippedDir, overlayDir, SPEC).getSuccess());
        assertTrue(DotConfWriter.setValue(
            "UI_SDK_THEME", "graphite", shippedDir, overlayDir, SPEC).getSuccess());
        assertTrue(DotConfWriter.setValue(
            "GPU_SDK_BACKEND", "vulkan", shippedDir, overlayDir, SPEC).getSuccess());

        assertTrue(Files.isRegularFile(overlayDir.resolve("ui-component-lab.conf")));
        assertTrue(Files.isRegularFile(overlayDir.resolve("ui-sdk.conf")));
        assertTrue(Files.isRegularFile(overlayDir.resolve("gpu-sdk.conf")));

        ProcessingResult<LxVariablesInt> resolved = resolve();
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("paper", resolved.getData().get("UI_LAB_THEME"));
        assertEquals("graphite", resolved.getData().get("UI_SDK_THEME"));
        assertEquals("vulkan", resolved.getData().get("GPU_SDK_BACKEND"));
    }

    @Test
    void multiPrefixFileRoutesEveryClaimedFamilyToIt() throws IOException {
        dirs();

        // one layer, several env-var families: core.conf claims both
        // FILE_LOGGING_ and TERMINAL_ — keys of EITHER family must
        // land in the SAME overlay file
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core.conf", Set.of("FILE_LOGGING_", "TERMINAL_"));
        manifest.put("ui-sdk.conf", Set.of("UI_SDK_"));

        DotConfSpec multiSpec = new DotConfSpec(
            "multi-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        assertTrue(DotConfWriter.setValue(
            "FILE_LOGGING_ENABLED", "true",
            shippedDir, overlayDir, multiSpec).getSuccess());
        assertTrue(DotConfWriter.setValue(
            "TERMINAL_HISTORY_MAX_SIZE", "50",
            shippedDir, overlayDir, multiSpec).getSuccess());
        assertTrue(DotConfWriter.setValue(
            "UI_SDK_THEME", "graphite",
            shippedDir, overlayDir, multiSpec).getSuccess());

        Path coreOverlay = overlayDir.resolve("core.conf");
        assertTrue(Files.isRegularFile(coreOverlay));
        String coreContent = Files.readString(coreOverlay, StandardCharsets.UTF_8);
        assertTrue(coreContent.contains("FILE_LOGGING_ENABLED=\"true\""), coreContent);
        assertTrue(coreContent.contains("TERMINAL_HISTORY_MAX_SIZE=\"50\""), coreContent);
        assertTrue(Files.isRegularFile(overlayDir.resolve("ui-sdk.conf")));

        // and the loader reads both families back through the same spec
        ProcessingResult<LxVariablesInt> resolved =
            DotConfOverlay.resolveOverlay(emptyBase(), shippedDir, overlayDir, multiSpec);
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("true", resolved.getData().get("FILE_LOGGING_ENABLED"));
        assertEquals("50", resolved.getData().get("TERMINAL_HISTORY_MAX_SIZE"));
        assertEquals("graphite", resolved.getData().get("UI_SDK_THEME"));
    }

    // ==================== nested manifest paths ====================
    // configs/<layer-dir>/<module>.conf: a nested manifest key routes
    // the write into the SAME subpath under the overlay dir — the
    // parent dir is created on demand and the atomic temp file lives
    // in that subdir.

    @Test
    void nestedManifestPathCreatesTheOverlaySubdir() throws IOException {
        dirs();

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core/file-logging.conf", Set.of("FILE_LOGGING_"));
        manifest.put("core/network.conf", Set.of("NETWORK_MODULE_"));
        manifest.put("ui-sdk.conf", Set.of("UI_SDK_"));

        DotConfSpec nestedSpec = new DotConfSpec(
            "nested-writer-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "FILE_LOGGING_ENABLED", "true",
            shippedDir, overlayDir, nestedSpec);

        assertNotNull(result);
        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(overlayDir.resolve("core/file-logging.conf"),
            result.getData());

        String content = Files.readString(result.getData(), StandardCharsets.UTF_8);
        assertTrue(content.contains("FILE_LOGGING_ENABLED=\"true\""), content);

        // a second module file gets its OWN subdir path
        assertTrue(DotConfWriter.setValue(
            "NETWORK_MODULE_SSL_ENABLED", "false",
            shippedDir, overlayDir, nestedSpec).getSuccess());
        assertTrue(Files.isRegularFile(
            overlayDir.resolve("core/network.conf")));

        // end-to-end: the loader picks both nested writes up
        ProcessingResult<LxVariablesInt> resolved =
            DotConfOverlay.resolveOverlay(emptyBase(), shippedDir, overlayDir, nestedSpec);
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("true", resolved.getData().get("FILE_LOGGING_ENABLED"));
        assertEquals("false", resolved.getData().get("NETWORK_MODULE_SSL_ENABLED"));
    }

    @Test
    void nestedExistingKeyIsReplacedInPlace() throws IOException {
        dirs();

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core/file-logging.conf", Set.of("FILE_LOGGING_"));

        DotConfSpec nestedSpec = new DotConfSpec(
            "nested-replace-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        writeConf(overlayDir, "core/file-logging.conf",
            "# hand edit\nFILE_LOGGING_ENABLED=\"false\"\n");

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "FILE_LOGGING_ENABLED", "true",
            shippedDir, overlayDir, nestedSpec);

        assertTrue(result.getSuccess(), result.getMessage());
        String content = Files.readString(result.getData(), StandardCharsets.UTF_8);
        assertTrue(content.contains("# hand edit"), content);
        assertTrue(content.contains("FILE_LOGGING_ENABLED=\"true\""), content);
        assertEquals(1, content.lines()
            .filter(l -> l.startsWith("FILE_LOGGING_ENABLED=")).count(),
            "the nested replace must never create an in-file duplicate");
    }

    // ==================== replace-in-place / no duplicates =========

    @Test
    void existingKeyLineIsReplacedInPlacePreservingComments() throws IOException {
        dirs();
        writeConf(overlayDir, "ui-component-lab.conf",
            "# hand-written overlay\n"
                + "UI_LAB_THEME=paper # keep me\n"
                + "\n"
                + "UI_LAB_GPU_TEST=true\n");

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC);

        assertTrue(result.getSuccess(), result.getMessage());

        String content = Files.readString(result.getData(), StandardCharsets.UTF_8);
        // exactly ONE declaration of the key — never an in-file dup
        assertEquals(1, content.lines()
            .filter(l -> l.trim().startsWith("UI_LAB_THEME=")
                || l.trim().startsWith("export UI_LAB_THEME="))
            .count(), content);
        // comments, blank lines and sibling keys survive VERBATIM —
        // untouched lines keep their original (unquoted) form
        assertTrue(content.contains("# hand-written overlay"), content);
        assertTrue(content.contains("UI_LAB_GPU_TEST=true"), content);
        assertTrue(content.contains("UI_LAB_THEME=\"dark\""), content);
        // the old inline comment on the replaced line is gone with it
        assertFalse(content.contains("keep me"), content);

        assertEquals("dark", resolve().getData().get("UI_LAB_THEME"));
        assertEquals("true", resolve().getData().get("UI_LAB_GPU_TEST"));
    }

    @Test
    void settingTheSameKeyTwiceNeverDuplicates() throws IOException {
        dirs();

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "paper", shippedDir, overlayDir, SPEC).getSuccess());
        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        String content = Files.readString(
            overlayDir.resolve("ui-component-lab.conf"), StandardCharsets.UTF_8);
        assertEquals(1, content.lines()
            .filter(l -> l.contains("UI_LAB_THEME="))
            .count(), content);
        assertEquals("dark", resolve().getData().get("UI_LAB_THEME"));
    }

    @Test
    void exportPrefixedLineIsAlsoReplaced() throws IOException {
        dirs();
        writeConf(overlayDir, "ui-component-lab.conf",
            "export UI_LAB_THEME=paper\n");

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        String content = Files.readString(
            overlayDir.resolve("ui-component-lab.conf"), StandardCharsets.UTF_8);
        assertEquals(1, content.lines()
            .filter(l -> l.contains("UI_LAB_THEME="))
            .count(), content);
        assertEquals("dark", resolve().getData().get("UI_LAB_THEME"));
    }

    @Test
    void newKeyAppendsToAnExistingFile() throws IOException {
        dirs();
        writeConf(overlayDir, "ui-component-lab.conf",
            "# existing overlay, no trailing newline");

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        String content = Files.readString(
            overlayDir.resolve("ui-component-lab.conf"), StandardCharsets.UTF_8);
        assertTrue(content.startsWith("# existing overlay, no trailing newline\n"), content);
        assertTrue(content.endsWith("UI_LAB_THEME=\"dark\"\n"), content);
        assertTrue(resolve().getSuccess());
    }

    // ==================== shipped layer is sacred ================

    @Test
    void shippedDirIsNeverWritten() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_GPU_TEST=false\n");
        byte[] before = Files.readAllBytes(shippedDir.resolve("ui-component-lab.conf"));

        // the sanctioned override channel: a shipped key written to
        // the overlay of the SAME filename — overlay wins, shipped
        // siblings survive
        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        assertArrayEquals(before,
            Files.readAllBytes(shippedDir.resolve("ui-component-lab.conf")),
            "the shipped configs/ file must stay byte-identical");

        ProcessingResult<LxVariablesInt> resolved = resolve();
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("dark", resolved.getData().get("UI_LAB_THEME"));
        assertEquals("false", resolved.getData().get("UI_LAB_GPU_TEST"),
            "the untouched shipped sibling must survive the override");
    }

    // ==================== validation / honest errors =============

    @Test
    void exceptionKeysAreRejected() throws IOException {
        dirs();

        for (String key : new String[] {
            "UI_LAB_STORE_DIR",
            "UI_LAB_LOG_KEEP_RUNS",
            "UI_LAB_LOG_SWEEP_DRY_RUN",
            "UI_LAB_LOG_SWEEP_SELFTEST" }) {
            ProcessingResult<Path> result = DotConfWriter.setValue(
                key, "x", shippedDir, overlayDir, SPEC);
            assertNotNull(result);
            assertFalse(result.getSuccess(), key + " must be rejected");
        }

        assertFalse(Files.exists(overlayDir.resolve("ui-component-lab.conf")),
            "a rejected write must not create the overlay file");
    }

    @Test
    void unmanagedKeysAreRejected() throws IOException {
        dirs();

        for (String key : new String[] { "FOO", "PATH", "HOME", "UI_LAB" }) {
            // "UI_LAB" has no trailing underscore-prefix match boundary
            // issue: it does NOT start with "UI_LAB_" so it is unmanaged
            ProcessingResult<Path> result = DotConfWriter.setValue(
                key, "x", shippedDir, overlayDir, SPEC);
            assertNotNull(result);
            assertFalse(result.getSuccess(), key + " must be rejected");
        }
    }

    @Test
    void malformedKeysAndValuesAreRejected() throws IOException {
        dirs();

        assertFalse(DotConfWriter.setValue(
            "1BAD", "x", shippedDir, overlayDir, SPEC).getSuccess());
        assertFalse(DotConfWriter.setValue(
            "UI L AB", "x", shippedDir, overlayDir, SPEC).getSuccess());
        assertFalse(DotConfWriter.setValue(
            null, "x", shippedDir, overlayDir, SPEC).getSuccess());
        assertFalse(DotConfWriter.setValue(
            "UI_LAB_THEME", null, shippedDir, overlayDir, SPEC).getSuccess());
        assertFalse(DotConfWriter.setValue(
            "UI_LAB_THEME", "a\nb", shippedDir, overlayDir, SPEC).getSuccess());
        assertFalse(DotConfWriter.setValue(
            "UI_LAB_THEME", "a\rb", shippedDir, overlayDir, SPEC).getSuccess());
    }

    @Test
    void malformedExistingOverlayIsRefusedUnchanged() throws IOException {
        dirs();
        Path target = overlayDir.resolve("ui-component-lab.conf");
        writeConf(overlayDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nNOT_A_VALID_LINE\n");
        byte[] before = Files.readAllBytes(target);

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "UI_LAB_GPU_TEST", "true", shippedDir, overlayDir, SPEC);

        assertNotNull(result);
        assertFalse(result.getSuccess(),
            "a torn/malformed overlay must be an honest error");
        assertArrayEquals(before, Files.readAllBytes(target),
            "the malformed file must be left byte-identical");
    }

    @Test
    void inFileDuplicateInExistingOverlayIsRefused() throws IOException {
        dirs();
        Path target = overlayDir.resolve("ui-component-lab.conf");
        writeConf(overlayDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_THEME=dark\n");
        byte[] before = Files.readAllBytes(target);

        ProcessingResult<Path> result = DotConfWriter.setValue(
            "UI_LAB_GPU_TEST", "true", shippedDir, overlayDir, SPEC);

        assertFalse(result.getSuccess());
        assertArrayEquals(before, Files.readAllBytes(target));
    }

    // ==================== value round-tripping ====================

    @Test
    void valuesWithSpacesHashesAndQuotesRoundTrip() throws IOException {
        dirs();

        String tricky = "a value #with hash \"quotes\" and \\backslash";
        assertTrue(DotConfWriter.setValue(
            "UI_LAB_CLIPBOARD", tricky, shippedDir, overlayDir, SPEC).getSuccess());

        ProcessingResult<LxVariablesInt> resolved = resolve();
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals(tricky, resolved.getData().get("UI_LAB_CLIPBOARD"));
    }

    @Test
    void emptyValueWritesEmptyString() throws IOException {
        dirs();

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_CLIPBOARD", "", shippedDir, overlayDir, SPEC).getSuccess());

        String content = Files.readString(
            overlayDir.resolve("ui-component-lab.conf"), StandardCharsets.UTF_8);
        assertTrue(content.contains("UI_LAB_CLIPBOARD=\"\""), content);

        ProcessingResult<LxVariablesInt> resolved = resolve();
        assertTrue(resolved.getSuccess());
        assertEquals("", resolved.getData().get("UI_LAB_CLIPBOARD"));
    }

    @Test
    void crlfFileKeepsItsLineEndings() throws IOException {
        dirs();
        writeConf(overlayDir, "ui-component-lab.conf",
            "# crlf overlay\r\nUI_LAB_THEME=paper\r\nUI_LAB_GPU_TEST=false\r\n");

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        byte[] bytes = Files.readAllBytes(
            overlayDir.resolve("ui-component-lab.conf"));
        String content = new String(bytes, StandardCharsets.UTF_8);
        // the replaced line keeps CRLF; the untouched sibling keeps
        // its original bytes AND its CRLF terminator
        assertTrue(content.contains("UI_LAB_THEME=\"dark\"\r\n"), content);
        assertTrue(content.contains("UI_LAB_GPU_TEST=false\r\n"), content);
        assertEquals("dark", resolve().getData().get("UI_LAB_THEME"));
    }

    @Test
    void writtenOverlayBeatsTheEnvVar() throws IOException {
        dirs();
        // an env entry for the same key — env is the FALLBACK
        // source, so the written overlay value wins
        Map<String, String> env = new HashMap<>();
        env.put("UI_LAB_THEME", "cinematic");

        assertTrue(DotConfWriter.setValue(
            "UI_LAB_THEME", "dark", shippedDir, overlayDir, SPEC).getSuccess());

        ProcessingResult<LxVariablesInt> resolved =
            DotConfOverlay.resolveOverlay(VariablesModule.of(env), shippedDir, overlayDir, SPEC);
        assertTrue(resolved.getSuccess(), resolved.getMessage());
        assertEquals("dark", resolved.getData().get("UI_LAB_THEME"),
            "the env-fallback contract: overlay > env; args stay on top");
    }
}
