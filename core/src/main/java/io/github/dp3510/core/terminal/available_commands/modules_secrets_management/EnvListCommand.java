package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// "$ env" — prints the sorted environment table. Pure arg-map command:
// no declared args, never reads stdin, so it explicitly overrides
// fetchInteractiveInput() to false (the LxCommandInt default is true
// for backward compatibility — see contract-01). The printed table IS
// the command output, so the returned result only feeds the && chain
// gate; sensitive values stay redacted by the existing
// Output.isSensitiveName detection.
public class EnvListCommand implements LxCommandInt {

    // VARIABLES
    private static final String TABLE_TITLE = "Environment";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";

    // CONSTRUCTORS
    public EnvListCommand(

    ) {

    }

    // OTHER
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            LxEnvironmentInt environment = ModuleManager.getEnvironment();
            if (environment == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The ENVIRONMENT module is not registered.", false);

            // sorted copy for deterministic row order; null keys cannot be
            // sorted and are skipped
            Map<String, String> sourceValues = environment.asMap();
            TreeMap<String, String> sortedValues = new TreeMap<>();
            ArrayList<String> sourceKeys = new ArrayList<>(sourceValues.keySet());
            for (int i = 0; i < sourceKeys.size(); i++) {
                String key = sourceKeys.get(i);
                if (key == null)
                    continue;

                sortedValues.put(key, sourceValues.get(key));
            }

            ArrayList<String> headers = new ArrayList<>();
            headers.add("NAME");
            headers.add("VALUE");
            headers.add("LEN");
            headers.add("STATE");

            ArrayList<ArrayList<String>> rows = new ArrayList<>();
            ArrayList<String> sortedKeys = new ArrayList<>(sortedValues.keySet());
            for (int i = 0; i < sortedKeys.size(); i++) {
                String key = sortedKeys.get(i);
                String value = sortedValues.get(key);
                boolean sensitive = Output.isSensitiveName(key);

                String displayValue;
                if (sensitive)
                    displayValue = REDACTED_VALUE;
                else
                    displayValue = value;

                ArrayList<String> row = new ArrayList<>();
                row.add(key);
                row.add(displayValue);
                row.add(sensitive || value == null ? EMPTY_LENGTH : String.valueOf(value.length()));
                row.add(environment.isOverridden(key) ? STATE_OVERRIDE : STATE_SYSTEM);
                rows.add(row);
            }

            // cell redaction is disabled because the NAME column legitimately
            // holds sensitive-looking names; VALUE cells are redacted above
            Output.printTable(TABLE_TITLE, headers, rows, false);

            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "The environment variables were listed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while processing [EnvListCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // env only prints a table and must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Modules & secrets management",
            "lists environment variables visible to core.",
            "Prints the sorted environment table: NAME, VALUE (redacted for sensitive-looking names), value length and STATE (override vs system).",
            null,
            null,
            null
        );
    }
}
