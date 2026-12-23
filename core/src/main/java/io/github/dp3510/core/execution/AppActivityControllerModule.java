package io.github.dp3510.core.execution;
// java
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityInt;
import io.github.dp3510.core.interfaces.lifecycle.LxAppActivityListenerInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStartableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.MainModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// IS_APP_ACTIVE propagation layer — the MainModule.IS_APP_ACTIVE flag remains
// the single source of truth; this module adds the listener subscription
// registry and two notification paths: the prompt synchronous notify on the
// request* command path and the daemon app-activity-watchdog poll that catches
// direct flag writes by legacy/consumer code
// lifecycle-hardening b-03: implements LxTeardownInt so the shutdown
// teardown walk stops the app-activity watchdog and releases listener
// registrations on NON-exiting shutdowns. teardownOrder +5 places the
// stop AFTER ExecutionManagerModule (-1) so the manager's unsubscribe
// lands while the subscription map is still live.
public class AppActivityControllerModule implements LxAppActivityInt, LxStartableInt, LxStoppableInt, LxTeardownInt {

    // VARIABLES
    public static final long DEFAULT_WATCH_INTERVAL_MILLIS = 250;
    public static final String WATCHDOG_THREAD_NAME = "app-activity-watchdog";

    private static final String ACTIVATION_REASON = "app-activated";
    private static final String DEACTIVATION_REASON = "app-deactivated";
    private static final String WATCHDOG_REASON = "app-activity-watchdog";

    private static final AtomicLong SUBSCRIPTION_ID_COUNTER = new AtomicLong(0);

    private final ConcurrentHashMap<String, ListenerEntry> LISTENERS;
    private final long WATCH_INTERVAL_MILLIS;
    private final Object WATCHDOG_LOCK;
    private final Object NOTIFICATION_LOCK;

    private volatile Thread watchdogThread;
    private volatile boolean watchdogRunning;
    private volatile boolean watchdogLastKnownActive;
    private volatile boolean notificationStateValid;
    private volatile boolean lastNotifiedActive;

    // CONSTRUCTORS
    public AppActivityControllerModule() {
        this(DEFAULT_WATCH_INTERVAL_MILLIS);
    }

    public AppActivityControllerModule(
        long watchIntervalMillis
    ) {
        this.LISTENERS = new ConcurrentHashMap<>();
        this.WATCH_INTERVAL_MILLIS = watchIntervalMillis > 0 ? watchIntervalMillis : DEFAULT_WATCH_INTERVAL_MILLIS;
        this.WATCHDOG_LOCK = new Object();
        this.NOTIFICATION_LOCK = new Object();

        this.watchdogThread = null;
        this.watchdogRunning = false;
        this.watchdogLastKnownActive = false;
        this.notificationStateValid = false;
        this.lastNotifiedActive = false;
    }

    // GETTERS & SETTERS
    public long getWatchIntervalMillis() { return this.WATCH_INTERVAL_MILLIS; }
    public boolean isWatchdogRunning() { return this.watchdogRunning; }

