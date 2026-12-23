package io.github.dp3510.core.terminal;
// java
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;

/**
 * Caller-side control-plane command classification (lifecycle-hardening
 * c-03, PINNED): decides whether an invoked terminal command — or the
 * interactive input line feeding it — is control-plane work that must
 * stay admissible while the runtime is degraded (gc, stats, shutdown,
 * help). The classification is resolved by the CALLER against the
 * command's registered id — NEVER from command-supplied metadata, so a
 * consumer command cannot self-escalate and void admission.
 *
 * <p><b>Static core allowlist</b> (compile-time constant, no registry
 * lookup, no BC impact):
 * <ul>
 *   <li>{@code gc} ({@code GcCommand})</li>
 *   <li>every {@code *-stats} command — matched by the documented
 *       suffix rule {@link #STATS_SUFFIX} (covers
 *       {@code RuntimeResilienceStatsCommand} and every status/stats
 *       command placed by {@code CommandSetterModule}; {@code *-status}
 *       ids are deliberately NOT matched — the pinned rule is
 *       {@code *-stats} only)</li>
 *   <li>shutdown/stop commands: {@code stop}, {@code terminate}</li>
 *   <li>operator-recovery commands: {@code interrupt} (the only way to
 *       stop a runaway command during EMERGENCY), {@code clear}</li>
 *   <li>help/usage: {@code help}, {@code usage}</li>
 * </ul>
 *
 * <p><b>Embedder extension:</b> {@code RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS}
 * (comma-separated, default empty, resolved LIVE from
 * {@link RuntimeResilienceConfigurationsModule}) adds ids to the
 * allowlist. Malformed/empty segments are ignored and counted
 * ({@link #getUnknownExtraIdCount()}); an id that is not a valid
 * kebab-case command token is never admitted as control-plane.
 *
 * <p>L1/L2 commands are NEVER control-plane by default.
 *
 * @since 2.0.0
 */
public final class ControlPlaneCommandIds {

    // CONSTANTS
    private static final String STATS_SUFFIX = "-stats";

    // pinned core allowlist — exact ids as registered (bare kebab
    // names; the "$" prefix is stripped by TerminalModule's
    // normalizeCommandName before dispatch)
    private static final Set<String> CORE_CONTROL_PLANE_IDS = Set.of(
        "gc",
        "help",
        "usage",
        "stop",
        "terminate",
        "interrupt",
        "clear"
    );

    // kebab-case command token rule — mirrors TerminalModule's
    // COMMAND_NAME_PATTERN ([a-z0-9][a-z0-9-]*) so a malformed extra id
    // can never smuggle control-plane status
    private static final java.util.regex.Pattern COMMAND_TOKEN_PATTERN =
        java.util.regex.Pattern.compile("[a-z0-9][a-z0-9-]*");

    // VARIABLES — unknown-extra-id diagnostic counter (stats surface)
    private static final AtomicLong UNKNOWN_EXTRA_ID_COUNT = new AtomicLong(0L);

    private ControlPlaneCommandIds() {
    }

    /**
     * @return {@code true} when {@code commandName} is on the pinned
     *         core allowlist (exact id or the {@code *-stats} suffix
     *         rule); {@code null}/blank names are never control-plane
     */
    public static boolean isCoreControlPlane(
        String commandName
    ) {
        if (commandName == null)
            return false;

        String normalized = normalize(commandName);
        if (normalized.isEmpty())
            return false;

        return CORE_CONTROL_PLANE_IDS.contains(normalized)
            || normalized.endsWith(STATS_SUFFIX);
    }

    /**
     * Full classification: core allowlist PLUS the live
     * {@code RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS} knob.
     * Extra ids are normalized (trim, lowercase, optional leading
     * {@code $} stripped — same alias rule as command registration);
     * malformed segments are ignored and counted.
     *
     * @param commandName the normalized bare command id (may be
     *        {@code null})
     * @return {@code true} when the command is control-plane
     */
    public static boolean isControlPlane(
        String commandName
    ) {
        if (isCoreControlPlane(commandName))
            return true;

        String normalized = commandName == null ? "" : normalize(commandName);
        if (normalized.isEmpty())
            return false;

        String extraIds = resolveExtraCommandIds();
        if (extraIds == null || extraIds.isEmpty())
            return false;

        for (String rawId : extraIds.split(",")) {
            String extraId = normalize(rawId);

            if (extraId.isEmpty())
                continue;

            if (!COMMAND_TOKEN_PATTERN.matcher(extraId).matches()) {
                UNKNOWN_EXTRA_ID_COUNT.incrementAndGet();
                continue;
            }

            if (extraId.equals(normalized))
                return true;
        }

        return false;
    }

    /**
     * @return how many malformed
     *         {@code RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS}
     *         segments were ignored since JVM start (diagnostics)
     */
    public static long getUnknownExtraIdCount() {
        return UNKNOWN_EXTRA_ID_COUNT.get();
    }

    // resolves the comma-separated extra-id knob LIVE through the
    // latched configurations module (absent-module default = empty)
    private static String resolveExtraCommandIds() {
        try {
            RuntimeResilienceConfigurationsModule configurations =
                ModuleManager.getRuntimeResilienceConfigurations();

            return configurations == null
                ? ""
                : configurations.RUNTIME_RESILIENCE_CONTROL_PLANE_EXTRA_COMMAND_IDS;
        }
        catch (RuntimeException e) {
            // a broken configurations seam must not break dispatch —
            // the core allowlist still applies
            return "";
        }
    }

    // same normalization family as TerminalModule.normalizeCommandName:
    // trim, lowercase ROOT, one optional leading "$" alias
    private static String normalize(
        String commandName
    ) {
        String normalized = commandName.trim().toLowerCase(Locale.ROOT);

        if (normalized.startsWith("$")) {
            normalized = normalized.substring(1).trim();
        }

        return normalized;
    }
}
