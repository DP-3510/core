package io.github.dp3510.core.interfaces.terminal;

/**
 * Observer contract for the terminal session output tap
 * ({@code TerminalSessionTapModule}): receives a byte-exact copy of every
 * chunk the interactive terminal session writes to the console sink —
 * prompt, typed echo, command output, approval prompts, ANSI editor
 * redraws and {@code System.err} content.
 *
 * <p><b>Callback threading contract.</b> {@link #onTerminalOutput} runs on
 * the tap's dedicated dispatcher thread, never under a console or logging
 * lock. Implementations MUST NOT:</p>
 * <ul>
 *   <li>print to {@code System.out}/{@code System.err} — the tap wraps
 *   those streams and a printing observer would feed its own output back
 *   into the tap (infinite recursion through the dispatcher);</li>
 *   <li>construct {@code ProcessingResult} objects — result construction
 *   logs through {@code LogOutputModule} which writes to the tapped
 *   streams;</li>
 *   <li>block — the dispatcher is single-threaded and a stalled observer
 *   stalls delivery to every other observer.</li>
 * </ul>
 *
 * <p>Exceptions thrown by an observer are swallowed by the tap (reported
 * once per observer through the stream-failure channel); they never break
 * terminal output. To feed a UI frontend, enqueue the event onto the
 * consumer's own lane and return immediately.</p>
 */
public interface LxTerminalOutputObserverInt {

    /**
     * @return stable non-blank observer identity; used for duplicate
     *         registration rejection, failure reporting and unregistration
     */
    String getObserverId();

    /**
     * Called once per tapped output chunk, in tap sequence order per
     * stream.
     *
     * @param event immutable tapped chunk — see {@link TerminalOutputEvent}
     *              for the byte-exactness and gap-reporting contract
     */
    void onTerminalOutput(
        TerminalOutputEvent event
    );

    /**
     * Called on the dispatcher thread after the bounded tap queue had to
     * drop the oldest chunks to make room for new ones. Consecutive drops
     * may coalesce into a single notification.
     *
     * @param droppedChunks cumulative number of chunks dropped by the tap
     *                      (not reset on reinstall) — always {@code >= 1}
     */
    default void onTerminalOutputOverflow(
        long droppedChunks
    ) {
        // default no-op: observers that do not track gaps need not implement
    }
}
