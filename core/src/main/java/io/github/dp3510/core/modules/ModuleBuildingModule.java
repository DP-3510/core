package io.github.dp3510.core.modules;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.configuration.LxConfigurableInt;

// module-building config module (audit B6a) — process-wide settings for the
// ModuleBuilderControllerModule build orchestration, built once at bootstrap
// from the CORE_DEFAULT_PRESET_FALLBACK variable. When a module builder fails,
// the controller may place the module's default preset instead of failing the
// whole group; the effective value is parsed once here so it is visible to
// stats commands and consumers through ModuleManager instead of an ad-hoc
// call-site var read. An absent module reproduces the previous hardcoded
// default (fallback disabled) exactly.
public class ModuleBuildingModule implements LxConfigurableInt {

    public final boolean CORE_DEFAULT_PRESET_FALLBACK;   // failed module builds may fall back to the default preset, default false

    public final boolean ARE_SET;

    public ModuleBuildingModule() {
        this.CORE_DEFAULT_PRESET_FALLBACK = false;

        this.ARE_SET = false;
    }

    public ModuleBuildingModule(
        boolean CORE_DEFAULT_PRESET_FALLBACK
    ) {
        this.CORE_DEFAULT_PRESET_FALLBACK = CORE_DEFAULT_PRESET_FALLBACK;

        this.ARE_SET = true;
    }
}
