package io.github.dp3510.core.terminal.invocation;
// java
// mvn
// own

/**
 * Chain gate of one {@link TerminalCommandSegment}: declares how the
 * segment is dispatched relative to the previous segment's outcome in a
 * parsed {@link TerminalCommandChain}.
 *
 * <ul>
 *   <li>{@link #FIRST} — first segment of the chain; no preceding
 *       operator, always dispatched.</li>
 *   <li>{@link #ON_SUCCESS} — {@code &&} operator; dispatched only when
 *       the previous segment completed successfully (truthful
 *       {@code ProcessingResult<Boolean>} outcome).</li>
 *   <li>{@link #ALWAYS} — {@code &&*} operator; dispatched regardless of
 *       the previous segment's outcome (bash {@code ;} equivalent).</li>
 * </ul>
 *
 * @since 2.0.0-beta
 */
public enum ChainGate {

    // ENUM VALUES
    FIRST,
    ON_SUCCESS,
    ALWAYS
}
