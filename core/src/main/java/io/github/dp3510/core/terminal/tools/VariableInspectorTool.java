package io.github.dp3510.core.terminal.tools;
// java
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.Output.OutputStatus;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.SecretVarProbe;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class VariableInspectorTool {

    // VARIABLES
    private static final String SECTION_NAME = "Variable";
    private static final String REDACTED_VALUE = "<redacted>";
    private static final String EMPTY_LENGTH = "-";
    private static final String STATE_OVERRIDE = "override";
    private static final String STATE_SYSTEM = "system";
    private static final String STATE_SECRET_VAR = "secret-var";
    private static final String STATE_FILE = "file";
    private static final String STATE_ARG = "arg";
    private static final String YES = "yes";
    private static final String NO = "no";

    // CONSTRUCTORS
    private VariableInspectorTool(

    ) {

    }

    // OTHER
    public static ProcessingResult<Boolean> printVariableDetail(
        String variableName
    ) {
        try {
            if (!validateVariableName(variableName))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            LxVariablesInt variables = ModuleManager.getVariables();
            if (variables == null) {
                ProcessingResult.error(LogStatus.ERROR, "The VARIABLES module is not registered.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot inspect variable [" + variableName + "].");
            }

            // the section name must stay free of the variable name because a
            // sensitive-looking name would redact the whole section
            boolean inSnapshot = variables.asMap().containsKey(variableName);

            // secret-zero s4: declared secret keys are excluded from the
            // system() snapshot; when absent there, consult the live
            // source and render a fully masked detail instead of MISSING.
            // The probed char[] is wiped immediately — the value is
            // never rendered.
            boolean liveSecret = false;
            if (!inSnapshot && SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(variableName)) {
                ProcessingResult<char[]> liveProbe = SecretVarProbe.fetchCharArray(variableName);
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
                Output.printSection(resolveSectionLayerId(), SECTION_NAME, OutputStatus.MISSING);
                return ProcessingResult.success(LogStatus.INFO, "Variable [" + variableName + "] is missing.", false);
            }

            String value = inSnapshot ? variables.get(variableName) : null;
            // declared secret keys are masked unconditionally — including
            // runtime overrides whose names might not match the
            // sensitive-name heuristic
            boolean sensitive = liveSecret
                || SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(variableName)
                || Output.isSensitiveName(variableName);

            // file-layer origin: keys supplied by the app's own
            // .conf/application.properties overlay (withFileLayer)
            // report "file" — a runtime edit via with()/withAll()
            // clears the mark and reports "override" instead.
            // arg-layer keys (CoreVarBootstrap --KEY=VALUE sources)
            // report "arg"; a null set (custom LxVariablesInt
            // implementations) means no layer tracking.
            Set<String> fileLayerKeys = variables.fetchFileLayerKeys();
            Set<String> argLayerKeys = variables.fetchArgLayerKeys();

            LinkedHashMap<String, String> fields = new LinkedHashMap<>();
            fields.put("NAME", variableName);
            fields.put("STATE", liveSecret
                ? STATE_SECRET_VAR
                : (argLayerKeys != null && argLayerKeys.contains(variableName)
                    ? STATE_ARG
                    : (fileLayerKeys != null && fileLayerKeys.contains(variableName)
                        ? STATE_FILE
                        : (variables.isOverridden(variableName) ? STATE_OVERRIDE : STATE_SYSTEM))));
            fields.put("SET", liveSecret || variables.isSet(variableName) ? YES : NO);
            fields.put("LENGTH", value == null ? EMPTY_LENGTH : String.valueOf(value.length()));
            fields.put("SENSITIVE", sensitive ? YES : NO);
            fields.put("VALUE", sensitive ? REDACTED_VALUE : String.valueOf(value));

            Output.printSection(resolveSectionLayerId(), SECTION_NAME, fields);

            return ProcessingResult.success(LogStatus.INFO, "Variable [" + variableName + "] was inspected.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while inspecting variable [" + variableName + "].", e);
        }
    }

    // the inspector is CORE-OWNED output regardless of which command
    // invoked it ($ var-get, $ var-set, an L2 caller): the section
    // title resolves this tool's own package layer ("core"), never the
    // caller's — a foreign caller cannot relabel core's detail block.
    // resolvePackageName (not resolveCommand) because this is a static
    // tool, not an LxCommandInt owner object.
    private static String resolveSectionLayerId() {
        try {
            return LayerOutput.resolvePackageName(
                VariableInspectorTool.class.getPackageName());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the inspector section layer.", e);
            return null;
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
