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
 * Immutable parsed logical command line: an ordered list of
 * {@link TerminalCommandSegment}s produced by the terminal engine's
 * parser from one input line containing {@code &&}/{@code &&*} chain
 * operators.
 *
 * <p>{@link #maskedLine()} re-renders the FULL logical line with every
 * segment's {@link TerminalCommandInvocation#fetchMaskedSegment()} joined
 * by its gate tokens — per-segment masking alone is insufficient because
 * a secret in a LATER segment would leak if only the first segment were
 * masked. This is the only form that may be persisted (session capture)
 * or echoed.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCommandChain {

    // VARIABLES
    private final List<TerminalCommandSegment> SEGMENTS;

    // CONSTRUCTORS
    public TerminalCommandChain(
        List<TerminalCommandSegment> segments
    ) {
        this.SEGMENTS = copySegments(segments);
    }

    // GETTERS
    /**
     * @return ordered, unmodifiable segment list; empty when the chain
     *         was constructed with a null/invalid segment list
     */
    public List<TerminalCommandSegment> fetchSegments() { return this.SEGMENTS; }

    // TOOLS
    /**
     * Re-renders the full logical line: each segment contributes its
     * {@link TerminalCommandInvocation#fetchMaskedSegment()} and each
     * non-first segment is preceded by its gate token — {@code " && "}
     * for {@link ChainGate#ON_SUCCESS}, {@code " &&* "} for
     * {@link ChainGate#ALWAYS}. A {@link ChainGate#FIRST} gate on a
     * non-first segment renders as a plain space separator (parser
     * invariant violation, tolerated).
     *
     * @return masked logical line; empty string for an empty chain
     */
    public String maskedLine() {
        StringBuilder line = new StringBuilder();

        for (int i = 0; i < this.SEGMENTS.size(); i++) {
            TerminalCommandSegment segment = this.SEGMENTS.get(i);
            if (segment == null)
                continue;

            if (i > 0)
                line.append(fetchGateToken(segment.fetchGate()));

            String maskedSegment = segment.fetchInvocation().fetchMaskedSegment();
            if (maskedSegment != null)
                line.append(maskedSegment);
        }

        return line.toString();
    }

    private static String fetchGateToken(
        ChainGate gate
    ) {
        if (gate == ChainGate.ON_SUCCESS)
            return " && ";

        if (gate == ChainGate.ALWAYS)
            return " &&* ";

        return " ";
    }

    private static List<TerminalCommandSegment> copySegments(
        List<TerminalCommandSegment> segments
    ) {
        try {
            if (segments == null)
                return Collections.emptyList();

            return Collections.unmodifiableList(new ArrayList<>(segments));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal command chain segments.", e);
            return Collections.emptyList();
        }
    }
}
