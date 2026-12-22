package io.github.dp3510.core.terminal.invocation;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable provider result for one TAB-completion query: the
 * {@link TerminalCompletionContext} plus an ordered, bounded,
 * unmodifiable candidate list (never {@code null} — absent or failed
 * lookups resolve to {@link TerminalCompletionContext#NONE} with an
 * empty list).
 *
 * <p>The candidate bound is enforced provider-side
 * ({@code TERMINAL_COMPLETION_MAX_CANDIDATES}, default 64); the row
 * cap ({@code TERMINAL_COMPLETION_MAX_ROWS}, default 8) is enforced by
 * the editor at render time.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCompletionResult {

    // VARIABLES
    private final TerminalCompletionContext CONTEXT;
    private final List<TerminalCompletionCandidate> CANDIDATES;

    // CONSTRUCTORS
    public TerminalCompletionResult(
        TerminalCompletionContext context,
        List<TerminalCompletionCandidate> candidates
    ) {
        this.CONTEXT = context != null ? context : TerminalCompletionContext.NONE;
        this.CANDIDATES = copyCandidates(candidates);

        if (context == null)
            ProcessingResult.error(LogStatus.ERROR,
                "Terminal completion context is null; using NONE.");
    }

    // FACTORIES
    /**
     * @return empty {@link TerminalCompletionContext#NONE} result —
     *         the canonical "no completion" answer
     */
    public static TerminalCompletionResult none(
    ) {
        return new TerminalCompletionResult(TerminalCompletionContext.NONE, null);
    }

    /**
     * @param context the completion context; {@code null} resolves to
     *        {@link TerminalCompletionContext#NONE}
     * @param candidates ordered candidates; {@code null} resolves to an
     *        empty list
     * @return immutable result
     */
    public static TerminalCompletionResult of(
        TerminalCompletionContext context,
        List<TerminalCompletionCandidate> candidates
    ) {
        return new TerminalCompletionResult(context, candidates);
    }

    // GETTERS
    /**
     * @return the completion context (never {@code null})
     */
    public TerminalCompletionContext fetchContext() { return this.CONTEXT; }

    /**
     * @return ordered candidates as an unmodifiable view (never
     *         {@code null})
     */
    public List<TerminalCompletionCandidate> fetchCandidates() { return this.CANDIDATES; }

    // TOOLS
    private static List<TerminalCompletionCandidate> copyCandidates(
        List<TerminalCompletionCandidate> candidates
    ) {
        try {
            if (candidates == null)
                return Collections.emptyList();

            List<TerminalCompletionCandidate> copy = new ArrayList<>(candidates.size());
            for (TerminalCompletionCandidate candidate : candidates) {
                if (candidate != null)
                    copy.add(candidate);
            }

            return Collections.unmodifiableList(copy);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal completion candidates.", e);
            return Collections.emptyList();
        }
    }
}
