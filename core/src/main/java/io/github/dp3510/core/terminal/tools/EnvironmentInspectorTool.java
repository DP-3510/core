package io.github.dp3510.core.terminal.tools;
// java
import java.util.Arrays;
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.Output.OutputStatus;
import io.github.dp3510.core.tools.SecretEnvKeys;
import io.github.dp3510.core.tools.SecretEnvProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class EnvironmentInspectorTool {

    // VARIABLES
    private static final String SECTION_NAME = "Environment variable";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";
    private static final String STATE_SECRET_ENV = "secret-env";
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
            boolean inSnapshot = environment.asMap().containsKey(variableName);

            // secret-zero s4: declared secret keys are excluded from the
            // system() snapshot; when absent there, consult the live
            // source and render a fully masked detail instead of MISSING.
            // The probed char[] is wiped immediately — the value is
            // never rendered.
            boolean liveSecret = false;
            if (!inSnapshot && SecretEnvKeys.DECLARED_SECRET_ENV_KEYS.contains(variableName)) {
                ProcessingResult<char[]> liveProbe = SecretEnvProbe.fetchCharArray(variableName);
                char[] liveData = liveProbe == null ? null : liveProbe.getData();
                try {
                    liveSecret = liveProbe != null
                        && liveProbe.getSuccess()
                        && liveData != null
                        && liveData.length > 0;
                }
                finally {
                    if (liveData != null)
                        Arrays.fill(liveData, '\0');
                }
            }

            if (!inSnapshot && !liveSecret) {
                Output.printSection(SECTION_NAME, OutputStatus.MISSING);
                return ProcessingResult.success(LogStatus.INFO, "Environment variable [" + variableName + "] is missing.", false);
            }

            String value = inSnapshot ? environment.get(variableName) : null;
            // declared secret keys are masked unconditionally — including
            // runtime overrides whose names might not match the
            // sensitive-name heuristic
            boolean sensitive = liveSecret
                || SecretEnvKeys.DECLARED_SECRET_ENV_KEYS.contains(variableName)
                || Output.isSensitiveName(variableName);

            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("NAME", variableName);
            fields.put("STATE", liveSecret
                ? STATE_SECRET_ENV
                : (environment.isOverridden(variableName) ? STATE_OVERRIDE : STATE_SYSTEM));
            fields.put("SET", liveSecret || environment.isSet(variableName) ? YES : NO);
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
