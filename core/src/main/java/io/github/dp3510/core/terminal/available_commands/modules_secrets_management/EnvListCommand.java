package io.github.dp3510.core.terminal.available_commands.modules_secrets_management;
// java
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxNonInteractiveCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class EnvListCommand implements LxNonInteractiveCommandInt {

    // VARIABLES
    private static final String TABLE_TITLE = "Environment";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";

    @Override
    public void processing() {
        try {
            LxEnvironmentInt environment = ModuleManager.getEnvironment();
            if (environment == null) {
                ProcessingResult.error(LogStatus.ERROR, "The ENVIRONMENT module is not registered.");
                return;
            }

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
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [EnvListCommand].", e);
        }
    }
}
