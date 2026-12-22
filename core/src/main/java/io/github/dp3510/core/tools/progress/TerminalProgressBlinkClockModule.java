package io.github.dp3510.core.tools.progress;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ProgressModule;
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Process-wide shared blink clock for terminal progress sessions.
 *
 * Replaces the former per-session daemon blink threads
 * ("terminal-progress-blink-" + sessionId) with a single ticker that flips
 * one volatile phase and broadcasts it to every live subscriber, so nested
 * progress bars blink in phase.
 *
 * Threading invariants:
 * - SUBSCRIBERS is guarded by SUBSCRIBER_LOCK; the ticker never calls
 *   subscribers while holding that monitor (snapshot iteration only), so a
 *   subscriber callback may safely call back into progress rendering.
 * - The blink phase is a single volatile boolean written by exactly one
 *   ticker thread and read by every session's frame build — race-free by
 *   construction.
 * - The ticker thread is a daemon named "terminal-progress-blink-clock";
 *   it starts lazily on the first subscribe and exits when the last
 *   subscriber is removed; the next subscribe restarts it (epoch guard
 *   prevents double-start/double-exit races).
 * - Dead sessions are reaped every tick via
 *   {@link BlinkSubscriber#isBlinkSubscriberAlive()}; unsubscribe() is the
 *   primary removal path and is idempotent.
 */
final class TerminalProgressBlinkClockModule {

    // VARIABLES
    private static final long BLINK_PERIOD_MILLIS = 500;
    private static final TerminalProgressBlinkClockModule SHARED = new TerminalProgressBlinkClockModule();

    private final Object SUBSCRIBER_LOCK;
    private final Map<String, BlinkSubscriber> SUBSCRIBERS;

    // single-writer volatile phase: flipped only by the ticker thread,
    // sampled by every session's buildFooterLine
    private volatile boolean phase;
    private boolean tickerStarted;
    private long tickerEpoch;

    // INTERFACES
    interface BlinkSubscriber {
        /**
         * Called once per tick after the shared phase has flipped. The
         * argument is the new phase value; subscribers that build frames
         * lazily may also read {@link #fetchPhase()} directly.
         */
        void onBlinkTick(boolean frontierCellFilled);

        /**
         * Returns false when the session is final or its renderer is dead;
         * the clock removes such subscribers on the next tick.
         */
        boolean isBlinkSubscriberAlive();
    }

    // CONSTRUCTORS
    private TerminalProgressBlinkClockModule() {
        this.SUBSCRIBER_LOCK = new Object();
        this.SUBSCRIBERS = new LinkedHashMap<String, BlinkSubscriber>();
        this.phase = false;
        this.tickerStarted = false;
        this.tickerEpoch = 0;
    }

    // GETTERS
    static TerminalProgressBlinkClockModule shared() {
        return SHARED;
    }

    /**
     * Returns the current shared blink phase. Every session samples the
     * same value, so all frontier cells in a composite footer block flip
     * together.
     */
    boolean fetchPhase() {
        return this.phase;
    }

    // IMPL
    /**
     * Registers a session for blink ticks, starting the shared ticker
     * lazily. Re-subscribing an existing session id replaces the previous
     * subscriber. Never throws: a failed subscribe leaves the session
     * rendering without blink, matching the previous per-session behavior.
     */
    void subscribe(
        String sessionId,
        BlinkSubscriber subscriber
    ) {
        try {
            synchronized (this.SUBSCRIBER_LOCK) {
                this.SUBSCRIBERS.put(sessionId, subscriber);

                if (!this.tickerStarted) {
                    this.tickerStarted = true;
                    this.tickerEpoch++;
                    final long epochSnapshot = this.tickerEpoch;

                    Thread tickerThread = new Thread(new Runnable() {
                        @Override
                        public void run() {
                            driveTickerLoop(epochSnapshot);
                        }
                    });
                    tickerThread.setName("terminal-progress-blink-clock");
                    tickerThread.setDaemon(true);
                    tickerThread.start();
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while subscribing a terminal progress session to the shared blink clock.", e);
        }
    }

    /**
     * Removes a session from the blink clock. Idempotent; safe to call for
     * sessions that were never subscribed.
     */
    void unsubscribe(
        String sessionId
    ) {
        try {
            synchronized (this.SUBSCRIBER_LOCK) {
                this.SUBSCRIBERS.remove(sessionId);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unsubscribing a terminal progress session from the shared blink clock.", e);
        }
    }

    // TOOLS
    // progress-module env wiring: the blink period is resolved lazily
    // from the latched ProgressModule (TERMINAL_PROGRESS_BLINK_PERIOD_MS)
    // on every tick so env/module changes are honored without a restart;
    // an absent module reproduces the built-in default
    private static long resolveBlinkPeriodMillis() {
        try {
            ProgressModule progressModule = ModuleManager.getModule(ProgressModule.class);

            if (progressModule != null && progressModule.TERMINAL_PROGRESS_BLINK_PERIOD_MS > 0)
                return progressModule.TERMINAL_PROGRESS_BLINK_PERIOD_MS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the terminal progress blink period.", e);
        }

        return BLINK_PERIOD_MILLIS;
    }

    private void driveTickerLoop(
        long epochSnapshot
    ) {
        try {
            while (true) {
                synchronized (this.SUBSCRIBER_LOCK) {
                    // a newer subscribe() bumped the epoch: that call already
                    // started a fresh ticker, so this loop must exit
                    if (epochSnapshot != this.tickerEpoch)
                        return;

                    // exit when the last subscriber is gone; the next
                    // subscribe() observes tickerStarted == false and
                    // restarts the ticker
                    if (this.SUBSCRIBERS.isEmpty()) {
                        this.tickerStarted = false;
                        return;
                    }
                }

                try {
                    Thread.sleep(resolveBlinkPeriodMillis());
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }

                // flip the shared phase once per tick; every session reads
                // the same value when it builds its next frame
                this.phase = !this.phase;
                boolean tickPhase = this.phase;

                // snapshot iteration without holding SUBSCRIBER_LOCK: a
                // subscriber callback may call back into progress rendering
                // and must never block on the clock monitor
                List<Map.Entry<String, BlinkSubscriber>> snapshot = null;
                synchronized (this.SUBSCRIBER_LOCK) {
                    if (epochSnapshot != this.tickerEpoch)
                        return;

                    snapshot = new ArrayList<Map.Entry<String, BlinkSubscriber>>(this.SUBSCRIBERS.entrySet());
                }

                List<String> deadSessionIds = new ArrayList<String>();
                List<BlinkSubscriber> deadSubscribers = new ArrayList<BlinkSubscriber>();

                for (Map.Entry<String, BlinkSubscriber> entry : snapshot) {
                    BlinkSubscriber subscriber = entry.getValue();

                    try {
                        if (!subscriber.isBlinkSubscriberAlive()) {
                            deadSessionIds.add(entry.getKey());
                            deadSubscribers.add(subscriber);
                        }
                        else {
                            subscriber.onBlinkTick(tickPhase);
                        }
                    }
                    catch (Throwable t) {
                        // a broken subscriber must not kill the shared ticker;
                        // remove it so it cannot leak or spam every tick
                        ProcessingResult.error(LogStatus.EXCEPTION, "Exception while dispatching a terminal progress blink tick.", t);
                        deadSessionIds.add(entry.getKey());
                        deadSubscribers.add(subscriber);
                    }
                }

                if (!deadSessionIds.isEmpty()) {
                    synchronized (this.SUBSCRIBER_LOCK) {
                        // value-conditional removal: only drop the exact
                        // subscriber instance observed dead, so a session id
                        // that was unsubscribed and re-subscribed within the
                        // same tick keeps its new subscriber
                        for (int i = 0; i < deadSessionIds.size(); i++)
                            this.SUBSCRIBERS.remove(deadSessionIds.get(i), deadSubscribers.get(i));
                    }
                }
            }
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while driving the shared terminal progress blink clock.", t);
        }
        finally {
            // never leave tickerStarted stuck true after an unexpected exit;
            // epoch guard makes a concurrent restart safe either way
            synchronized (this.SUBSCRIBER_LOCK) {
                if (this.tickerEpoch == epochSnapshot)
                    this.tickerStarted = false;
            }
        }
    }
}
