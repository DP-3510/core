package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
// mvn
// own
import io.github.dp3510.core.config.DotConfSpec;
import io.github.dp3510.core.config.DotConfSpecRegistry;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ var" — prints the sorted variables table. Pure arg-map command:
// no declared args, never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (explicit for clarity — the
// LxCommandInt default is false since 2.0.0). The printed table IS
// the command output, so the returned result only feeds the && chain
// gate; sensitive values stay redacted by the existing
// Output.isSensitiveName detection, and declared secret var keys
// (SecretVarKeys — excluded from the snapshot since secret-zero s4)
// render as masked "secret-var" rows sourced from a wiped live probe.
public class VarListCommand implements LxCommandInt {

    // VARIABLES
    private static final String TABLE_TITLE = "Variables";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String SECRET_HIDDEN_VALUE = "<hidden>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";
    private static final String STATE_SECRET_VAR = "secret-var";
    private static final String STATE_FILE = "file";
    private static final String STATE_ARG = "arg";

    // legend rendered under the table — the green-row classification
    // is manifest ownership (see isApplicationVariable), never a
    // name-prefix guess
    private static final String LEGEND_GREEN = AnsiText.GREEN + "green" + AnsiText.RESET;
    private static final String LEGEND_TEXT =
        "\nLegend: " + LEGEND_GREEN + " rows = application-layer variables"
            + " (keys owned by the app's .conf manifest layer);"
            + " uncolored rows = core/process variables.\n";

    // CONSTRUCTORS
    public VarListCommand(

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
                    "The VARIABLES module is not registered.", false);

            // sorted copy for deterministic row order; null keys cannot be
            // sorted and are skipped
            Map<String, String> sourceValues = variables.asMap();
            TreeMap<String, String> sortedValues = new TreeMap<>();
            ArrayList<String> sourceKeys = new ArrayList<>(sourceValues.keySet());
            for (int i = 0; i < sourceKeys.size(); i++) {
                String key = sourceKeys.get(i);
                if (key == null)
                    continue;

                sortedValues.put(key, sourceValues.get(key));
            }

            // secret-zero s4: declared secret keys are excluded from the
            // variables snapshot, so asMap() no longer lists them.
            // Probe the LIVE source for each declared key not already
            // present (overridden secret keys ARE in the snapshot and
            // are listed by the normal row path, masked); the probed
            // char[] is wiped immediately and the value is NEVER rendered
            TreeSet<String> liveSecretKeys = new TreeSet<>();
            for (String declaredKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
                if (sortedValues.containsKey(declaredKey))
                    continue;

                ProcessingResult<char[]> probe = SecretVarProbe.fetchCharArray(declaredKey);
                char[] probed = probe == null ? null : probe.getData();
                try {
                    if (probe != null && probe.getSuccess() && probed != null && probed.length > 0)
                        liveSecretKeys.add(declaredKey);
                }
                finally {
                    if (probed != null)
                        Arrays.fill(probed, '\0');
                }
            }

            // file-layer origin (var-layer visibility): keys the app's
            // own .conf/application.properties overlay supplied through
            // LxVariablesInt.withFileLayer render "file" — distinct
            // from runtime "override" edits, bootstrap "arg" sources
            // (--KEY=VALUE pairs resolved by CoreVarBootstrap) and
            // "system" variables. A null set (custom LxVariablesInt
            // implementations) means no layer tracking.
            Set<String> fileLayerKeys = variables.fetchFileLayerKeys();
            Set<String> argLayerKeys = variables.fetchArgLayerKeys();

            TreeSet<String> displayKeys = new TreeSet<>(sortedValues.keySet());
            displayKeys.addAll(liveSecretKeys);

            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("VALUE");
            headers.add("LEN");
            headers.add("STATE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            for (String key : displayKeys) {
                boolean liveSecret = liveSecretKeys.contains(key);
                String value = liveSecret ? null : sortedValues.get(key);
                // declared secret keys are masked unconditionally —
                // including runtime overrides whose names might not match
                // the sensitive-name heuristic
                boolean sensitive = liveSecret
                    || SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(key)
                    || Output.isSensitiveName(key);

                String displayValue;
                if (liveSecret)
                    displayValue = SECRET_HIDDEN_VALUE;
                else if (sensitive)
                    displayValue = REDACTED_VALUE;
                else
                    displayValue = value;

                ArrayList<String> row = new ArrayList<>();
                row.add(key);
                row.add(displayValue);
                row.add(liveSecret || sensitive || value == null ? EMPTY_LENGTH : String.valueOf(value.length()));
                row.add(liveSecret
                    ? STATE_SECRET_VAR
                    : (argLayerKeys != null && argLayerKeys.contains(key)
                        ? STATE_ARG
                        : (fileLayerKeys != null && fileLayerKeys.contains(key)
                            ? STATE_FILE
                            : (variables.isOverridden(key) ? STATE_OVERRIDE : STATE_SYSTEM))));

                // application-layer coloring: a key is an APPLICATION
                // variable when a registered DotConfSpec manifest claims
                // it through a file under the app's own layer dir
                // (<appName>/... — e.g. "ui-component-lab/
                // ui-component-lab.conf" for spec appName
                // "ui-component-lab"). Core/sdk layer files inside the
                // same manifest, unclaimed process variables and an
                // absent registry all stay uncolored — honest empty.
                if (isApplicationVariable(key))
                    colorRowGreen(row);

                rows.add(row);
            }

            // cell redaction is disabled because the NAME column legitimately
            // holds sensitive-looking names; VALUE cells are redacted above
            Output.printTable(TABLE_TITLE, headers, rows, false);

            LogOutputModule.getInstance().printCommandOutput(LEGEND_TEXT);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The variables were listed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [VarListCommand].", e);
        }
    }

    // APPLICATION-VARIABLE CLASSIFICATION — truthful manifest
    // ownership, never a prefix guess: the key must be claimed by a
    // registered DotConfSpec AND route to a manifest file under the
    // spec's own appName directory ("<appName>/..." — the convention
    // every DP-3510 app manifest follows: the app-owned .conf lives
    // in its own layer dir next to core/, gpu-sdk/, ui-sdk/ files).
    // Anything else — core/sdk layer files, unclaimed OS variables,
    // a null/blank key, an absent registry — is NOT an application
    // variable.
    private static boolean isApplicationVariable(
        String key
    ) {
        try {
            DotConfSpec spec = DotConfSpecRegistry.specForKey(key);
            if (spec == null)
                return false;

            String manifestFile = spec.manifestFileForKey(key);
            return manifestFile != null
                && manifestFile.startsWith(spec.appName() + "/");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while classifying the application variable [" + key + "].", e);
            return false;
        }
    }

    // wraps every non-null cell of the row in the ANSI green sequence;
    // Output.formatTableCell preserves well-formed SGR sequences and
    // measures them zero-width, so the strict column math is unaffected
    private static void colorRowGreen(
        ArrayList<String> row
    ) {
        for (int i = 0; i < row.size(); i++) {
            String cell = row.get(i);
            if (cell != null)
                row.set(i, AnsiText.GREEN + cell + AnsiText.RESET);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // var only prints a table and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Variables & configuration",
            "lists variables visible to core.",
            "Prints the sorted variables table: NAME, VALUE (redacted for sensitive-looking names), value length and STATE (system = process variables, file = app .conf/properties file layer, arg = bootstrap --KEY=VALUE source, override = runtime edit, secret-var = masked live secret). Application-layer variables — keys owned by the app's .conf manifest layer — render green with a legend line under the table.",
            null,
            null,
            null
        );
    }
}