    // VALIDATORS
    private boolean validateListener(
        LxAppActivityListenerInt listener
    ) {
        try {
            if (listener == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [listener] is null.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating the app-activity listener.", e);
            return false;
        }
    }

    private boolean validateSubscriptionId(
        String subscriptionId
    ) {
        try {
            if (subscriptionId == null || subscriptionId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [subscription id] is null or empty.");
                return false;
            }

            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating the app-activity subscription id.", e);
            return false;
        }
    }

    // LxAppActivityInt
    @Override
    public boolean isAppActive() {
        try {
            MainModule mainModule = ModuleManager.getMainModule();

            return mainModule != null && mainModule.IS_APP_ACTIVE;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading the app activity flag.", e);
            return false;
        }
    }

    @Override
    public ProcessingResult<String> subscribe(
        LxAppActivityListenerInt listener
    ) {
        try {
            if (!validateListener(listener))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            String subscriptionId = nextSubscriptionId();
            this.LISTENERS.put(subscriptionId, new ListenerEntry(listener));

            return ProcessingResult.success(LogStatus.INFO, "The app-activity listener [" + subscriptionId + "] was subscribed.", subscriptionId);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while subscribing an app-activity listener.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> unsubscribe(
        String subscriptionId
    ) {
        try {
            if (!validateSubscriptionId(subscriptionId))
                return ProcessingResult.error(LogStatus.ERROR, "Wrong input args.");

            ListenerEntry removedEntry = this.LISTENERS.remove(subscriptionId);

            if (removedEntry == null)
                return ProcessingResult.error(LogStatus.WARNING, "The app-activity subscription [" + subscriptionId + "] was not found.", false);

            return ProcessingResult.success(LogStatus.INFO, "The app-activity subscription [" + subscriptionId + "] was removed.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while unsubscribing an app-activity listener.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> requestDeactivation(
        String reason
    ) {
        try {
            return changeAppActivity(false, reason);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting app deactivation.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> requestActivation() {
        try {
            return changeAppActivity(true, ACTIVATION_REASON);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while requesting app activation.", e);
        }
    }

    // LxStartableInt / LxStoppableInt
    @Override
    public ProcessingResult<Boolean> start() {
        try {
            synchronized (WATCHDOG_LOCK) {
                if (this.watchdogRunning)
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot start the app-activity watchdog because it is already running.");

                this.watchdogLastKnownActive = isAppActive();

                Thread watchdog = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        watchdogLoop();
                    }
                });
                watchdog.setName(WATCHDOG_THREAD_NAME);
                watchdog.setDaemon(true);

                this.watchdogThread = watchdog;
                this.watchdogRunning = true;
                watchdog.start();
            }

            return ProcessingResult.success(LogStatus.MESSAGE, "The app-activity watchdog was started; watch interval [" + this.WATCH_INTERVAL_MILLIS + "] ms.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while starting the app-activity watchdog.", e);
        }
    }

    @Override
    public ProcessingResult<Boolean> stop() {
        try {
            Thread watchdogSnapshot = null;

            synchronized (WATCHDOG_LOCK) {
                // lifecycle-hardening b-03: already-stopped is a clean
                // no-op under the re-entrant LxTeardownInt contract —
                // the walk may invoke stop() after an explicit step
                // already ran it, and a never-started watchdog simply
                // yields a null snapshot
                if (this.watchdogRunning) {
                    this.watchdogRunning = false;
                    watchdogSnapshot = this.watchdogThread;
                    this.watchdogThread = null;
                }
            }

            if (watchdogSnapshot != null) {
                watchdogSnapshot.interrupt();

                // bounded join: the watchdog sleeps in
                // WATCH_INTERVAL_MILLIS slices and exits on interrupt;
                // 2x the configured interval + slack, never an
                // unbounded wait (LxTeardownInt contract)
                try {
                    watchdogSnapshot.join(Math.max(1000L, this.WATCH_INTERVAL_MILLIS * 2L + 500L));
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }

            // lifecycle-hardening b-03: release listener registrations
            // deterministically on EVERY call — the execution manager
            // unsubscribes itself earlier in the walk (teardownOrder
            // -1 < +5); any remaining consumer listeners are dead
            // weight on a non-exiting shutdown, and a repeated clear
            // is a harmless no-op
            this.LISTENERS.clear();

            return ProcessingResult.success(LogStatus.MESSAGE, "The app-activity watchdog was stopped.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while stopping the app-activity watchdog.", e);
        }
    }

    // lifecycle-hardening b-03 — teardown ownership: app-activity is
    // core infrastructure; teardownOrder +5 runs the watchdog/listener
    // release AFTER ExecutionManagerModule (-1, whose unsubscribe must
    // land on a live subscription map) and BEFORE the progress/terminal
    // surfaces
    @Override
    public TeardownOwnership teardownOwnership() {
        return TeardownOwnership.CORE_INFRA;
    }

    @Override
    public int teardownOrder() {
        return 5;
    }

    // OTHER
    private ProcessingResult<Boolean> changeAppActivity(
        boolean active,
        String reason
    ) {
        MainModule mainModule = ModuleManager.getMainModule();

        if (mainModule == null)
            return ProcessingResult.error(LogStatus.ERROR, "Cannot change the app activity because the MAIN_MODULE module is not registered.");

        boolean previousActive = mainModule.IS_APP_ACTIVE;
        mainModule.IS_APP_ACTIVE = active;

        String effectiveReason = reason == null || reason.isEmpty()
            ? (active ? ACTIVATION_REASON : DEACTIVATION_REASON)
            : reason;

        // prompt command-path notify; the watchdog dedupes on the same state
        if (previousActive != active)
            notifyListeners(active, effectiveReason);

        return ProcessingResult.success(LogStatus.INFO, "The app activity was set to [" + active + "].", true);
    }

    private void notifyListeners(
        boolean active,
        String reason
    ) {
        try {
            // dedupe: the command path and the watchdog can observe the same
            // flag transition; listeners are notified once per effective state.
            // only the check-and-set is locked — listener dispatch and its
            // ProcessingResult logging stay outside the lock (T-0002 rule)
            synchronized (NOTIFICATION_LOCK) {
                if (this.notificationStateValid && this.lastNotifiedActive == active)
                    return;

                this.lastNotifiedActive = active;
                this.notificationStateValid = true;
            }

            // lock-free snapshot iteration — ConcurrentHashMap needs no lock
            // and no ProcessingResult is constructed while holding a lock
            String[] subscriptionIds = this.LISTENERS.keySet().toArray(new String[0]);

            for (int i = 0; i < subscriptionIds.length; i++) {
                notifyListener(subscriptionIds[i], active, reason);
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying app-activity listeners.", e);
        }
    }

    private void notifyListener(
        String subscriptionId,
        boolean active,
        String reason
    ) {
        try {
            ListenerEntry entry = this.LISTENERS.get(subscriptionId);

            if (entry == null)
                return;

            entry.getListener().onAppActivityChanged(active, reason);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while notifying the app-activity listener [" + subscriptionId + "].", e);
        }
    }

    private void watchdogLoop() {
        try {
            while (this.watchdogRunning) {
                boolean currentActive = isAppActive();

                if (currentActive != this.watchdogLastKnownActive) {
                    this.watchdogLastKnownActive = currentActive;
                    notifyListeners(currentActive, WATCHDOG_REASON);
                }

                try {
                    Thread.sleep(this.WATCH_INTERVAL_MILLIS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while running the app-activity watchdog loop.", e);
        }
        finally {
            this.watchdogRunning = false;
        }
    }

    // TOOLS
    private String nextSubscriptionId() {
        String subscriptionId;

        do {
            subscriptionId = "app-activity-" + SUBSCRIPTION_ID_COUNTER.incrementAndGet();
        }
        while (this.LISTENERS.containsKey(subscriptionId));

        return subscriptionId;
    }

    // INTERNAL TYPES
    private static final class ListenerEntry {

        private final LxAppActivityListenerInt listener;

        public ListenerEntry(
            LxAppActivityListenerInt listener
        ) {
            this.listener = listener;
        }

        public LxAppActivityListenerInt getListener() { return this.listener; }
    }
}
