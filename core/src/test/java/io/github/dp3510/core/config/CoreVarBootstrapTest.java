package io.github.dp3510.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// CoreVarBootstrapTest — hermetic coverage of the LEVEL-0/LABEL-1
// var resolution engine: directive parsing (every rejection branch),
// source collection (args/file/spec), precedence orders, fallback
// on/off, provenance marks and the spec-absent env-only default.
// No display, no real env mutation, no real filesystem roots —
// @TempDir everywhere, sysprops pinned and restored.
class CoreVarBootstrapTest {

    private static final String ARG_KEY = "CORE_VAR_BOOTSTRAP_TEST_ARG";
    private static final String FILE_KEY = "CORE_VAR_BOOTSTRAP_TEST_FILE";
    private static final String SPEC_KEY = "CORE_VAR_BOOTSTRAP_SPEC";

    @TempDir
    Path tempDir;

    // SECTION — directive parsing defaults and happy paths

    @Test
    void nullArgsResolveToEnvOnly() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(null);

        assertNotNull(result);
        assertTrue(result.getSuccess(), "null args must resolve: " + result.getMessage());
        assertNotNull(result.getData());

        // env-only parity: the resolved snapshot IS the system
        // snapshot — today's default behavior, byte-for-byte
        assertEquals(VariablesModule.system().asMap(), result.getData().asMap());
        assertTrue(result.getData().fetchFileLayerKeys().isEmpty());
        assertTrue(result.getData().fetchArgLayerKeys().isEmpty());
    }

    @Test
    void emptyArgsResolveToEnvOnly() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[0]);

        assertTrue(result.getSuccess());
        assertEquals(VariablesModule.system().asMap(), result.getData().asMap());
    }

    @Test
    void nonDirectiveArgsAreIgnoredByDefault() {
        // app arguments pass through untouched when no directives
        // activate the args source — "--FOO=bar" is just an app arg
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] { "--" + ARG_KEY + "=should-not-appear", "positional" });

        assertTrue(result.getSuccess());
        assertNull(result.getData().get(ARG_KEY),
            "arg-shaped tokens must not become vars without --config-source=args");
    }

    @Test
    void lookalikeDirectivePrefixIsNotADirective() {
        // "--configuration=x" shares the prefix but is NOT inside the
        // reserved "--config[-]" namespace — it stays an app arg
        ProcessingResult<VarBootstrapDirectives> parsed =
            CoreVarBootstrap.parseDirectives(new String[] { "--configuration=x" });

        assertTrue(parsed.getSuccess());
        assertEquals(Set.of("env"), parsed.getData().sources());
    }

    @Test
    void sourceBothExpandsToEnvAndFile() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=both" });

        assertTrue(parsed.getSuccess());
        assertEquals(Set.of("env", "file"), parsed.getData().sources());
        // canonical default order filtered to active sources:
        // file above env — env is the fallback layer
        assertEquals(List.of("file", "env"), parsed.getData().order());
    }

    @Test
    void sourceAllActivatesEverySourceWithArgsOnTop() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=all" });

        assertTrue(parsed.getSuccess());
        assertEquals(Set.of("env", "file", "args"), parsed.getData().sources());
        assertEquals(List.of("args", "file", "env"), parsed.getData().order());
    }

    @Test
    void csvSourceListParses() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=file,args" });

        assertTrue(parsed.getSuccess());
        assertEquals(Set.of("file", "args"), parsed.getData().sources());
        // default order filtered: args above file
        assertEquals(List.of("args", "file"), parsed.getData().order());
    }

    // SECTION — directive rejection branches (all fatal)

    @Test
    void unknownDirectiveFails() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-bogus=1" });

        assertFalse(parsed.getSuccess());
        assertTrue(parsed.getMessage().contains("--config-bogus"));
    }

    @Test
    void bareConfigTokenFails() {
        ProcessingResult<VarBootstrapDirectives> parsed =
            CoreVarBootstrap.parseDirectives(new String[] { "--config" });

        assertFalse(parsed.getSuccess());
    }

    @Test
    void unknownSourceTokenFails() {
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=bogus" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=env,env" }).getSuccess());
    }

    @Test
    void unsupportedFormatFailsHonestly() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-format=yaml" });

        assertFalse(parsed.getSuccess());
        assertTrue(parsed.getMessage().contains("yaml"));
        assertTrue(parsed.getMessage().contains("conf"),
            "the error must name the registered formats");
    }

    @Test
    void registeredFormatParses() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-format=json,properties" });

        assertTrue(parsed.getSuccess());
        assertEquals(Set.of("json", "properties"), parsed.getData().formats());
    }

    @Test
    void scalarDirectivesRejectDuplicatesAndBadValues() {
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-dir=/a", "--config-dir=/b" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-path=sideways" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-path=absolute", "--config-path=relative" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-fallback=maybe" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-fallback=on", "--config-fallback=off" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-dir" }).getSuccess());
    }

    @Test
    void orderMustBePermutationOfActiveSources() {
        // names an inactive source
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-source=args", "--config-order=args,env" }).getSuccess());
        // misses an active source
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-source=all", "--config-order=args,env" }).getSuccess());
        // duplicate token
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-source=all", "--config-order=args,args,env,file" }).getSuccess());
        // unknown token
        assertFalse(CoreVarBootstrap.parseDirectives(new String[] {
            "--config-source=all", "--config-order=args,env,file,bogus" }).getSuccess());
        // valid permutation
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-source=all", "--config-order=file,env,args" });
        assertTrue(parsed.getSuccess());
        assertEquals(List.of("file", "env", "args"), parsed.getData().order());
    }

    @Test
    void fileDirectiveParsesRepeatedAndCsv() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-file=a.conf", "--config-file=b.conf,c.conf" });

        assertTrue(parsed.getSuccess());
        assertEquals(List.of("a.conf", "b.conf", "c.conf"), parsed.getData().files());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-file=" }).getSuccess());
    }

    // SECTION — args source

    @Test
    void argsSourceCollectsKeyValuePairs() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=args",
                "--" + ARG_KEY + "=hello world",
                "--ANOTHER_BOOTSTRAP_VAR=42",
                "app-positional" });

        assertTrue(result.getSuccess(), result.getMessage());
        LxVariablesInt vars = result.getData();

        assertEquals("hello world", vars.get(ARG_KEY));
        assertEquals("42", vars.get("ANOTHER_BOOTSTRAP_VAR"));
        assertTrue(vars.fetchArgLayerKeys().contains(ARG_KEY));
        assertTrue(vars.isOverridden(ARG_KEY),
            "arg-sourced keys are non-system (overridden) values");
        assertFalse(vars.fetchFileLayerKeys().contains(ARG_KEY));

        // env source off: the process environment is absent entirely
        assertNull(vars.get("PATH"),
            "--config-source=args disables the env source");
    }

    @Test
    void envAndArgsSourcesCoexist() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] { "--config-source=env,args", "--" + ARG_KEY + "=v" });

        assertTrue(result.getSuccess());
        assertEquals("v", result.getData().get(ARG_KEY));
        if (System.getenv("PATH") != null)
            assertEquals(System.getenv("PATH"), result.getData().get("PATH"),
                "env winners stay genuinely system-sourced");
        assertFalse(result.getData().isOverridden("PATH"));
        assertTrue(result.getData().fetchArgLayerKeys().contains(ARG_KEY));
    }

    @Test
    void argKeyMustMatchVarPattern() {
        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=args", "--BAD-KEY=x" }).getSuccess());
        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=args", "--=x" }).getSuccess());
        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=args", "--" + ARG_KEY + "=1", "--" + ARG_KEY + "=2" }).getSuccess(),
            "duplicate arg keys are an honest error");
    }

    @Test
    void nonKeyValueDashArgIsWarnedAndIgnored() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] { "--config-source=args", "--just-a-flag", "positional" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(0, result.getData().asMap().size());
    }

    // SECTION — file source: explicit files, formats, paths

    private Path writeFile(String name, String content) throws Exception {
        Path file = tempDir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    @Test
    void confFileResolvesByExtension() throws Exception {
        writeFile("vars.conf",
            "# comment\n" + FILE_KEY + "=file-value\nQUOTED=\"two words\"\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-file=vars.conf" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("file-value", result.getData().get(FILE_KEY));
        assertEquals("two words", result.getData().get("QUOTED"));
        assertTrue(result.getData().fetchFileLayerKeys().contains(FILE_KEY));
        assertTrue(result.getData().isOverridden(FILE_KEY),
            "file-sourced keys are overridden (non-system) values");
    }

    @Test
    void jsonPropertiesTxtFormatsResolve() throws Exception {
        writeFile("vars.json", "{\"" + FILE_KEY + "\":\"json-value\",\"J\":\"x\"}");
        writeFile("vars.properties", "P_ONE=prop-one\nP_TWO:prop two\n! bang comment\n");
        writeFile("vars.txt", "T_ONE=txt-one\n# hash comment\nT_TWO=two words # kept literal?\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-file=vars.json,vars.properties,vars.txt" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("json-value", result.getData().get(FILE_KEY));
        assertEquals("prop-one", result.getData().get("P_ONE"));
        assertEquals("prop two", result.getData().get("P_TWO"));
        assertEquals("txt-one", result.getData().get("T_ONE"));
        // txt keeps the remainder literal after '=' — '#' is not a
        // comment inside a value for the txt grammar
        assertEquals("two words # kept literal?", result.getData().get("T_TWO"));
    }

    @Test
    void explicitFormatOverridesExtensionInference() throws Exception {
        // conf grammar in a file with no registered extension
        writeFile("vars.conf", FILE_KEY + "=conf-in-conf\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-format=conf",
                "--config-file=vars.conf" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("conf-in-conf", result.getData().get(FILE_KEY));
    }

    @Test
    void unknownExtensionWithoutFormatFailsHonestly() throws Exception {
        writeFile("vars.unknownext", "A=1\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-file=vars.unknownext" });

        assertFalse(result.getSuccess());
        assertTrue(result.getMessage().contains("vars.unknownext"));
    }

    @Test
    void missingFileFailsUnlessFallback() throws Exception {
        String[] args = {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=does-not-exist.conf" };

        assertFalse(CoreVarBootstrap.process(args).getSuccess());

        String[] fallbackArgs = {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=does-not-exist.conf",
            "--config-fallback=on" };

        ProcessingResult<LxVariablesInt> degraded = CoreVarBootstrap.process(fallbackArgs);
        assertTrue(degraded.getSuccess(),
            "--config-fallback=on degrades a missing file to a warning");
        assertEquals(0, degraded.getData().asMap().size());
    }

    @Test
    void malformedFileFailsUnlessFallback() throws Exception {
        writeFile("bad.conf", "NOT-A-KEY-VALUE-LINE\n");
        writeFile("good.conf", FILE_KEY + "=still-loaded\n");

        String[] args = {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=bad.conf,good.conf" };

        assertFalse(CoreVarBootstrap.process(args).getSuccess());

        // fallback skips ONLY the bad file — the good file survives
        ProcessingResult<LxVariablesInt> degraded = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-file=bad.conf,good.conf",
                "--config-fallback=on" });

        assertTrue(degraded.getSuccess());
        assertNull(degraded.getData().get("NOT-A-KEY-VALUE-LINE"));
        assertEquals("still-loaded", degraded.getData().get(FILE_KEY));
    }

    @Test
    void duplicateKeyAcrossFilesResolvesLatestWins() throws Exception {
        writeFile("one.conf", FILE_KEY + "=one\n");
        writeFile("two.conf", FILE_KEY + "=two\nOTHER=other\n");

        // docker-style latest-wins (user-mandated): the LATER file in
        // argument order supplies the value, the conflict is WARNED —
        // never a silent winner and never a hard error
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=one.conf,two.conf" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("two", result.getData().get(FILE_KEY),
            "the later file wins the duplicate key");
        assertEquals("other", result.getData().get("OTHER"),
            "non-conflicting keys from the later file still load");
    }

    @Test
    void duplicateKeyInsideOneFileFails() throws Exception {
        writeFile("dup.conf", FILE_KEY + "=1\n" + FILE_KEY + "=2\n");

        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=dup.conf" }).getSuccess());
    }

    @Test
    void argAndFilePrecedencePerOrder() throws Exception {
        writeFile("precedence.conf", FILE_KEY + "=from-file\n");

        // default order args > file > env: the arg wins over the file
        ProcessingResult<LxVariablesInt> argWins = CoreVarBootstrap.process(new String[] {
            "--config-source=file,args",
            "--config-dir=" + tempDir,
            "--config-file=precedence.conf",
            "--" + FILE_KEY + "=from-arg" });

        assertTrue(argWins.getSuccess());
        assertEquals("from-arg", argWins.getData().get(FILE_KEY));
        assertTrue(argWins.getData().fetchArgLayerKeys().contains(FILE_KEY));
        assertFalse(argWins.getData().fetchFileLayerKeys().contains(FILE_KEY));

        // explicit order file > args flips the winner — the SAME key
        // resolves exactly once under the configured chain
        ProcessingResult<LxVariablesInt> fileWins = CoreVarBootstrap.process(new String[] {
            "--config-source=file,args",
            "--config-order=file,args",
            "--config-dir=" + tempDir,
            "--config-file=precedence.conf",
            "--" + FILE_KEY + "=from-arg" });

        assertTrue(fileWins.getSuccess());
        assertEquals("from-file", fileWins.getData().get(FILE_KEY));
        assertTrue(fileWins.getData().fetchFileLayerKeys().contains(FILE_KEY));
        assertFalse(fileWins.getData().fetchArgLayerKeys().contains(FILE_KEY));
    }

    // SECTION — VARIABLES_PRECEDENCE_ORDER var (default chain knob)

    @Test
    void precedenceOrderVarSuppliesTheDefaultChain() throws Exception {
        writeFile("knob.conf", FILE_KEY + "=from-file\n");

        // sources=all + the knob as an arg-layer var: file beats
        // args under the knob chain even though the canonical
        // default puts args on top
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=all",
            "--VARIABLES_PRECEDENCE_ORDER=file,args,env",
            "--config-dir=" + tempDir,
            "--config-file=knob.conf",
            "--" + FILE_KEY + "=from-arg" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-file", result.getData().get(FILE_KEY),
            "the knob chain puts file above args");
        assertTrue(result.getData().fetchFileLayerKeys().contains(FILE_KEY));
        assertFalse(result.getData().fetchArgLayerKeys().contains(FILE_KEY));
    }

    @Test
    void explicitConfigOrderDirectiveBeatsTheVar() throws Exception {
        writeFile("knob2.conf", FILE_KEY + "=from-file\n");

        // --config-order is explicit — the var is ignored entirely
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=all",
            "--config-order=args,file,env",
            "--VARIABLES_PRECEDENCE_ORDER=file,args,env",
            "--config-dir=" + tempDir,
            "--config-file=knob2.conf",
            "--" + FILE_KEY + "=from-arg" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-arg", result.getData().get(FILE_KEY));
        assertTrue(result.getData().fetchArgLayerKeys().contains(FILE_KEY));
    }

    @Test
    void invalidPrecedenceOrderVarFailsHonestly() {
        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=all",
            "--VARIABLES_PRECEDENCE_ORDER=bogus,env",
            "--" + FILE_KEY + "=x" }).getSuccess());

        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=all",
            "--VARIABLES_PRECEDENCE_ORDER=args,args,env" }).getSuccess());
    }

    @Test
    void precedenceOrderVarIsFilteredToActiveSources() throws Exception {
        writeFile("knob3.conf", FILE_KEY + "=from-file\n");

        // sources=file,args only — the env token in the knob chain
        // is filtered out exactly like the canonical default
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file,args",
            "--VARIABLES_PRECEDENCE_ORDER=env,file,args",
            "--config-dir=" + tempDir,
            "--config-file=knob3.conf",
            "--" + FILE_KEY + "=from-arg" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-file", result.getData().get(FILE_KEY),
            "env filtered out; file still above args per the knob");
    }

    @Test
    void absoluteFileSpecPassesThroughInRelativeMode() throws Exception {
        Path file = writeFile("abs.conf", FILE_KEY + "=absolute\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=file",
                "--config-file=" + file.toAbsolutePath() });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("absolute", result.getData().get(FILE_KEY));
    }

    @Test
    void fileSourceWithoutFilesOrSpecWarnsButResolves() {
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] { "--config-source=file" });

        assertTrue(result.getSuccess(),
            "an empty file source degrades to an empty layer, never a failure");
        assertEquals(0, result.getData().asMap().size());
    }

    // SECTION — DotConfSpec two-layer path

    @Test
    void specLayersResolveShippedAndOverlay() throws Exception {
        Path appRoot = tempDir.resolve("app");
        Path shipped = appRoot.resolve("configs");
        Path overlay = appRoot.resolve("config-overlay");
        Files.createDirectories(shipped);
        Files.createDirectories(overlay);

        Files.writeString(shipped.resolve("core.conf"),
            SPEC_KEY + "=shipped\nCORE_ONLY_SHIPPED=1\n");
        Files.writeString(overlay.resolve("core.conf"),
            SPEC_KEY + "=overlay\nCORE_SPEC_OVERLAY_ONLY=2\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.resolve(
            new String[] { "--config-source=file" }, DotConfTestSpec.SPEC, shipped, overlay);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("overlay", result.getData().get(SPEC_KEY),
            "the same-filename overlay key wins over shipped");
        assertEquals("1", result.getData().get("CORE_ONLY_SHIPPED"));
        assertEquals("2", result.getData().get("CORE_SPEC_OVERLAY_ONLY"));
        assertTrue(result.getData().fetchFileLayerKeys().contains(SPEC_KEY));
    }

    @Test
    void specPrefixFilterAndExceptionDenylistHold() throws Exception {
        Path shipped = tempDir.resolve("shipped");
        Path overlay = tempDir.resolve("overlay");
        Files.createDirectories(shipped);

        Files.writeString(shipped.resolve("core.conf"),
            SPEC_KEY + "=kept\nFOREIGN_KEY=dropped\n");
        // the ui-component-lab.conf manifest prefix (UI_LAB_) DOES
        // cover the exception key — only the denylist drops it
        Files.writeString(shipped.resolve("ui-component-lab.conf"),
            "UI_LAB_STORE_DIR=/should-drop\nUI_LAB_KEEP=1\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.resolve(
            new String[] { "--config-source=file" }, DotConfTestSpec.SPEC, shipped, overlay);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("kept", result.getData().get(SPEC_KEY));
        assertEquals("1", result.getData().get("UI_LAB_KEEP"));
        assertNull(result.getData().get("FOREIGN_KEY"),
            "keys outside the manifest prefix are ignored by contract");
        assertNull(result.getData().get("UI_LAB_STORE_DIR"),
            "spec exception keys are WARNED and dropped");
    }

    @Test
    void explicitFileCollidingWithSpecKeyResolvesLatestWins() throws Exception {
        Path shipped = tempDir.resolve("shipped2");
        Files.createDirectories(shipped);
        Files.writeString(shipped.resolve("core.conf"), SPEC_KEY + "=from-spec\n");
        writeFile("extra.conf", SPEC_KEY + "=from-explicit\n");

        // latest-wins: the spec overlay merges BEFORE explicit
        // --config-file entries, so the explicit file supplies the
        // duplicate key's final value (warned, never silent)
        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.resolve(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-file=extra.conf" },
            DotConfTestSpec.SPEC, shipped, null);

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-explicit", result.getData().get(SPEC_KEY),
            "the later explicit file wins over the spec overlay");
    }

    @Test
    void specSyspropPathResolutionViaProcess() throws Exception {
        // the public process(args, spec) seam resolves spec dirs
        // through the spec's own sysprops — pinned and restored
        Path appRoot = tempDir.resolve("sysprop-app");
        Path shipped = appRoot.resolve("configs");
        Path overlay = appRoot.resolve("config-overlay");
        Files.createDirectories(shipped);
        Files.createDirectories(overlay);
        Files.writeString(shipped.resolve("core.conf"), SPEC_KEY + "=via-sysprop\n");

        String priorDir = System.getProperty(DotConfTestSpec.SPEC.configDirProperty());
        String priorOverlay = System.getProperty(DotConfTestSpec.SPEC.overlayDirProperty());
        System.setProperty(DotConfTestSpec.SPEC.configDirProperty(), shipped.toString());
        System.clearProperty(DotConfTestSpec.SPEC.overlayDirProperty());

        try {
            ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
                new String[] { "--config-source=file" }, DotConfTestSpec.SPEC);

            assertTrue(result.getSuccess(), result.getMessage());
            assertEquals("via-sysprop", result.getData().get(SPEC_KEY));
        }
        finally {
            restoreProperty(DotConfTestSpec.SPEC.configDirProperty(), priorDir);
            restoreProperty(DotConfTestSpec.SPEC.overlayDirProperty(), priorOverlay);
        }
    }

    @Test
    void specAbsentIsEnvOnlyEvenWithFileSourceDirectives() throws Exception {
        // spec == null: --config-file still works, but there is no
        // two-layer overlay — QRE-style apps are unaffected
        writeFile("plain.conf", FILE_KEY + "=plain\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(
            new String[] {
                "--config-source=env,file",
                "--config-dir=" + tempDir,
                "--config-file=plain.conf" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("plain", result.getData().get(FILE_KEY));
        if (System.getenv("PATH") != null)
            assertEquals(System.getenv("PATH"), result.getData().get("PATH"));
    }

    // SECTION — provenance lifecycle

    @Test
    void runtimeEditsClearArgAndFileProvenance() throws Exception {
        writeFile("edit.conf", FILE_KEY + "=file\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file,args",
            "--config-dir=" + tempDir,
            "--config-file=edit.conf",
            "--" + ARG_KEY + "=arg" });

        assertTrue(result.getSuccess());
        LxVariablesInt vars = result.getData();
        assertTrue(vars.fetchFileLayerKeys().contains(FILE_KEY));
        assertTrue(vars.fetchArgLayerKeys().contains(ARG_KEY));

        // a runtime with() edit re-supplies the value outside every
        // layer — origin becomes a plain "override"
        LxVariablesInt edited = vars.with(FILE_KEY, "edited");
        assertFalse(edited.fetchFileLayerKeys().contains(FILE_KEY));
        assertEquals("edited", edited.get(FILE_KEY));
        assertTrue(edited.isOverridden(FILE_KEY));

        LxVariablesInt editedArg = vars.with(ARG_KEY, "edited-arg");
        assertFalse(editedArg.fetchArgLayerKeys().contains(ARG_KEY));
    }

    @Test
    void fileLayerResubmissionDoesNotDisplaceArgKeys() throws Exception {
        // the DotConfOverlay reload contract: arg-layer keys are
        // boot-latched — a file layer never overwrites them
        writeFile("reload.conf", ARG_KEY + "=file-value\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file,args",
            "--config-dir=" + tempDir,
            "--config-file=reload.conf",
            "--" + ARG_KEY + "=arg-value" });

        assertTrue(result.getSuccess());
        assertEquals("arg-value", result.getData().get(ARG_KEY));
    }

    @Test
    void declaredSecretKeysAreDroppedFromFileSources() throws Exception {
        writeFile("secrets.conf",
            "VAULT_MODULE_SECRET_TOKEN=should-never-land\n" + FILE_KEY + "=plain\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-file=secrets.conf" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertNull(result.getData().get("VAULT_MODULE_SECRET_TOKEN"),
            "declared secret var keys are never injected from file layers");
        assertEquals("plain", result.getData().get(FILE_KEY));
    }

    // SECTION — --config-manifest

    @Test
    void manifestDirectiveParsesRepeatedSinglePaths() {
        ProcessingResult<VarBootstrapDirectives> parsed = CoreVarBootstrap.parseDirectives(
            new String[] {
                "--config-manifest=/abs/files.txt",
                "--config-manifest=rel/files.txt" });

        assertTrue(parsed.getSuccess());
        assertEquals(List.of("/abs/files.txt", "rel/files.txt"),
            parsed.getData().manifests());

        // one path per occurrence — commas are NOT a separator
        ProcessingResult<VarBootstrapDirectives> csv = CoreVarBootstrap.parseDirectives(
            new String[] { "--config-manifest=a.txt,b.txt" });

        assertTrue(csv.getSuccess());
        assertEquals(List.of("a.txt,b.txt"), csv.getData().manifests());

        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-manifest=" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-manifest" }).getSuccess());
        assertFalse(CoreVarBootstrap.parseDirectives(
            new String[] { "--config-manifest=   " }).getSuccess());
    }

    @Test
    void manifestExpandsListedFilesIntoTheRegistry() throws Exception {
        writeFile("vars.conf", FILE_KEY + "=from-manifest\n");
        writeFile("files.manifest",
            "# shipped config files\n" +
            "\n" +
            "   \n" +
            "   # indented comment\n" +
            "vars.conf\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=files.manifest" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-manifest", result.getData().get(FILE_KEY));
        assertTrue(result.getData().fetchFileLayerKeys().contains(FILE_KEY));
    }

    @Test
    void manifestAcceptsAbsoluteAndRelativeSpecs() throws Exception {
        Path abs = writeFile("abs-listed.conf", FILE_KEY + "=abs\n");
        writeFile("rel-listed.conf", "REL_KEY=rel\n");
        writeFile("mixed.manifest",
            abs.toAbsolutePath() + "\nrel-listed.conf\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=mixed.manifest" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("abs", result.getData().get(FILE_KEY));
        assertEquals("rel", result.getData().get("REL_KEY"));
    }

    @Test
    void missingManifestFailsUnlessFallback() {
        assertFalse(CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=no-such-manifest.txt" }).getSuccess());

        ProcessingResult<LxVariablesInt> degraded = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=no-such-manifest.txt",
            "--config-fallback=on" });

        assertTrue(degraded.getSuccess(),
            "--config-fallback=on degrades a missing manifest to a warning");
        assertEquals(0, degraded.getData().asMap().size());
    }

    @Test
    void emptyManifestContributesNothing() throws Exception {
        writeFile("empty.manifest", "# only comments\n\n   \n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=empty.manifest" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals(0, result.getData().asMap().size());
    }

    @Test
    void manifestFilesRankBelowSpecOverlayAndConfigFile() throws Exception {
        Path shipped = tempDir.resolve("shipped-manifest");
        Files.createDirectories(shipped);
        Files.writeString(shipped.resolve("core.conf"), SPEC_KEY + "=from-spec\n");

        writeFile("listed.conf", SPEC_KEY + "=from-manifest\n");
        writeFile("explicit.conf", SPEC_KEY + "=from-explicit\n");
        writeFile("files.manifest", "listed.conf\n");

        // the manifest batch merges BEFORE the spec overlay: the
        // overlay's shipped value still wins over the manifest file
        ProcessingResult<LxVariablesInt> specWins = CoreVarBootstrap.resolve(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-manifest=files.manifest" },
            DotConfTestSpec.SPEC, shipped, null);

        assertTrue(specWins.getSuccess(), specWins.getMessage());
        assertEquals("from-spec", specWins.getData().get(SPEC_KEY),
            "the spec overlay outranks manifest-listed files");

        // --config-file entries keep their later position: they beat
        // BOTH the manifest batch and the spec overlay
        ProcessingResult<LxVariablesInt> explicitWins = CoreVarBootstrap.resolve(
            new String[] {
                "--config-source=file",
                "--config-dir=" + tempDir,
                "--config-manifest=files.manifest",
                "--config-file=explicit.conf" },
            DotConfTestSpec.SPEC, shipped, null);

        assertTrue(explicitWins.getSuccess(), explicitWins.getMessage());
        assertEquals("from-explicit", explicitWins.getData().get(SPEC_KEY),
            "--config-file entries outrank manifest files and the spec overlay");
    }

    @Test
    void runtimeConfStillOutranksManifestListedFiles() throws Exception {
        writeFile("listed.conf", FILE_KEY + "=from-manifest\n");
        writeFile("files.manifest", "listed.conf\n");
        // --config-dir=<tempDir> anchors runtime.conf at the root
        writeFile("runtime.conf", FILE_KEY + "=from-runtime\n");

        ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.process(new String[] {
            "--config-source=file",
            "--config-dir=" + tempDir,
            "--config-manifest=files.manifest" });

        assertTrue(result.getSuccess(), result.getMessage());
        assertEquals("from-runtime", result.getData().get(FILE_KEY),
            "runtime.conf is appended last and keeps top file precedence");
    }

    @Test
    void identicalDuplicateAcrossManifestAndOverlayIsSilent() throws Exception {
        Path shipped = tempDir.resolve("shipped-silent");
        Files.createDirectories(shipped);
        Files.writeString(shipped.resolve("core.conf"), SPEC_KEY + "=same\n");

        // the manifest lists a shipped file the spec overlay ALSO
        // loads with the IDENTICAL value — the duplicate merges
        // silently (no boot-log spam)
        writeFile("listed.conf", SPEC_KEY + "=same\n");
        writeFile("files.manifest", "listed.conf\n");

        RecordingInterceptor interceptor = new RecordingInterceptor();
        LogOutputModule.getInstance().registerLogInterceptor(interceptor);

        try {
            ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.resolve(
                new String[] {
                    "--config-source=file",
                    "--config-dir=" + tempDir,
                    "--config-manifest=files.manifest" },
                DotConfTestSpec.SPEC, shipped, null);

            assertTrue(result.getSuccess(), result.getMessage());
            assertEquals("same", result.getData().get(SPEC_KEY));
            assertTrue(interceptor.events.stream().noneMatch(CoreVarBootstrapTest::isDuplicateWarning),
                "an identical-value duplicate across file sources must not warn");
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(interceptor);
        }
    }

    @Test
    void differingDuplicateAcrossManifestAndOverlayWarns() throws Exception {
        Path shipped = tempDir.resolve("shipped-differing");
        Files.createDirectories(shipped);
        Files.writeString(shipped.resolve("core.conf"), SPEC_KEY + "=from-spec\n");

        writeFile("listed.conf", SPEC_KEY + "=from-manifest\n");
        writeFile("files.manifest", "listed.conf\n");

        RecordingInterceptor interceptor = new RecordingInterceptor();
        LogOutputModule.getInstance().registerLogInterceptor(interceptor);

        try {
            ProcessingResult<LxVariablesInt> result = CoreVarBootstrap.resolve(
                new String[] {
                    "--config-source=file",
                    "--config-dir=" + tempDir,
                    "--config-manifest=files.manifest" },
                DotConfTestSpec.SPEC, shipped, null);

            assertTrue(result.getSuccess(), result.getMessage());
            assertEquals("from-spec", result.getData().get(SPEC_KEY),
                "the later spec overlay still wins the differing duplicate");
            assertTrue(interceptor.events.stream().anyMatch(CoreVarBootstrapTest::isDuplicateWarning),
                "a differing duplicate across file sources must warn");
        }
        finally {
            LogOutputModule.getInstance().unregisterLogInterceptor(interceptor);
        }
    }

    private static boolean isDuplicateWarning(LogEvent<?> event) {
        return event.getLogStatus() == LogStatus.WARNING
            && event.getMessage() != null
            && event.getMessage().contains("differ across file sources");
    }

    // SECTION — helpers

    private static void restoreProperty(String key, String prior) {
        if (prior == null)
            System.clearProperty(key);
        else
            System.setProperty(key, prior);
    }

    // INNER CLASSES — the log-pipeline interceptor seam: interceptors
    // observe every emitted event BEFORE output toggles gate the
    // sinks, so WARNING assertions stay hermetic (no console capture)
    private static class RecordingInterceptor implements LxLogInterceptorInt {

        private final List<LogEvent<?>> events = new ArrayList<>();

        @Override
        public String getInterceptorId() {
            return "core-var-bootstrap-test-recorder";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(LogEvent<?> event) {
            events.add(event);
            return ProcessingResult.successWithoutOutput(
                LogStatus.INFO, "event intercepted.", event);
        }
    }
}
