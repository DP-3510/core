package io.github.dp3510.core.builders.env.modules;
// java
import java.util.Map;
// spring
// own
import io.github.dp3510.core.modules.ModuleBuildingModule;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class ModuleBuildingModuleBuilder implements LxBuildableInt<ModuleBuildingModule> {

    private final LxEnvironmentInt environment;

    public ModuleBuildingModuleBuilder() {
        this.environment = ModuleManager.getEnvironment();
    }

    public ModuleBuildingModuleBuilder(
        LxEnvironmentInt environment
    ) {
        this.environment = environment == null ? ModuleManager.getEnvironment() : environment;
    }

    private ModuleBuildingModule tryToBuild() {
        ProcessingResult<Boolean> isCustomResult = environment.parseBoolean("MODULE_BUILDING_IS_CUSTOM", true);

        if (!isCustomResult.getSuccess())
            return null;

        if (!isCustomResult.getData())
            return new ModuleBuildingModuleBuilder(EnvironmentModule.of(Map.of())).tryToBuild();

        ProcessingResult<Boolean> defaultPresetFallbackResult = environment.parseBoolean("CORE_DEFAULT_PRESET_FALLBACK", false);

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
            return new ModuleBuildingModuleBuilder(EnvironmentModule.of(Map.of())).build();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the MODULE_BUILDING_MODULE module.", e);
        }
    }
}
