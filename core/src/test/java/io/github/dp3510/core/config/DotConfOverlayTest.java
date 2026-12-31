package io.github.dp3510.core.config;

import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import org.junit.jupiter.api.AfterEach;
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

// DotConfOverlayTest — hermetic @TempDir coverage of the UNIVERSAL
// two-layer loader (build-architecture-standard S2, PLAN
// §2.2/§2.4/§2.5): shipped + user-overlay resolution through an
// injected DotConfSpec, the uniqueness mandate (cross-file duplicate
// = whole-build ERROR; same-filename shipped+overlay = sanctioned
// override; in-file duplicate = file rejected), the base-var
// arg-layer filter (args win — env is the fallback source and loses
// to .conf values), the
// exception-key denylist, unknown filenames, missing dirs, the
// IN-TREE-ONLY dir-resolution contract (explicit overlay sysprop ->
// <parent of config dir>/config-overlay -> null, NEVER a home/XDG
// fallback), and the S4 overridden-base semantics (resubmittable +
// stale-override pruning). No filesystem outside @TempDir, no real
// variables, no display.
class DotConfOverlayTest {

    @TempDir
    Path tempDir;

    private Path shippedDir;
    private Path overlayDir;

    private void dirs() throws IOException {
        RuntimeConfFile.reset();
        shippedDir = Files.createDirectories(tempDir.resolve("shipped"));
        overlayDir = Files.createDirectories(tempDir.resolve("overlay"));
    }

    @AfterEach
    void resetRuntimeConfLatch() {
        RuntimeConfFile.reset();
    }

    private void writeConf(Path dir, String name, String content) throws IOException {
        Path file = dir.resolve(name);
        if (file.getParent() != null)
            Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static LxVariablesInt base(Map<String, String> env) {
        return VariablesModule.of(env);
    }

    private static Map<String, String> emptyEnv() {
        return new HashMap<>();
    }

    private static ProcessingResult<LxVariablesInt> resolve(
        LxVariablesInt base,
        Path shipped,
        Path overlay
    ) {
        return DotConfOverlay.resolveOverlay(base, shipped, overlay, SPEC);
    }

    // ==================== missing dirs = empty, no error =========

    @Test
    void missingDirsYieldAnEmptyOverlay() {
        LxVariablesInt env = base(Map.of("UI_LAB_THEME", "cinematic"));

        ProcessingResult<LxVariablesInt> result = resolve(
            env,
            tempDir.resolve("no-such-shipped"),
            tempDir.resolve("no-such-overlay"));

        assertNotNull(result);
        assertTrue(result.getSuccess(), result.getMessage());
        // nothing to add -> the base instance is returned honestly
        assertSame(env, result.getData());
    }

    @Test
    void missingDirsReturnTheBaseUnchanged() {
        LxVariablesInt env = base(Map.of("UI_LAB_THEME", "cinematic"));

        ProcessingResult<LxVariablesInt> result = resolve(env, null, null);

        assertTrue(result.getSuccess(), result.getMessage());
        assertSame(env, result.getData());
    }

    // ==================== basic application ====================

    @Test
    void shippedValuesApplyWhenEnvIsAbsent() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_GPU_TEST=true\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertEquals("true", result.getData().get("UI_LAB_GPU_TEST"));
        // overlaid keys are tracked as runtime overrides
        assertTrue(result.getData().isOverridden("UI_LAB_THEME"));
    }

    @Test
    void foreignPrefixKeysAreIgnored() throws IOException {
        dirs();
        // a UI_SDK_ key inside the lab file is ignored — the prefix
        // filter is the uniqueness partition
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_SDK_THEME=cinematic\nGPU_SDK_BACKEND=vulkan\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertNull(result.getData().get("UI_SDK_THEME"));
        assertNull(result.getData().get("GPU_SDK_BACKEND"));
    }

    // ==================== precedence + uniqueness ===============

    @Test
    void fileWinsOverEnv() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf", "UI_LAB_THEME=paper\n");

