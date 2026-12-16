package io.github.dp3510.core.terminal.tools;
// java
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.Output.OutputStatus;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class EnvironmentInspectorTool {

    // VARIABLES
    private static final String SECTION_NAME = "Environment variable";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";
    private static final String YES = "yes";
    private static final String NO = "no";

    // CONSTRUCTORS
    private EnvironmentInspectorTool(

    ) {

    }

    // OTHER
    public static ProcessingResult<Boolean> printVariableDetail(
        String variableName
    ) {
        try {
            if (!validateVariableName(variableName))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            LxEnvironmentInt environment = ModuleManager.getEnvironment();
            if (environment == null) {
                ProcessingResult.error(LogStatus.ERROR, "The ENVIRONMENT module is not registered.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot inspect environment variable [" + variableName + "].");
            }

            // the section name must stay free of the variable name because a
            // sensitive-looking name would redact the whole section
            if (!environment.asMap().containsKey(variableName)) {
                Output.printSection(SECTION_NAME, OutputStatus.MISSING);
                return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + variableName + "] is missing.", false);
            }

            String value = environment.get(variableName);
            boolean sensitive = Output.isSensitiveName(variableName);

            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("NAME", variableName);
            fields.put("STATE", environment.isOverridden(variableName) ? STATE_OVERRIDE : STATE_SYSTEM);
            fields.put("SET", environment.isSet(variableName) ? YES : NO);
            fields.put("LENGTH", value == null ? EMPTY_LENGTH : String.valueOf(value.length()));
            fields.put("SENSITIVE", sensitive ? YES : NO);
            fields.put("VALUE", sensitive ? REDACTED_VALUE : String.valueOf(value));

            Output.printSection(SECTION_NAME, fields);

            return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + variableName + "] was inspected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while inspecting environment variable [" + variableName + "].", e);
        }
    }

    // VALIDATORS
    private static boolean validateVariableName(
        String variableName
    ) {
        try {
            if (variableName == null || variableName.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [variableName] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating input arguments.", e);
            return false;
        }
    }
}
