package io.github.dp3510.core.config;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

// DotConfTestSpec — the shared hermetic DotConfSpec fixture for the
// core .conf tests: a lab-shaped manifest (the uniqueness partition
// is generic; the fixture just needs disjoint prefixes plus the
// exception denylist) with TEST-ONLY sysprop names so nothing can
// collide with a real app's seams. Sysprop values are pinned per
// test through @TempDir — no real filesystem roots, no real env.
final class DotConfTestSpec {

    static final DotConfSpec SPEC = spec();

    private DotConfTestSpec() { }

    private static DotConfSpec spec() {
        Map<String, Set<String>> manifest = new LinkedHashMap<>();
        manifest.put("core.conf", Set.of("CORE_"));
        manifest.put("gpu-sdk.conf", Set.of("GPU_SDK_"));
        manifest.put("ui-component-lab.conf", Set.of("UI_LAB_"));
        manifest.put("ui-sdk.conf", Set.of("UI_SDK_"));

        return new DotConfSpec(
            "ui-sdk-test",
            "ui.sdk.test.config.dir",
            "ui.sdk.test.config.overlay",
            "config-overlay",
            manifest,
            Set.of(
                "UI_LAB_STORE_DIR",
                "UI_LAB_LOG_KEEP_RUNS",
                "UI_LAB_LOG_SWEEP_DRY_RUN",
                "UI_LAB_LOG_SWEEP_SELFTEST"),
            "$ test-config-set",
            "$ test-reload-all-config");
    }
}