        Map<String, String> env = new HashMap<>();
        env.put("UI_LAB_THEME", "cinematic");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(env), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        // env is the FALLBACK source — the .conf value overrides the
        // env-sourced key and takes the "file" origin
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertTrue(result.getData().isOverridden("UI_LAB_THEME"));
        assertTrue(result.getData().fetchFileLayerKeys().contains("UI_LAB_THEME"));
    }

    @Test
    void fileWinsOverExplicitlyEmptyEnvVar() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf", "UI_LAB_CLIPBOARD=off\n");

        // FOO= exported empty still counts as SET — but env loses to
        // the file layer like any other env entry
        Map<String, String> env = new HashMap<>();
        env.put("UI_LAB_CLIPBOARD", "");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(env), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("off", result.getData().get("UI_LAB_CLIPBOARD"));
        assertTrue(result.getData().isOverridden("UI_LAB_CLIPBOARD"));
    }

    @Test
    void overlayWinsPerKeyForTheSameFilename() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_GPU_TEST=false\n");
        writeConf(overlayDir, "ui-component-lab.conf",
            "UI_LAB_THEME=cinematic\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        // overlay wins the contested key; the shipped sibling survives
        assertEquals("cinematic", result.getData().get("UI_LAB_THEME"));
        assertEquals("false", result.getData().get("UI_LAB_GPU_TEST"));
    }

    @Test
    void overlayFileWithoutShippedCounterpartLoads() throws IOException {
        dirs();
        writeConf(overlayDir, "ui-sdk.conf", "UI_SDK_THEME=paper\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_SDK_THEME"));
    }

    @Test
    void crossFileDuplicateIsAnHonestError() throws IOException {
        dirs();
        // a disjoint-prefix manifest makes a cross-file duplicate
        // structurally unreachable — the uniqueness check is still
        // load-bearing (future manifests, prefix overlap), so
        // exercise it through the injectable-manifest seam: two
        // filenames sharing the K_ prefix, same key in both.
        writeConf(shippedDir, "a.conf", "K_ONE=from-a\nK_SHARED=shared\n");
        writeConf(overlayDir, "b.conf", "K_TWO=from-b\nK_SHARED=other\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("a.conf", Set.of("K_"));
        manifest.put("b.conf", Set.of("K_"));

        ProcessingResult<Map<String, String>> result =
            DotConfOverlay.loadValues(shippedDir, overlayDir, manifest, Set.of());

        assertNotNull(result);
        assertFalse(result.getSuccess(),
            "the same key contributed by two DIFFERENT .conf files is a "
                + "config error — the whole overlay build fails, never "
                + "a silent winner");
    }

    @Test
    void crossFileUniquenessPassesWhenKeysDiffer() throws IOException {
        dirs();
        writeConf(shippedDir, "a.conf", "K_ONE=from-a\n");
        writeConf(overlayDir, "b.conf", "K_TWO=from-b\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("a.conf", Set.of("K_"));
        manifest.put("b.conf", Set.of("K_"));

        ProcessingResult<Map<String, String>> result =
            DotConfOverlay.loadValues(shippedDir, overlayDir, manifest, Set.of());

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-a", result.getData().get("K_ONE"));
        assertEquals("from-b", result.getData().get("K_TWO"));
    }

    // ==================== multi-prefix files ====================
    // one config LAYER may own several env-var families — the
    // manifest maps a file to a SET of prefixes (core.conf carries
    // FILE_LOGGING_*, TERMINAL_*, SECURITY_*, ...). A key is admitted
    // when it starts with ANY of the file's prefixes; foreign keys
    // stay ignored.

    @Test
    void multiPrefixFileAdmitsEveryClaimedFamily() throws IOException {
        dirs();
        writeConf(shippedDir, "core.conf",
            "FILE_LOGGING_ENABLED=true\n"
                + "TERMINAL_HISTORY_MAX_SIZE=50\n"
                + "SECURITY_TOKEN_SECRET_LENGTH_CHARS=48\n"
                + "UNRELATED_KEY=ignored\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core.conf", Set.of(
            "FILE_LOGGING_", "TERMINAL_", "SECURITY_"));

        ProcessingResult<Map<String, String>> result =
            DotConfOverlay.loadValues(shippedDir, overlayDir, manifest, Set.of());

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("true", result.getData().get("FILE_LOGGING_ENABLED"));
        assertEquals("50", result.getData().get("TERMINAL_HISTORY_MAX_SIZE"));
        assertEquals("48", result.getData().get("SECURITY_TOKEN_SECRET_LENGTH_CHARS"));
        assertFalse(result.getData().containsKey("UNRELATED_KEY"),
            "a key outside EVERY claimed prefix stays ignored");
    }

    @Test
    void multiPrefixFileStillHonorsUniquenessAcrossFiles() throws IOException {
        dirs();
        // core.conf claims FILE_LOGGING_ + TERMINAL_; other.conf claims
        // TERMINAL_ too — the SAME TERMINAL_ key contributed by two
        // different files is the cross-file duplicate the uniqueness
        // mandate rejects (core.conf's own shipped+overlay pair is the
        // sanctioned same-filename override and does not count)
        writeConf(shippedDir, "core.conf", "FILE_LOGGING_ENABLED=true\n");
        writeConf(overlayDir, "core.conf", "TERMINAL_HISTORY_MAX_SIZE=50\n");
        writeConf(shippedDir, "other.conf", "TERMINAL_HISTORY_MAX_SIZE=70\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core.conf", Set.of("FILE_LOGGING_", "TERMINAL_"));
        manifest.put("other.conf", Set.of("TERMINAL_"));

        ProcessingResult<Map<String, String>> result =
            DotConfOverlay.loadValues(shippedDir, overlayDir, manifest, Set.of());

        assertFalse(result.getSuccess(),
            "a key admitted by two different files' prefix sets is a "
                + "cross-file duplicate — the whole build fails");
    }

    @Test
    void specRejectsEmptyAndBlankPrefixes() {
        Map<String, Set<String>> emptySet = new LinkedHashMap<>();
        emptySet.put("core.conf", Set.of());
        assertThrows(IllegalArgumentException.class,
            () -> new DotConfSpec("t", "a.b", "a.c", "d", emptySet,
                Set.of(), "$ e", "$ r"));

        Map<String, Set<String>> blankPrefix = new LinkedHashMap<>();
        blankPrefix.put("core.conf", Set.of("  "));
        assertThrows(IllegalArgumentException.class,
            () -> new DotConfSpec("t", "a.b", "a.c", "d", blankPrefix,
                Set.of(), "$ e", "$ r"));
    }

    @Test
    void specAcceptsFlatAndNestedManifestPaths() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("ui-sdk.conf", Set.of("UI_SDK_"));
        manifest.put("core/file-logging.conf", Set.of("FILE_LOGGING_"));
        manifest.put("core/network.conf", Set.of("NETWORK_MODULE_"));

        DotConfSpec spec = new DotConfSpec(
            "t", "a.b", "a.c", "d", manifest, Set.of(), "$ e", "$ r");

        assertEquals(Set.of("FILE_LOGGING_"),
            spec.filePrefixes().get("core/file-logging.conf"));
    }

    @Test
    void specRejectsIllegalManifestPaths() {
        String[] illegal = {
            "/abs/core.conf", "core/../escape.conf", "core//double.conf",
            "core/./dot.conf", "core\\win.conf", "notaconf.txt",
            "core/", "", "a/b/c/d/e.conf.ok"
        };

        for (String path : illegal) {
            Map<String, Set<String>> manifest = new LinkedHashMap<>();
            manifest.put(path, Set.of("K_"));
            assertThrows(IllegalArgumentException.class,
                () -> new DotConfSpec("t", "a.b", "a.c", "d", manifest,
                    Set.of(), "$ e", "$ r"),
                "manifest path [" + path + "] must be rejected");
        }
    }

    // ==================== exception denylist ====================

    @Test
    void exceptionKeysAreWarnedAndDropped() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\n"
                + "UI_LAB_STORE_DIR=/tmp/evil\n"
                + "UI_LAB_LOG_KEEP_RUNS=3\n"
                + "UI_LAB_LOG_SWEEP_DRY_RUN=1\n"
                + "UI_LAB_LOG_SWEEP_SELFTEST=/tmp/evil\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertNull(result.getData().get("UI_LAB_STORE_DIR"),
            "the launcher-owned store-dir seam must never come from .conf");
        assertNull(result.getData().get("UI_LAB_LOG_KEEP_RUNS"));
        assertNull(result.getData().get("UI_LAB_LOG_SWEEP_DRY_RUN"));
        assertNull(result.getData().get("UI_LAB_LOG_SWEEP_SELFTEST"),
            "the launcher-owned self-test seam must never come from .conf");
    }

    // ==================== unknown filename ====================

    @Test
    void unknownEnvFilenameIsSkippedNotFatal() throws IOException {
        dirs();
        writeConf(shippedDir, "random.conf", "UI_LAB_THEME=paper\n");
        writeConf(shippedDir, "ui-component-lab.conf", "UI_LAB_GPU_TEST=true\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData().get("UI_LAB_THEME"),
            "an unknown *.conf file contributes nothing");
        assertEquals("true", result.getData().get("UI_LAB_GPU_TEST"));
    }

    // ==================== torn/malformed = honest error =========

    @Test
    void malformedFileFailsTheWholeOverlay() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf", "UI_LAB_THEME=paper\n");
        // torn mid-edit gpu-sdk.conf — half a line, no '='
        writeConf(shippedDir, "gpu-sdk.conf", "GPU_SDK_BACKEND\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertNotNull(result);
        assertFalse(result.getSuccess(),
            "a torn .conf file must fail the overlay build honestly");
    }

    @Test
    void nonUtf8FileFailsTheWholeOverlay() throws IOException {
        dirs();
        Files.write(shippedDir.resolve("ui-sdk.conf"),
            new byte[] { 'U', 'I', '_', 'S', 'D', 'K', '_', 'T', '=', (byte) 0xFF, '\n' });
        writeConf(shippedDir, "ui-component-lab.conf", "UI_LAB_THEME=paper\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    // ==================== empty-value semantics =================

    @Test
    void emptyDotConfValueReachesConsumersAsUnset() throws IOException {
        dirs();
        // KEY= is present-with-"" in the file map; downstream parse
        // helpers treat "" exactly like absent — pin both halves
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_AUTOSAVE_INTERVAL_SECONDS=\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        // present in the snapshot as "" — distinct from absent (null)
        assertEquals("", result.getData().get("UI_LAB_AUTOSAVE_INTERVAL_SECONDS"));
        assertFalse(result.getData().isSet("UI_LAB_AUTOSAVE_INTERVAL_SECONDS"),
            "isSet(\"\") is false — the empty value reads as unset");
    }

    // ==================== end-to-end precedence =================

    @Test
    void endToEndPrecedenceChainFileOverEnvOverShippedSiblingOverDefault() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_GPU_TEST=false\nUI_LAB_AUTOSAVE=ON_BLUR\n");
        writeConf(overlayDir, "ui-component-lab.conf",
            "UI_LAB_THEME=cinematic\n");

        // env carries ONLY the autosave knob — it LOSES to the
        // shipped file value (env is the fallback source); theme
        // comes from the user overlay; gpu-test from shipped;
        // clipboard is unset everywhere -> absent
        Map<String, String> env = new HashMap<>();
        env.put("UI_LAB_AUTOSAVE", "INTERVAL");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(env), shippedDir, overlayDir);
        assertTrue(result.getSuccess(), result.getMessage());

        assertEquals("ON_BLUR", result.getData().get("UI_LAB_AUTOSAVE"),
            "the shipped .conf value beats the env var — env is fallback");
        assertEquals("cinematic", result.getData().get("UI_LAB_THEME"),
            "user overlay beats the shipped file per-key");
        assertEquals("false", result.getData().get("UI_LAB_GPU_TEST"),
            "shipped file value applies when the overlay does not set it");
        assertFalse(result.getData().isSet("UI_LAB_CLIPBOARD"),
            "unset everywhere -> absent from the snapshot");
    }

    @Test
    void fixtureMergedValuesReachEveryLayerFile() throws IOException {
        dirs();
        // every manifest layer file contributes to the ONE effective
        // env snapshot (it feeds every layer's builders, not just
        // one app's)
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\nUI_LAB_AUTOSAVE=ON_EXIT\n");
        writeConf(shippedDir, "ui-sdk.conf", "UI_SDK_THEME=graphite\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);
        assertTrue(result.getSuccess(), result.getMessage());

        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertEquals("ON_EXIT", result.getData().get("UI_LAB_AUTOSAVE"));
        assertEquals("graphite", result.getData().get("UI_SDK_THEME"));
    }

    // ==================== secret path preserved =================

    @Test
    void withFileLayerPreservesSecretCharArrayReads() {
        // the overlay applies values through LxVariablesInt.withFileLayer
        // — overridden keys resolve through getSecretCharArray, the
        // documented String-typed residual; non-overridden keys keep
        // the normal snapshot read. Pin both halves.
        LxVariablesInt overlaid = VariablesModule.of(Map.of())
            .withAll(Map.of("UI_LAB_THEME", "s3cr3t-value"));

        ProcessingResult<char[]> secret = overlaid.readSecretCharArray("UI_LAB_THEME");
        assertTrue(secret.getSuccess(), secret.getMessage());
        char[] value = secret.getData();
        assertArrayEquals("s3cr3t-value".toCharArray(), value);
        java.util.Arrays.fill(value, '\0'); // caller-owned — wipe per contract
    }

    // ==================== S4: overridden-base semantics =============
    // The boot layer registers the BOOT-OVERLAID variables, so on
    // reload the base already carries previous .conf values marked
    // isOverridden. Those must NOT block resubmission (else a reload
    // could never change an applied value) and stale ones must be
    // pruned (else a deleted key lingers forever). Arg-layer keys
    // still win; env-sourced keys lose to the file layer.

    @Test
    void overriddenBaseKeysStayResubmittable() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\n");

        // simulate the registered boot-overlaid env: the previous
        // .conf value "dark" sits in the base as an OVERRIDE
        LxVariablesInt base = VariablesModule.of(new HashMap<>())
            .withAll(Map.of("UI_LAB_THEME", "dark"));
        assertTrue(base.isOverridden("UI_LAB_THEME"));

        ProcessingResult<LxVariablesInt> result =
            resolve(base, shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        // the fresh .conf value wins over the stale override — the
        // whole point of the runtime edit path
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertTrue(result.getData().isOverridden("UI_LAB_THEME"));
    }

    @Test
    void envSourcedKeysLoseToDotConf() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\n");

        // a genuinely env-sourced value (not an override) loses to
        // the file layer — env is the fallback source
        LxVariablesInt base = VariablesModule.of(
            Map.of("UI_LAB_THEME", "cinematic"));
        assertFalse(base.isOverridden("UI_LAB_THEME"));

        ProcessingResult<LxVariablesInt> result =
            resolve(base, shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"));
        assertTrue(result.getData().isOverridden("UI_LAB_THEME"));
        assertTrue(result.getData().fetchFileLayerKeys().contains("UI_LAB_THEME"));
    }

    @Test
    void staleManifestOverrideIsPrunedButForeignOverridesSurvive() throws IOException {
        dirs();
        // no .conf files at all — every manifest-prefixed override in
        // the base is stale; the foreign-prefix one is not ours
        LxVariablesInt base = VariablesModule.of(new HashMap<>())
            .withAll(Map.of(
                "UI_LAB_CLIPBOARD", "xsel",
                "SOME_FOREIGN_FLAG", "keep-me"));

        ProcessingResult<LxVariablesInt> result =
            resolve(base, shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData().get("UI_LAB_CLIPBOARD"),
            "a .conf key deleted from every file must not linger");
        assertEquals("keep-me", result.getData().get("SOME_FOREIGN_FLAG"),
            "overridden keys outside the manifest prefixes belong to"
                + " other producers and must never be pruned");
    }

    @Test
    void editedOverlayValueReplacesThePreviousOverride() throws IOException {
        dirs();
        // the full S4 loop at the env layer: boot overlay applied
        // "dark", the user then edits the overlay file to "paper"
        writeConf(overlayDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\n");

        LxVariablesInt bootEnv = VariablesModule.of(new HashMap<>())
            .withAll(Map.of("UI_LAB_THEME", "dark"));

        ProcessingResult<LxVariablesInt> result =
            resolve(bootEnv, shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"),
            "the edited overlay value must replace the previous"
                + " override — runtime edits take effect");
    }

    // ==================== nested layer layout ====================
    // configs/<layer-dir>/<module>.conf (user mandate): manifest
    // keys are '/'-separated paths relative to the layer root; the
    // scan recurses subdirs up to MAX_SCAN_DEPTH; the overlay dir
    // mirrors the shipped subpath — same-RELATIVE-PATH pairing is
    // the sanctioned override channel. Flat filenames keep working.

    private static DotConfSpec nestedSpec() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core/file-logging.conf", Set.of("FILE_LOGGING_"));
        manifest.put("core/network.conf", Set.of("NETWORK_MODULE_"));
        manifest.put("ui-sdk.conf", Set.of("UI_SDK_"));

        return new DotConfSpec(
            "nested-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");
    }

    private ProcessingResult<LxVariablesInt> resolveNested(
        LxVariablesInt base
    ) {
        return DotConfOverlay.resolveOverlay(base, shippedDir, overlayDir, nestedSpec());
    }

    @Test
    void nestedFilesLoadThroughTheirRelativePath() throws IOException {
        dirs();
        writeConf(shippedDir, "core/file-logging.conf",
            "FILE_LOGGING_ENABLED=true\n");
        writeConf(shippedDir, "core/network.conf",
            "NETWORK_MODULE_SSL_ENABLED=false\n");
        writeConf(shippedDir, "ui-sdk.conf", "UI_SDK_THEME=paper\n");

        ProcessingResult<LxVariablesInt> result =
            resolveNested(base(emptyEnv()));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("true", result.getData().get("FILE_LOGGING_ENABLED"));
        assertEquals("false", result.getData().get("NETWORK_MODULE_SSL_ENABLED"));
        assertEquals("paper", result.getData().get("UI_SDK_THEME"));
    }

    @Test
    void overlayMirrorsTheShippedSubpath() throws IOException {
        dirs();
        writeConf(shippedDir, "core/file-logging.conf",
            "FILE_LOGGING_ENABLED=true\nFILE_LOGGING_MODE=MIXED\n");
        // the SAME relative path under the overlay dir is the
        // sanctioned override channel — per-key, siblings survive
        writeConf(overlayDir, "core/file-logging.conf",
            "FILE_LOGGING_ENABLED=false\n");
        // a DIFFERENT subdir with the same filename is a DIFFERENT
        // file — no pairing, and its keys would be a cross-file
        // duplicate (covered by uniqueness, not by name)
        writeConf(overlayDir, "other/file-logging.conf",
            "FILE_LOGGING_MODE=OTHER\n");

        ProcessingResult<LxVariablesInt> result =
            resolveNested(base(emptyEnv()));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("false", result.getData().get("FILE_LOGGING_ENABLED"),
            "the overlay's same-relative-path key wins");
        assertEquals("MIXED", result.getData().get("FILE_LOGGING_MODE"),
            "the differently-pathed file is not in the manifest —"
                + " WARNED and skipped, never paired by basename");
    }

    @Test
    void sameFilenameInDifferentSubdirsIsNotPaired() throws IOException {
        dirs();
        // same basename under two different layer subdirs — both in
        // the manifest; the shipped/overlay pairing is by FULL
        // relative path, never by basename
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("a/x.conf", Set.of("K_"));
        manifest.put("b/x.conf", Set.of("K_"));

        DotConfSpec spec = new DotConfSpec(
            "pair-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        writeConf(shippedDir, "a/x.conf", "K_ONE=one\n");
        writeConf(overlayDir, "b/x.conf", "K_ONE=other\n");

        ProcessingResult<LxVariablesInt> result = DotConfOverlay.resolveOverlay(
            base(emptyEnv()), shippedDir, overlayDir, spec);

        // the two files are distinct manifest entries — the same
        // key in both is a cross-file duplicate, NOT an override
        assertNotNull(result);
        assertFalse(result.getSuccess(),
            "same basename in different subdirs must not pair");
    }

    @Test
    void scanDepthBoundSkipsDeeperNesting() throws IOException {
        dirs();
        // MAX_SCAN_DEPTH = 2 subdir levels: "l1/l2/x.conf" scans,
        // "l1/l2/l3/x.conf" does not
        writeConf(shippedDir, "l1/l2/x.conf", "K_DEEP=two\n");
        writeConf(shippedDir, "l1/l2/l3/x.conf", "K_DEEPER=three\n");

        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("l1/l2/x.conf", Set.of("K_"));
        manifest.put("l1/l2/l3/x.conf", Set.of("K_"));

        DotConfSpec spec = new DotConfSpec(
            "depth-test", "unused.shipped", "unused.overlay",
            "config-overlay", manifest, Set.of(), "$ t", "$ t");

        ProcessingResult<LxVariablesInt> result = DotConfOverlay.resolveOverlay(
            base(emptyEnv()), shippedDir, overlayDir, spec);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("two", result.getData().get("K_DEEP"));
        assertNull(result.getData().get("K_DEEPER"),
            "files beyond MAX_SCAN_DEPTH are out of contract");
    }

    @Test
    void nestedUnknownFileIsWarnedAndSkipped() throws IOException {
        dirs();
        writeConf(shippedDir, "core/stray.conf", "K_STRAY=yes\n");
        writeConf(shippedDir, "ui-sdk.conf", "UI_SDK_THEME=paper\n");

        ProcessingResult<LxVariablesInt> result = resolveNested(base(emptyEnv()));

        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData().get("K_STRAY"),
            "a nested *.conf outside the manifest contributes nothing");
        assertEquals("paper", result.getData().get("UI_SDK_THEME"));
    }

    @Test
    void flatAndNestedFilesCoexist() throws IOException {
        dirs();
        // transition contract: flat names and nested paths are both
        // legal manifest keys in ONE spec
        writeConf(shippedDir, "ui-sdk.conf", "UI_SDK_THEME=paper\n");
        writeConf(shippedDir, "core/file-logging.conf",
            "FILE_LOGGING_ENABLED=true\n");

        ProcessingResult<LxVariablesInt> result = resolveNested(base(emptyEnv()));

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_SDK_THEME"));
        assertEquals("true", result.getData().get("FILE_LOGGING_ENABLED"));
    }

    // ==================== IN-TREE-ONLY dir resolution ==============
    // The overlay dir resolves: explicit -D<spec.overlayDirProperty>=
    // sysprop -> the in-tree default <parent of
    // -D<spec.configDirProperty>/<spec.overlayDirName> -> null (no
    // in-tree anchor). There is deliberately NO XDG/HOME//tmp
    // fallback — pin all three branches hermetically through the
    // spec's sysprops.

    @Test
    void overlayDirDefaultsToInTreeConfigOverlay() {
        Path appRoot = tempDir.resolve("app");
        Path shipped = appRoot.resolve("configs");
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        System.setProperty(SPEC.configDirProperty(), shipped.toString());
        System.clearProperty(SPEC.overlayDirProperty());

        try {
            assertEquals(appRoot.resolve("config-overlay"),
                DotConfOverlay.overlayDir(null, SPEC),
                "the default overlay is <app>/config-overlay — the"
                    + " parent of the shipped configs dir");
        }
        finally {
            restoreProperty(SPEC.configDirProperty(), priorDir);
            restoreProperty(SPEC.overlayDirProperty(), priorOverlay);
        }
    }

    @Test
    void overlayDirExplicitSyspropWins() {
        Path explicit = tempDir.resolve("explicit-overlay");
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        System.setProperty(SPEC.configDirProperty(),
            tempDir.resolve("app").resolve("configs").toString());
        System.setProperty(SPEC.overlayDirProperty(), explicit.toString());

        try {
            assertEquals(explicit, DotConfOverlay.overlayDir(null, SPEC));
        }
        finally {
            restoreProperty(SPEC.configDirProperty(), priorDir);
            restoreProperty(SPEC.overlayDirProperty(), priorOverlay);
        }
    }

    @Test
    void overlayDirWithoutConfigDirIsNullNeverHome() {
        String priorDir = System.getProperty(SPEC.configDirProperty());
        String priorOverlay = System.getProperty(SPEC.overlayDirProperty());

        System.clearProperty(SPEC.configDirProperty());
        System.clearProperty(SPEC.overlayDirProperty());

        try {
            assertNull(DotConfOverlay.overlayDir(null, SPEC),
                "no config dir => no in-tree anchor => no overlay —"
                    + " the layer is OFF, never a ~/.config fallback");
        }
        finally {
            restoreProperty(SPEC.configDirProperty(), priorDir);
            restoreProperty(SPEC.overlayDirProperty(), priorOverlay);
        }
    }

    @Test
    void shippedDirFollowsTheSpecSysprop() {
        Path shipped = tempDir.resolve("shipped-configs");
        String prior = System.getProperty(SPEC.configDirProperty());

        System.setProperty(SPEC.configDirProperty(), shipped.toString());

        try {
            assertEquals(shipped, DotConfOverlay.shippedDir(SPEC));
        }
        finally {
            restoreProperty(SPEC.configDirProperty(), prior);
        }
    }

    private static void restoreProperty(String key, String prior) {
        if (prior == null)
            System.clearProperty(key);
        else
            System.setProperty(key, prior);
    }

    // ==================== runtime.conf (built-in vars file) ========
    // Core's dedicated file joins the overlay resolution outside the
    // manifest scan: <shippedDir>/runtime.conf (or the latched
    // CoreVarBootstrap path) parses through the same .conf grammar,
    // merges LAST (latest-wins over every manifest file) and still
    // honors the exception-key denylist — so "$ var-sync" output
    // round-trips through reloads exactly like through restarts.

    @Test
    void runtimeConfValuesJoinTheFileLayer() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=paper\n");
        // unclaimed keys are runtime.conf's whole purpose; a claimed
        // key in it simply wins by latest-wins
        writeConf(shippedDir, "runtime.conf",
            "UNCLAIMED_LAB_VAR=from-runtime\nUI_LAB_GPU_TEST=true\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-runtime", result.getData().get("UNCLAIMED_LAB_VAR"));
        assertEquals("true", result.getData().get("UI_LAB_GPU_TEST"));
        assertTrue(result.getData().fetchFileLayerKeys()
            .contains("UNCLAIMED_LAB_VAR"),
            "runtime.conf values carry the file origin like any file");
    }

    @Test
    void runtimeConfWinsOverManifestFiles() throws IOException {
        dirs();
        writeConf(shippedDir, "ui-component-lab.conf",
            "UI_LAB_THEME=cinematic\n");
        writeConf(shippedDir, "runtime.conf", "UI_LAB_THEME=paper\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("paper", result.getData().get("UI_LAB_THEME"),
            "runtime.conf loads last — latest-wins over the manifest files");
    }

    @Test
    void runtimeConfExceptionKeysAreDropped() throws IOException {
        dirs();
        writeConf(shippedDir, "runtime.conf",
            "UI_LAB_STORE_DIR=/etc/passwd\nUNCLAIMED_LAB_VAR=ok\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData().get("UI_LAB_STORE_DIR"),
            "the launcher-seam denylist applies to runtime.conf too");
        assertEquals("ok", result.getData().get("UNCLAIMED_LAB_VAR"));
    }

    @Test
    void runtimeConfMalformedFailsTheOverlayHonestly() throws IOException {
        dirs();
        writeConf(shippedDir, "runtime.conf", "not-a-key-value-line\n");

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertFalse(result.getSuccess(),
            "a torn runtime.conf is a file-layer failure, never silent");
    }

    @Test
    void latchedRuntimeConfPathBeatsTheShippedDirFallback() throws IOException {
        dirs();
        Path latched = Files.createDirectories(tempDir.resolve("elsewhere"))
            .resolve("runtime.conf");
        Files.writeString(latched, "UNCLAIMED_LAB_VAR=latched\n",
            StandardCharsets.UTF_8);
        // a DIFFERENT runtime.conf under the shipped dir must lose to
        // the bootstrap-latched path
        writeConf(shippedDir, "runtime.conf", "UNCLAIMED_LAB_VAR=shipped\n");
        RuntimeConfFile.register(latched);

        ProcessingResult<LxVariablesInt> result = resolve(
            base(emptyEnv()), shippedDir, overlayDir);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("latched", result.getData().get("UNCLAIMED_LAB_VAR"));
    }
}
