package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.config.DotConfSpecRegistry;
import io.github.dp3510.core.config.DotConfWriter;
import io.github.dp3510.core.config.RuntimeConfFile;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ var-sync" — syncs the in-RAM variables register INTO the files.
// This is the persistence half of the unified var surface: "$ var"
// inspects the register, "$ var-set" edits it (RAM only — no file or
// OS-env write-back), and "$ var-sync" writes the register's
// RUNTIME-EDITED values back into the file layers. Explicit
// invocation only — nothing auto-syncs.
//
//   EDITED SET — a key counts as runtime-edited when the register
//   reports it overridden WITHOUT a file- or arg-layer origin
//   (overriddenKeys - fileLayerKeys - argLayerKeys): exactly the keys
//   "$ var-set" (or with()/withAll()) touched this process. Boot-time
//   file/arg winners and untouched env vars are NEVER written — files
//   already hold their values, and env-sourced values stay env-only.
//
//   ROUTING   edited + claimed by a registered DotConfSpec manifest
//             prefix -> the owning spec's user overlay through the
//             LxVariableFileWriterInt seam (additional module
//             [variable-file-writer], the routed
//             DotConfVariableFileWriterRouter latched by
//             DotConfSpecRegistry);
//             edited + claimed by NO spec -> core's built-in
//             dedicated file runtime.conf (RuntimeConfFile — resolved
//             at boot at the configured files root, loaded back as
//             the last/highest-precedence file source);
//             declared secret var keys -> never written.
//
//   POST-SYNC — every successfully persisted key is marked
//   file-layer-sourced (LxVariablesInt.withSyncedFileKeys): its
//   origin becomes "file" and it leaves the edited set, so a repeated
//   "$ var-sync" does not rewrite it. Env-only mode (no file source
//   root -> no runtime.conf, no specs) reports honestly that there is
//   nothing to sync into.
//
//   HONESTY — failures are reported by key name, never by value; the
//   command fails when any edited key could not be persisted.
public class VarSyncCommand implements LxCommandInt {

    // CONSTANTS
    private static final String RUNTIME_CONF_HEADER =
        "# runtime.conf — runtime-edited variables written by"
            + " [$ var-sync]; core's built-in dedicated vars file. It"
            + " loads as the last (highest-precedence) file source at"
            + " boot — latest-wins on duplicates.\n";

    // CONSTRUCTORS
    public VarSyncCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            LxVariablesInt variables = ModuleManager.getVariables();
            if (variables == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot sync variables: the VARIABLES module is not registered.",
                    false);

            Map<String, String> register = variables.asMap();
            if (register == null || register.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot sync variables: the variables register is empty.",
                    false);

            Set<String> fileLayerKeys = variables.fetchFileLayerKeys();
            Set<String> argLayerKeys = variables.fetchArgLayerKeys();

            // EDITED SET — deterministic order for stable reports
            List<String> editedKeys = new ArrayList<>();
            int secretsSkipped = 0;

            for (Map.Entry<String, String> entry : register.entrySet()) {
                String key = entry.getKey();
                if (key == null || key.isEmpty() || entry.getValue() == null)
                    continue;

                if (SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(key)) {
                    secretsSkipped++;
                    continue;
                }

                // runtime-edited = overridden with NO file/arg origin
                if (!variables.isOverridden(key)
                    || fileLayerKeys.contains(key)
                    || argLayerKeys.contains(key))
                    continue;

                editedKeys.add(key);
            }

            editedKeys.sort(String::compareTo);

