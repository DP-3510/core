package io.github.dp3510.core.interfaces.modules;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Module-rebuild contract: a consumer-side builder invoked by
 * {@code $ rb-modules} ({@code BuildModulesCommand}) AFTER the core
 * basic and additional module groups are rebuilt, so one command
 * rebuilds EVERYTHING from the current variables — core modules
 * plus every registered application configuration layer.
 *
 * <p>Consumers (L2 apps, SDKs) register ONE builder per rebuildable
 * configuration surface into {@code ModuleRebuildRegistry} under a
 * stable kebab-case key; the command iterates the registration-ordered
 * snapshot so every builder runs exactly once per invocation. The
 * contract is deliberately thin — no arguments, no shared context:
 * the builder resolves its own effective variables at invocation
 * time (including any application-owned overlay layers such as
 * {@code configs/*.conf}), exactly like a terminal command does.
 *
 * <p>RESULT DISCIPLINE — return a {@link ProcessingResult} whose
 * success flag is the builder's honest verdict. {@code $ rb-modules}
 * isolates failures: one builder throwing or returning an error NEVER
 * prevents the remaining builders from running; the command's
 * aggregate result reports every per-builder outcome. A builder that
 * cannot act reports an honest degraded result — never a fabricated
 * success.
 *
 * @since 2.0.0
 */
public interface LxModuleRebuildInt {

    /**
     * Rebuilds this consumer's module/configuration surface from the
     * current variables; invoked on the terminal dispatch lane after
     * the core module rebuild pass.
     *
     * @return the rebuild outcome; success=true only when the surface
     *         was honestly rebuilt (or there was nothing to rebuild)
     */
    public ProcessingResult<Boolean> rebuild();
}
