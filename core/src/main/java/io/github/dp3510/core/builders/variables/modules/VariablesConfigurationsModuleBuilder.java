package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.modules.VariablesConfigurationsModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// VariablesConfigurationsModuleBuilder — all-or-nothing var parsing
// of the VARIABLES_* knobs owned by VariablesConfigurationsModule
// (the variables/.conf machinery's own residency bounds). Same
// contract as every sibling *ConfigurationsModuleBuilder: a single
// bad value fails the whole build, absent vars yield the documented
// defaults, and "$ rb-modules" is the reload path (a failed rebuild
// is never placed, so the previous snapshot stays latched).
public class VariablesConfigurationsModuleBuilder implements LxBuildableInt<VariablesConfigurationsModule> {

    private final LxVariablesInt variables;

    // CONSTRUCTORS
    public VariablesConfigurationsModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public VariablesConfigurationsModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }

    // VALIDATORS
    private boolean validateInputArgs(
        int maxFileParsers,
        int maxDotConfSpecs,
        int maxScanDepth
    ) {
        // every knob is a residency bound — 0 or negative would make
        // the bound reject even the first legitimate registration
        if (maxFileParsers < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [VARIABLES_MAX_FILE_PARSERS] must be greater than or equal to [1].");
            return false;
        }

        if (maxDotConfSpecs < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [VARIABLES_MAX_DOTCONF_SPECS] must be greater than or equal to [1].");
            return false;
        }

        if (maxScanDepth < 1) {
            ProcessingResult.error(LogStatus.ERROR, "Variable [VARIABLES_MAX_SCAN_DEPTH] must be greater than or equal to [1].");
            return false;
        }

        return true;
    }

    // normalize VARIABLES_PRECEDENCE_ORDER: a comma-separated list
    // of var sources {args,file,env}, highest precedence first, no
    // duplicates — any non-empty subset is legal (CoreVarBootstrap
    // filters the chain to the ACTIVE sources at resolve time, same
    // as the canonical default). Returns the normalized lowercase
    // csv, or null on any malformed/unknown/duplicate token.
    private static String normalizePrecedenceOrder(
        String raw
    ) {
        if (raw == null || raw.isBlank())
            return null;

        Set<String> known = Set.of("args", "file", "env");
        Set<String> seen = new LinkedHashSet<>();
        StringBuilder normalized = new StringBuilder();

        for (String token : raw.split(",")) {
            String source = token.trim().toLowerCase(java.util.Locale.ROOT);

            if (source.isEmpty() || !known.contains(source) || !seen.add(source))
                return null;

            if (normalized.length() > 0)
                normalized.append(',');
            normalized.append(source);
        }

        return seen.isEmpty() ? null : normalized.toString();
    }

    // IMPL
    private VariablesConfigurationsModule tryToBuild() {
        // defaults reproduce the previously hardcoded constants:
        // VarFileParserRegistry.MAX_VAR_FILE_PARSERS (32),
        // DotConfSpecRegistry.MAX_DOTCONF_SPECS (8),
        // DotConfOverlay.MAX_SCAN_DEPTH (2)
        ProcessingResult<Integer> maxFileParsersResult = variables.parseInt("VARIABLES_MAX_FILE_PARSERS", 32);
        ProcessingResult<Integer> maxDotConfSpecsResult = variables.parseInt("VARIABLES_MAX_DOTCONF_SPECS", 8);
        ProcessingResult<Integer> maxScanDepthResult = variables.parseInt("VARIABLES_MAX_SCAN_DEPTH", 2);
        ProcessingResult<String> precedenceOrderResult = variables.parseString(
            "VARIABLES_PRECEDENCE_ORDER", VariablesConfigurationsModule.DEFAULT_PRECEDENCE_ORDER);

        if (!maxFileParsersResult.getSuccess() ||
            !maxDotConfSpecsResult.getSuccess() ||
            !maxScanDepthResult.getSuccess() ||
            !precedenceOrderResult.getSuccess()
        )
            return null;

        if (!validateInputArgs(
            maxFileParsersResult.getData(),
            maxDotConfSpecsResult.getData(),
            maxScanDepthResult.getData()
        ))
            return null;

        String normalizedOrder = normalizePrecedenceOrder(precedenceOrderResult.getData());
        if (normalizedOrder == null) {
            ProcessingResult.error(LogStatus.ERROR,
                "Variable [VARIABLES_PRECEDENCE_ORDER] must be a comma-separated"
                    + " list of the var sources [args,file,env], highest"
                    + " precedence first, without duplicates; got ["
                    + precedenceOrderResult.getData() + "].");
            return null;
        }

        return new VariablesConfigurationsModule(
            maxFileParsersResult.getData(),
            maxDotConfSpecsResult.getData(),
            maxScanDepthResult.getData(),
            normalizedOrder
        );
    }

    @Override
    public ProcessingResult<VariablesConfigurationsModule> build() {
        try {
            VariablesConfigurationsModule VARIABLES_CONFIGURATIONS_MODULE = tryToBuild();
            if (VARIABLES_CONFIGURATIONS_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the variables configurations module.");

            return ProcessingResult.success(LogStatus.INFO, "The variables configurations module was built successfully.", VARIABLES_CONFIGURATIONS_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the variables configurations module.", e);
        }
    }

    @Override
    public ProcessingResult<VariablesConfigurationsModule> buildDefaultPreset() {
        try {
            return new VariablesConfigurationsModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the variables configurations module.", e);
        }
    }
}