            if (editedKeys.isEmpty()) {
                LinkedHashMap<String, Object> emptyRows = new LinkedHashMap<>();
                emptyRows.put("REGISTER_VARIABLES", register.size());
                emptyRows.put("EDITED", 0);
                emptyRows.put("SKIPPED_SECRETS", secretsSkipped);
                // layer-colored-output s08: the summary title carries
                // this command's resolved layer id ("core"); the
                // per-failure lines below stay plain command output
                Output.printSection(LayerOutput.resolveCommand(this), "Variables sync", emptyRows);

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "No runtime-edited variables to sync — the register"
                        + " matches the files (use [$ var-set] to edit"
                        + " values first).", true);
            }

            Object registeredWriter =
                ModuleManager.getAdditionalModules(LxVariableFileWriterInt.MODULE_KEY);
            LxVariableFileWriterInt specWriter =
                registeredWriter instanceof LxVariableFileWriterInt
                    ? (LxVariableFileWriterInt) registeredWriter : null;

            Path runtimeConf = RuntimeConfFile.resolve();

            int saved = 0;
            int noFileTarget = 0;
            List<String> failures = new ArrayList<>();
            Set<String> syncedKeys = new LinkedHashSet<>();

            for (String key : editedKeys) {
                String value = register.get(key);

                if (DotConfSpecRegistry.specForKey(key) != null) {
                    // spec-claimed -> the owning overlay through the
                    // routed writer seam
                    if (specWriter == null) {
                        failures.add(key + " (no file-layer writer"
                            + " registered — additional module ["
                            + LxVariableFileWriterInt.MODULE_KEY + "] absent)");
                        continue;
                    }

                    ProcessingResult<Boolean> writeResult =
                        invokeWriter(specWriter, key, value);

                    if (isWritten(writeResult)) {
                        saved++;
                        syncedKeys.add(key);
                    }
                    else {
                        failures.add(key + " (" + writeDetail(writeResult) + ")");
                    }
                    continue;
                }

                // unclaimed -> core's built-in dedicated runtime.conf
                if (runtimeConf == null) {
                    noFileTarget++;
                    continue;
                }

                ProcessingResult<Path> writeResult =
                    DotConfWriter.setValueInFile(key, value, runtimeConf,
                        RUNTIME_CONF_HEADER);

                if (writeResult != null && writeResult.getSuccess()) {
                    saved++;
                    syncedKeys.add(key);
                    continue;
                }

                failures.add(key + " (" + writeDetail(writeResult) + ")");
            }

            // POST-SYNC — persisted keys take the "file" origin and
            // leave the edited set; failed keys stay edited so a
            // repeated "$ var-sync" retries them
            if (!syncedKeys.isEmpty())
                ModuleManager.setVariables(
                    variables.withSyncedFileKeys(syncedKeys));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("REGISTER_VARIABLES", register.size());
            outputRows.put("EDITED", editedKeys.size());
            outputRows.put("SAVED", saved);
            outputRows.put("FAILED", failures.size());
            outputRows.put("NO_FILE_TARGET", noFileTarget);
            outputRows.put("SKIPPED_SECRETS", secretsSkipped);
            Output.printSection(LayerOutput.resolveCommand(this), "Variables sync", outputRows);

            for (String failure : failures)
                LogOutputModule.getInstance().printCommandOutput(
                    "FAILED to sync [" + failure + "]\n");

            if (!failures.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variables sync finished with " + failures.size()
                        + " of " + editedKeys.size()
                        + " edited variable(s) failed: "
                        + String.join("; ", failures), false);

            if (saved == 0)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variables sync saved nothing: " + noFileTarget
                        + " edited variable(s) have no file target"
                        + " (env-only mode — no runtime.conf and no"
                        + " spec claims them).", false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "Synced " + saved + " edited variable(s) into the"
                    + " file layers" + (noFileTarget > 0
                        ? " (" + noFileTarget
                            + " edited variable(s) skipped — no file"
                            + " target)" : "") + ".", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [VarSyncCommand].", e);
        }
    }

    // one writer invocation, fully isolated — an exception is an
    // honest per-key failure, never a command abort
    private ProcessingResult<Boolean> invokeWriter(
        LxVariableFileWriterInt writer,
        String key,
        String value
    ) {
        try {
            ProcessingResult<Boolean> result = writer.setValue(key, value);

            if (result == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The file-layer writer returned no result.", false);

            return result;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while writing the variable [" + key
                    + "] through the file-layer writer.", e, Boolean.FALSE);
        }
    }

    private boolean isWritten(
        ProcessingResult<Boolean> writeResult
    ) {
        try {
            return writeResult != null
                && writeResult.getSuccess()
                && Boolean.TRUE.equals(writeResult.getData());
        }
        catch (Exception e) {
            return false;
        }
    }

    private String writeDetail(
        ProcessingResult<?> writeResult
    ) {
        try {
            if (writeResult == null)
                return "no result";

            String message = writeResult.getMessage();
            return message == null || message.isEmpty()
                ? "the writer reported failure without a message" : message;
        }
        catch (Exception e) {
            return "unavailable";
        }
    }

    // pure arg-map command: no declared args, never reads stdin —
    // explicitly false for clarity (the LxCommandInt default)
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Variables & configuration",
            "syncs runtime-edited variables into the file layers.",
            "Writes every runtime-edited register variable into its file layer: spec-claimed keys go to the owning app's .conf overlay through the file-writer seam, unclaimed keys go to core's built-in runtime.conf at the configured files root. Untouched env/file/arg values are never written; declared secret keys are skipped; persisted keys are marked file-sourced so a repeated sync does not rewrite them. Env-only mode reports honestly that there is no file to sync into.",
            null,
            null,
            null
        );
    }
}
