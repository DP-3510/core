package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.Map;
// spring
// own
import io.github.dp3510.core.modules.ModuleBuildingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ModuleBuildingModuleBuilder implements LxBuildableInt<ModuleBuildingModule> {

    private final LxVariablesInt variables;

    public ModuleBuildingModuleBuilder() {
        this.variables = ModuleManager.getVariables();
    }

    public ModuleBuildingModuleBuilder(
        LxVariablesInt variables
    ) {
        this.variables = variables == null ? ModuleManager.getVariables() : variables;
    }

    private ModuleBuildingModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = variables.parseBoolean("MODULE_BUILDING_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new ModuleBuildingModuleBuilder(VariablesModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> defaultPresetFallbackResult = variables.parseBoolean("CORE_DEFAULT_PRESET_FALLBACK", false);

        if (!defaultPresetFallbackResult.getSuccess())
            return null;

        return new ModuleBuildingModule(defaultPresetFallbackResult.getData());
    }

    @Override
    public ProcessingResult<ModuleBuildingModule> build() {
        try {
            ModuleBuildingModule MODULE_BUILDING_MODULE = tryToBuild();

            if (MODULE_BUILDING_MODULE == null)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build the MODULE_BUILDING_MODULE module.");

            return ProcessingResult.success(LogStatus.INFO, "The MODULE_BUILDING_MODULE module was built successfully.", MODULE_BUILDING_MODULE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the MODULE_BUILDING_MODULE module.", e);
        }
    }

    @Override
    public ProcessingResult<ModuleBuildingModule> buildDefaultPreset() {
        try {
            return new ModuleBuildingModuleBuilder(VariablesModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the MODULE_BUILDING_MODULE module.", e);
        }
    }
}
