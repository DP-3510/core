package io.github.dp3510.core.interfaces.commands;
// java
// mvn
// own

/**
 * Marker sub-interface of {@link LxCommandInt} for commands that do not
 * read interactive input.
 *
 * <p>{@link LxCommandControllerInt#startCommand} uses this marker to allow
 * the command to run while another interactive command is active — the
 * single-active-interactive-command rule applies only to commands that do
 * NOT implement this interface.
 *
 * @since 1.5.0
 */
public interface LxNonInteractiveCommandInt extends LxCommandInt {

}
