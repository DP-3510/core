package io.github.dp3510.core.interfaces.terminal;

/**
 * Identity contract for a terminal input frontend (P2 terminal input
 * gate): a UI dock, an embedded terminal pane or any other surface that
 * submits synthetic input lines through
 * {@link LxTerminalInputGateInt}.
 *
 * <p>The frontend id is kebab-case (e.g. {@code "ui-designer-dock"}) and
 * is used for attribution/diagnostics only — the gate is a single shared
 * terminal lane, so any frontend may answer prompts and no ordering or
 * ownership is implied by the id. A {@code null} frontend (or one
 * returning a {@code null}/blank id) is normalized to
 * {@code "external"} by the gate implementation.</p>
 *
 * @since 2.1.0
 */
public interface LxTerminalFrontendInt {

    /**
     * @return stable frontend identity; kebab-case by convention
     *         (e.g. {@code "ui-designer-dock"}); {@code null} or blank
     *         degrades to {@code "external"}
     */
    public String getFrontendId();
}
