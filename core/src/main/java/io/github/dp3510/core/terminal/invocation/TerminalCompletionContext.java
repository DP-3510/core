package io.github.dp3510.core.terminal.invocation;

/**
 * Completion context reported by a
 * {@code LxTerminalCompletionProviderInt}: which syntactic position of
 * the line being edited the TAB key is completing.
 *
 * <ul>
 *   <li>{@link #COMMAND_NAME} — the first token of the line (or the
 *       command-name position of the first segment); candidates are
 *       registered command names.</li>
 *   <li>{@link #CHAIN_COMMAND} — the command-name position of a segment
 *       following a {@code &&}/{@code &&*} chain operator; candidates
 *       are registered command names.</li>
 *   <li>{@link #ARGUMENT} — a token after a resolvable command name;
 *       candidates are that command's declared argument flags plus
 *       registered meta-flag tokens. Argument VALUES are never
 *       completed (line-editor.md A-editor-2).</li>
 *   <li>{@link #NONE} — unresolvable command name, no provider wired,
 *       or any other position with no meaningful candidates; always
 *       carries an empty candidate list.</li>
 * </ul>
 *
 * @since 2.0.0-beta
 */
public enum TerminalCompletionContext {
    COMMAND_NAME,
    ARGUMENT,
    CHAIN_COMMAND,
    NONE
}
