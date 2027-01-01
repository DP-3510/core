package io.github.dp3510.core.config;
// java
import java.util.ArrayList;
import java.util.List;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.ModuleRebuildRegistry;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfSpecReloader — the UNIVERSAL config reload fan-out invoked
// by consumer reload paths (L1/L2 *ConfigurationsReloader commands
// and ModuleRebuildRegistry entries — universal-app-config plan
// S6): for EVERY DotConfSpec registered in DotConfSpecRegistry it
// resolves the two-layer .conf overlay fresh against the CURRENT
// registered variables and publishes the result through
// DotConfOverlay.publishResolvedOverlay (the ONLY swap point — $ var /
// $ var-get then show post-reload values with honest file/override/
// system origins), then drives the SAME consumer-rebuild path
// "$ rb-modules" uses: every LxModuleRebuildInt builder latched in
// the ModuleRebuildRegistry keyed module [module-rebuild] is invoked
// with per-builder failure isolation.
//
//   PER-SPEC INDEPENDENCE — a spec whose overlay fails to resolve
//   (duplicate key, malformed file, non-UTF8) keeps its previous
//   variables snapshot while the other specs still resolve and
//   publish; every outcome is reported, never a fabricated all-green.
//   The registered VARIABLES module itself is only ever swapped by
//   publishResolvedOverlay's identity guard — a foreign base can
//   never replace it.
//
//   ORDER — specs resolve in registration order, each against the
//   variables the previous publish produced (prefix namespaces are
//   disjoint by registry enforcement, so ordering cannot shadow a
//   key); module rebuilders run AFTER all publishes so builders read
//   the fully refreshed variables — the same ordering "$ rb-modules"
//   uses (core pass, then consumer builders).
//
//   EMPTY — no registered specs is an honest error, never a silent
//   success: the command exists universally but there is genuinely
//   nothing to reload.
public final class DotConfSpecReloader {

    private DotConfSpecReloader() { }

    // RELOAD-ALL — resolve+publish every registered spec's overlay,
    // then fan out to every registered module rebuild builder.
    // Returns the aggregate honest verdict plus a human-readable
    // per-layer detail string.
    public static ProcessingResult<String> reloadAll() {
        try {
            List<DotConfSpec> specs = DotConfSpecRegistry.snapshot();

            if (specs.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "No app .conf configuration specs are registered"
                        + " (DotConfSpecRegistry is empty) — there is"
                        + " nothing to reload.",
                    "no registered specs");

            LxVariablesInt base = ModuleManager.getVariables();
            if (base == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot reload the .conf configuration overlays: the"
                        + " VARIABLES module is not registered.",
                    "variables module absent");

            List<String> reloaded = new ArrayList<>();
            List<String> failures = new ArrayList<>();

            for (DotConfSpec spec : specs) {
                // fresh base per spec — a previous spec's publish is
                // visible to the next resolve, exactly like a
                // sequential hand reload would see it
                LxVariablesInt currentBase = ModuleManager.getVariables();
                if (currentBase == null)
                    currentBase = base;

                ProcessingResult<LxVariablesInt> resolved =
                    DotConfOverlay.resolveOverlay(currentBase, spec);

                if (resolved == null || !resolved.getSuccess()
                    || resolved.getData() == null) {
                    String detail = resolved != null
                        && resolved.getMessage() != null
                        ? resolved.getMessage()
                        : "unknown overlay failure";

                    failures.add(spec.appName() + " — " + detail);
                    continue;
                }

                DotConfOverlay.publishResolvedOverlay(
                    currentBase, resolved.getData());
                reloaded.add(spec.appName());
            }

            // module-rebuild fan-out — the SAME registry "$ rb-modules"
            // drives after its core pass; builders read the freshly
            // published variables. Per-builder isolation: one failure
            // never vetoes the others.
            ModuleRebuildRegistry rebuildRegistry =
                ModuleRebuildRegistry.resolve();
            List<ModuleRebuildRegistry.Entry> builders =
                rebuildRegistry == null
                    ? List.of() : rebuildRegistry.snapshot();

            for (ModuleRebuildRegistry.Entry entry : builders) {
                ProcessingResult<Boolean> builderResult =
                    invokeBuilder(entry);

                if (builderResult != null && builderResult.getSuccess()) {
                    reloaded.add("module-rebuild:" + entry.key());
                    continue;
                }

                String detail = builderResult != null
                    && builderResult.getMessage() != null
                    ? builderResult.getMessage()
                    : "the reloader returned no result";

                failures.add("module-rebuild:" + entry.key() + " — " + detail);
            }

            String detail = "overlay specs reloaded: "
                + (reloaded.isEmpty() ? "none" : String.join(", ", reloaded));

            if (!failures.isEmpty()) {
                StringBuilder failureDetail = new StringBuilder();
                for (String failure : failures)
                    failureDetail.append(failure).append("; ");

                return ProcessingResult.error(LogStatus.ERROR,
                    "The .conf configuration reload finished with failures ["
                        + failureDetail + "]; succeeded: " + detail,
                    detail);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The .conf configuration reload succeeded: " + detail + ".",
                detail);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while reloading the .conf configuration overlays.", e);
        }
    }

    // one registered reloader invocation, fully isolated — an
    // exception is an honest per-builder failure, never a reload
    // abort and never a veto over the remaining builders (same
    // discipline BuildModulesCommand applies to the same registry)
    private static ProcessingResult<Boolean> invokeBuilder(
        ModuleRebuildRegistry.Entry entry
    ) {
        try {
            ProcessingResult<Boolean> result = entry.builder().rebuild();

            if (result == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The module reloader returned no result.", false);

            return result;
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while running the module reloader ["
                    + entry.key() + "].", e);
        }
    }
}
