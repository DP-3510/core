package io.github.dp3510.core.terminal.engine;
// java
import java.util.concurrent.atomic.AtomicInteger;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Process-wide bound on concurrently running terminal-spawned threads
 * (conc-M5 / release-2.0.0 S1): every {@code TerminalChainExecutorModule
 * .execute()} chain thread and every
 * {@code TerminalCommandControllerModule.startCommand} command thread
 * must hold a permit for its whole lifetime. Before this gate the only
 * bound was the single interactive-input slot — scripted or pasted
 * input could spawn unbounded daemon threads.
 *
 * <p><b>Knob:</b> {@code TERMINAL_MAX_CONCURRENT_COMMANDS} (env,
 * default {@link #DEFAULT_MAX_CONCURRENT_COMMANDS}). The value is
 * resolved LIVE through {@link ModuleManager#getEnvironment()} at
 * every acquire, so an {@code env-edit} runtime reload takes effect
 * without a restart — same effective source the
 * {@code TerminalConfigurationsModuleBuilder} parses. (Deviation note:
 * the formal field on {@code TerminalConfigurationsModule} is owned by
 * the config wave; this resolver is the terminal-local equivalent and
 * can be superseded by it without behavior change.) Values {@code < 1}
 * or unparsable fall back to the default with a logged warning.
 *
 * <p><b>Overflow policy (declared):</b> FAIL-FAST — an acquire that
 * would exceed the cap returns {@code false} and the caller rejects
 * the dispatch with a clear error {@link ProcessingResult}; work is
 * never queued silently and no thread is created without a permit.
 * The counter is a plain {@link AtomicInteger} CAS loop — no locks,
 * no queue, O(1) acquire/release on the dispatch hot path.
 *
 * <p><b>Accounting note:</b> chain threads AND command threads share
 * the one counter — a running chain holds one permit for its lifetime
 * and each of its dispatched segment commands holds another while it
 * runs, so a saturated cap can transiently starve chain segments
 * (they fail their segment, never hang). Interactive commands count
 * too; the single interactive slot remains the stricter gate for
 * them.
 *
 * <p>This is a utility gate, NOT a {@code ModuleManager}-registered
 * module — it holds only the in-flight counter; the cap itself is
 * env-resolved per call.
 *
 * @since 2.0.0-beta
 */
public final class TerminalConcurrencyGateModule {

    // CONSTANTS
    /** Env knob name — TERMINAL_* family convention. */
    public static final String MAX_CONCURRENT_COMMANDS_ENV =
        "TERMINAL_MAX_CONCURRENT_COMMANDS";

    /** Safe default: far above any legitimate interactive+chain mix,
     *  far below thread-exhaustion territory. */
    public static final int DEFAULT_MAX_CONCURRENT_COMMANDS = 32;

    // VARIABLES
    private static final AtomicInteger IN_FLIGHT = new AtomicInteger();

    // CONSTRUCTORS
    private TerminalConcurrencyGateModule() {

    }

    // ACQUIRE / RELEASE
    /**
     * Attempts to reserve one dispatch permit.
     *
     * @return {@code true} when a permit was acquired (caller MUST
     *         {@link #releaseCommandPermit()} exactly once when the
     *         spawned thread finishes); {@code false} when the cap is
     *         saturated — fail-fast rejection, nothing was consumed
     */
    public static boolean tryAcquireCommandPermit() {
        int maxConcurrent = resolveMaxConcurrentCommands();

        while (true) {
            int current = IN_FLIGHT.get();
            if (current >= maxConcurrent)
                return false;

            if (IN_FLIGHT.compareAndSet(current, current + 1))
                return true;
        }
    }

    /**
     * Returns one permit. Defensive floor at zero: an unbalanced
     * release (a bug) degrades to a no-op instead of corrupting the
     * counter negative.
     */
    public static void releaseCommandPermit() {
        // CAS loop mirroring tryAcquireCommandPermit (no lambdas —
        // DP-3510 style): an unbalanced release (a bug) degrades to a
        // no-op instead of driving the counter negative
        while (true) {
            int current = IN_FLIGHT.get();
            if (current <= 0)
                return;

            if (IN_FLIGHT.compareAndSet(current, current - 1))
                return;
        }
    }

    /**
     * @return permits currently held (observability/tests)
     */
    public static int fetchInFlightCommandCount() {
        return IN_FLIGHT.get();
    }

    // KNOB RESOLUTION (live env read — reload picks up env-edit)
    /**
     * @return the effective {@code TERMINAL_MAX_CONCURRENT_COMMANDS}
     *         value: the live environment parse when it yields
     *         {@code >= 1}, else {@link #DEFAULT_MAX_CONCURRENT_COMMANDS}
     */
    public static int resolveMaxConcurrentCommands() {
        try {
            LxEnvironmentInt environment = ModuleManager.getEnvironment();

            if (environment != null) {
                ProcessingResult<Integer> parsed = environment.parseInt(
                    MAX_CONCURRENT_COMMANDS_ENV,
                    DEFAULT_MAX_CONCURRENT_COMMANDS);

                if (parsed != null
                    && Boolean.TRUE.equals(parsed.getSuccess())
                    && parsed.getData() != null
                    && parsed.getData() >= 1)
                    return parsed.getData();

                if (parsed != null)
                    ProcessingResult.error(LogStatus.WARNING,
                        "Variable [" + MAX_CONCURRENT_COMMANDS_ENV
                            + "] is set but not a positive integer; the"
                            + " default [" + DEFAULT_MAX_CONCURRENT_COMMANDS
                            + "] is used instead.");
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving " + MAX_CONCURRENT_COMMANDS_ENV
                    + "; falling back to the default ["
                    + DEFAULT_MAX_CONCURRENT_COMMANDS + "].", e);
        }

        return DEFAULT_MAX_CONCURRENT_COMMANDS;
    }
}
