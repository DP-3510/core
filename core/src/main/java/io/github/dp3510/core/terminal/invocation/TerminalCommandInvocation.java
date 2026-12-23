package io.github.dp3510.core.terminal.invocation;
// java
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable snapshot of one approved command dispatch: unique
 * {@code invocationId}, normalized bare {@code commandName}, ordered
 * raw {@code arguments} name→value map, {@code approved} flag, and the
 * source {@code rawSegment}/{@code maskedSegment} text.
 *
 * <p>Commands must treat the invocation as read-only: post-dispatch
 * mutation of parser state can never alter granted args (immutable
 * snapshot per protocol §3). {@code arguments} preserves declaration
 * encounter order via {@link LinkedHashMap} and is exposed as an
 * unmodifiable view.
 *
 * <p>{@code maskedSegment} carries the source segment with every
 * sensitive argument value replaced by a mask token; it is the only
 * form that may be persisted (session capture) or echoed. The
 * {@link #EMPTY} constant serves programmatic callers that dispatch a
 * command without a parsed terminal line.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCommandInvocation {

    // CONSTANTS
    /**
     * No-arg programmatic invocation: {@code invocationId} is
     * {@code "programmatic"}, {@code commandName} and both segment
     * texts are empty, {@code arguments} is empty and
     * {@code approved} is {@code false}. Used by
     * {@code LxCommandInt.execute()} and direct
     * {@code fetchCommand(...).execute(...)} callers.
     */
    public static final TerminalCommandInvocation EMPTY =
        new TerminalCommandInvocation(
            "programmatic",
            "",
            null,
            false,
            "",
            ""
        );

    // VARIABLES
    private final String INVOCATION_ID;
    private final String COMMAND_NAME;
    private final Map<String, String> ARGUMENTS;
    private final boolean APPROVED;
    private final String RAW_SEGMENT;
    private final String MASKED_SEGMENT;

    // CONSTRUCTORS
    public TerminalCommandInvocation(
        String invocationId,
        String commandName,
        Map<String, String> arguments,
        boolean approved,
        String rawSegment,
        String maskedSegment
    ) {
        this.INVOCATION_ID = invocationId;
        this.COMMAND_NAME = commandName;
        this.ARGUMENTS = copyArguments(arguments);
        this.APPROVED = approved;
        this.RAW_SEGMENT = rawSegment;
        this.MASKED_SEGMENT = maskedSegment;
    }

    /**
     * Convenience constructor for callers that have no masked variant:
     * {@code maskedSegment} defaults to {@code rawSegment}.
     */
    public TerminalCommandInvocation(
        String invocationId,
        String commandName,
        Map<String, String> arguments,
        boolean approved,
        String rawSegment
    ) {
        this(
            invocationId,
            commandName,
            arguments,
            approved,
            rawSegment,
            rawSegment
        );
    }

    // GETTERS
    /**
     * @return unique per-dispatch identifier — the
     *         {@code awaitCommandCompletion} key (NOT the command name);
     *         {@code "programmatic"} for {@link #EMPTY}
     */
    public String fetchInvocationId() { return this.INVOCATION_ID; }

    /**
     * @return normalized bare command name (lowercase kebab, no {@code $}
     *         prefix); empty for {@link #EMPTY}
     */
    public String fetchCommandName() { return this.COMMAND_NAME; }

    /**
     * @return ordered, unmodifiable name→raw-value snapshot; values are
     *         raw strings — the terminal never interprets them
     */
    public Map<String, String> fetchArguments() { return this.ARGUMENTS; }

    /**
     * @return {@code true} when the engine marked the invocation approved
     *         (after {@code -y}/prompt); carried for audit/future use —
     *         the approval gate itself is engine-side
     */
    public boolean fetchApproved() { return this.APPROVED; }

    /**
     * @return source segment text exactly as typed; may contain
     *         sensitive argument values — NEVER persist or echo this
     *         form, use {@link #fetchMaskedSegment()} instead
     */
    public String fetchRawSegment() { return this.RAW_SEGMENT; }

    /**
     * @return source segment with every sensitive argument value
     *         replaced by a mask token; safe for session capture and
     *         echo
     */
    public String fetchMaskedSegment() { return this.MASKED_SEGMENT; }

    // TOOLS
    private static Map<String, String> copyArguments(
        Map<String, String> arguments
    ) {
        try {
            if (arguments == null)
                return Collections.emptyMap();

            return Collections.unmodifiableMap(
                new LinkedHashMap<>(arguments)
            );
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal command invocation arguments.", e);
            return Collections.emptyMap();
        }
    }
}
