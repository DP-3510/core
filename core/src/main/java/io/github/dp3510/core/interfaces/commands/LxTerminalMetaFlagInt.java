package io.github.dp3510.core.interfaces.commands;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Terminal meta-flag contract: one class per command-line meta flag
 * ({@code -y}, {@code --help}, {@code --opt}, {@code --change-args},
 * and any upper-layer flags registered via
 * {@code LxTerminalInt.placeMetaFlag(LxTerminalMetaFlagInt)}).
 *
 * <p>Meta flags are stripped from the segment BEFORE argument validation
 * and never enter the invocation's argument map. The engine scans the
 * segment tokens left-to-right; on a token equal to one of
 * {@link #fetchMetaFlagTokens()} it consumes the flag plus its tail
 * arguments (when {@link #fetchMetaFlagTakesArguments()} is {@code true})
 * and calls {@link #apply(TerminalCommandInvocation, List,
 * TerminalMetaFlagContext)} with the invocation built so far. The returned
 * {@link TerminalMetaFlagOutcome} decides the flow: {@code CONTINUE}
 * keeps scanning, {@code SHOW_HELP} and {@code REJECT} short-circuit the
 * segment.
 *
 * <p>Implementations MUST be stateless-or-thread-safe and MUST NOT throw —
 * failures are reported through the returned {@link ProcessingResult}.
 * Keep flags dumb: all services (docs lookup, output, id allocation) are
 * supplied through {@link TerminalMetaFlagContext}.
 *
 * @since 2.0.0-beta
 */
public interface LxTerminalMetaFlagInt {

    /**
     * @return canonical token(s) this flag matches, e.g. {@code "-y"},
     *         {@code "--help"}, {@code "--change-args"}; the engine
     *         compares segment tokens for exact equality after
     *         normalization
     */
    public List<String> fetchMetaFlagTokens();

    /**
     * @return the flag's syntax form for help/docs rendering, e.g.
     *         {@code "-y"} (single-dash short) or {@code "--help"}
     *         (double-dash long); informational only
     */
    public String fetchMetaFlagSyntax();

    /**
     * @return one-line human-readable description of the flag's effect
     */
    public String fetchMetaFlagDescription();

    /**
     * @return {@code true} when the flag consumes the tokens that follow
     *         it as its arguments (e.g. {@code --change-args --arg value});
     *         those tokens are passed to {@link #apply} via
     *         {@code flagArguments} and never enter the command arg map
     */
    public boolean fetchMetaFlagTakesArguments();

    /**
     * Applies the flag to the pending invocation/approval flow.
     * Implementations wrap the body in try/catch per DP-3510 convention
     * and never throw.
     *
     * @param invocation the invocation built so far (immutable; the flag
     *        returns a possibly-patched copy via
     *        {@link TerminalMetaFlagOutcome#fetchPatchedInvocation()} when
     *        it needs to rewrite args or flags — e.g. {@code -y} sets
     *        {@code approved=true})
     * @param flagArguments the raw tokens consumed as this flag's own
     *        arguments (empty when {@link #fetchMetaFlagTakesArguments()}
     *        is {@code false}); never {@code null}
     * @param context services the flag may need (docs lookup via the
     *        terminal, output writer, invocation-id allocator); may carry
     *        {@code null} services — flags must tolerate absent services
     * @return {@link ProcessingResult} carrying a
     *         {@link TerminalMetaFlagOutcome} describing {@code CONTINUE}
     *         (flag consumed, proceed), {@code SHOW_HELP} (print docs,
     *         stop) or {@code REJECT} (bad usage, print error, stop)
     */
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context
    );
}
