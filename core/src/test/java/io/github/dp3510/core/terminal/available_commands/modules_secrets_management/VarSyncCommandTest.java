package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
// core
import io.github.dp3510.core.config.RuntimeConfFile;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class VarSyncCommandTest {

    @TempDir
    Path tempDir;

    private final LxVariablesInt originalVariables = ModuleManager.getVariables();

    private final TerminalConfigurationsModule originalTerminalConfigurations =
        ModuleManager.getModule(TerminalConfigurationsModule.class);

    @AfterEach
    public void restoreRuntimeState() {
        ModuleManager.setVariables(this.originalVariables);
        ModuleManager.removeAdditionalModule(LxVariableFileWriterInt.MODULE_KEY);
        RuntimeConfFile.reset();
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        if (this.originalTerminalConfigurations != null)
            ModuleManager.addModule(TerminalConfigurationsModule.class,
                this.originalTerminalConfigurations);
    }

    // SUPPORT
    private String runWithCapturedOutput(
        Runnable commandRun
    ) {
        PrintStream realOut = System.out;
        ByteArrayOutputStream outputCapture = new ByteArrayOutputStream();

        try {
            System.setOut(new PrintStream(outputCapture));
            commandRun.run();
        }
        finally {
            System.setOut(realOut);
        }

        return outputCapture.toString(StandardCharsets.UTF_8);
    }

    // a register where SOME keys are runtime-edited (with()) and some
    // are plain snapshot values — VariablesModule.of marks nothing
    // overridden, with() marks the edit
    private void installVariables(
        Map<String, String> values,
        String... editedKeys
    ) {
        LxVariablesInt variables = VariablesModule.of(values);
        for (String key : editedKeys)
            variables = variables.with(key, values.get(key));

        ModuleManager.setVariables(variables);
    }

    private ProcessingResult<Boolean> runSync() {
        return new VarSyncCommand().processing(TerminalCommandInvocation.EMPTY);
    }

    // TESTS
    @Test
    public void testNoEditedVariablesIsHonestNoOp() {
        Map<String, String> values = new HashMap<>();
        values.put("PLAIN_VAR", "plain");
        installVariables(values);

        RuntimeConfFile.register(tempDir.resolve("runtime.conf"));

        ProcessingResult<Boolean> result = runSync();

        assertTrue(result.getSuccess(), result.getMessage());
        assertFalse(Files.exists(tempDir.resolve("runtime.conf")),
            "nothing edited -> nothing written");
    }

    @Test
    public void testEditedUnclaimedKeyWritesRuntimeConf() throws Exception {
        Path runtimeConf = tempDir.resolve("runtime.conf");
        RuntimeConfFile.register(runtimeConf);

        Map<String, String> values = new HashMap<>();
        values.put("UNCLAIMED_EDITED", "edited-value");
        values.put("UNTOUCHED_PLAIN", "untouched");
        installVariables(values, "UNCLAIMED_EDITED");

        ProcessingResult<Boolean> result = runSync();

        assertTrue(result.getSuccess(), result.getMessage());
        assertTrue(Files.isRegularFile(runtimeConf),
            "the built-in dedicated file must be created");

        String content = Files.readString(runtimeConf);
        assertTrue(content.contains("UNCLAIMED_EDITED=\"edited-value\""), content);
        assertFalse(content.contains("UNTOUCHED_PLAIN"),
            "untouched register values are never synced: " + content);

        // POST-SYNC — the persisted key left the edited set (file origin)
        LxVariablesInt after = ModuleManager.getVariables();
        assertTrue(after.fetchFileLayerKeys().contains("UNCLAIMED_EDITED"),
            "a synced key takes the file origin");
        assertFalse(after.isOverridden("UNCLAIMED_EDITED")
            && !after.fetchFileLayerKeys().contains("UNCLAIMED_EDITED")
            && !after.fetchArgLayerKeys().contains("UNCLAIMED_EDITED"),
            "a synced key must leave the runtime-edited set");
    }

    @Test
    public void testEditedKeyWithoutRuntimeConfIsReportedHonestly() {
        RuntimeConfFile.register(null);

        Map<String, String> values = new HashMap<>();
        values.put("UNCLAIMED_EDITED", "edited-value");
        installVariables(values, "UNCLAIMED_EDITED");

        ProcessingResult<Boolean> result = runSync();

        assertFalse(result.getSuccess(),
            "env-only mode: an edited key with no file target fails honestly");
    }

    @Test
    public void testRepeatedSyncDoesNotRewrite() throws Exception {
        Path runtimeConf = tempDir.resolve("runtime.conf");
        RuntimeConfFile.register(runtimeConf);

        Map<String, String> values = new HashMap<>();
        values.put("UNCLAIMED_EDITED", "v1");
        installVariables(values, "UNCLAIMED_EDITED");

        assertTrue(runSync().getSuccess());
        String first = Files.readString(runtimeConf);

        // second sync: the key is file-sourced now -> no edited keys
        ProcessingResult<Boolean> second = runSync();
        assertTrue(second.getSuccess(), second.getMessage());
        assertEquals(first, Files.readString(runtimeConf),
            "a synced key is not rewritten by a repeated $ var-sync");
    }

    @Test
    public void testRuntimeConfRoundTripsThroughBootstrap() throws Exception {
        // write runtime.conf via the sync path, then prove the
        // bootstrap loads it back as a file-layer value
        Path runtimeConf = tempDir.resolve("runtime.conf");
        RuntimeConfFile.register(runtimeConf);

        Map<String, String> values = new HashMap<>();
        values.put("BOOT_ROUND_TRIP", "persisted");
        installVariables(values, "BOOT_ROUND_TRIP");

        assertTrue(runSync().getSuccess());

        ProcessingResult<LxVariablesInt> booted =
            io.github.dp3510.core.config.CoreVarBootstrap.process(
                new String[] {
                    "--config-source=file",
                    "--config-dir=" + tempDir }, null);

        assertTrue(booted.getSuccess(), booted.getMessage());
        assertEquals("persisted", booted.getData().get("BOOT_ROUND_TRIP"));
        assertTrue(booted.getData().fetchFileLayerKeys().contains("BOOT_ROUND_TRIP"),
            "runtime.conf values load with the file origin");
    }

    // layer-colored-output s08: the "Variables sync" section title
    // carries the command's resolved layer id ("core" -> cyan under the
    // default style map); TERMINAL_OUTPUT_STYLING_ENABLED=false is the
    // plain fallback. The no-edit path prints the same section.
    @Test
    public void testSyncSectionTitleCarriesCoreLayerStyle() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule());

        Map<String, String> values = new HashMap<>();
        values.put("PLAIN_VAR", "plain");
        installVariables(values);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                runSync();
            }
        });

        assertTrue(output.contains("\u001B[36mVariables sync"), output);
    }

    @Test
    public void testSyncSectionTitlePlainWhenStylingDisabled() {
        ModuleManager.removeModule(TerminalConfigurationsModule.class);
        ModuleManager.addModule(TerminalConfigurationsModule.class,
            new TerminalConfigurationsModule(
                100, 8, 64, 100, 16, 64, 3, 300000, 64, 32,
                false, 2000,
                false, "core=cyan", "gray"));

        Map<String, String> values = new HashMap<>();
        values.put("PLAIN_VAR", "plain");
        installVariables(values);

        String output = runWithCapturedOutput(new Runnable() {
            @Override
            public void run() {
                runSync();
            }
        });

        assertTrue(output.contains("=== Variables sync"), output);
        assertFalse(output.contains("\u001B[36mVariables sync"), output);
    }

    @Test
    public void testCommandContract() {
        VarSyncCommand command = new VarSyncCommand();

        assertFalse(command.fetchInteractiveInput());

        TerminalCommandDocs docs = command.fetchCommandDocs();
        assertNotNull(docs);
        assertEquals("Variables & configuration", docs.fetchGroup());
    }
}
