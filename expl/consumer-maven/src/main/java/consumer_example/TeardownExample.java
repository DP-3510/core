package consumer_example;
// java
// mvn
// core
import java.util.List;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.execution.models.AbandonedRunRecord;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

// lifecycle-hardening b-08 expl example — two consumer-facing surfaces:
//
// 1. LxTeardownInt: opt-in classification for the shutdown teardown walk.
//    Implement it on a consumer module that is registered in the module
//    registry; the walk discovers it via the registry snapshot, orders it
//    APP-before-CORE_INFRA / teardownOrder-ascending / LIFO-within-class,
//    and invokes stop() with per-module failure isolation. stop() MUST be
//    idempotent, re-entrant (concurrent and post-failure calls), and MUST
//    NOT block indefinitely — the walk may invoke it twice in one shutdown
//    (walk + an explicit orchestration step). EXTERNAL is for foreign
//    modules whose stop() has side effects outside core's ownership —
//    audit-logged, never invoked.
//
// 2. LxExecutionManagerInt.fetchAbandonedRuns(): default method returning
//    an empty success list on foreign implementations; the engine override
//    exposes the bounded AbandonedRunRecord audit of force-finalized
//    (ABANDONED) runs — permanently-blocked zombie workers are observe-only
//    forever, so this audit plus the execution.permits.leaked.* gauges is
//    the operator surface.
public class TeardownExample {

    // CONSUMER MODULE — implements the teardown contract. Register it with
    // the module registry like any other module (the same registry the
    // builders populate); the shutdown walk then discovers and stops it.
    public static final class ConsumerResourceModule implements LxTeardownInt {

        private volatile boolean stopped = false;

        // APP = consumer-owned: the walk stops APP candidates BEFORE
        // CORE_INFRA so consumers release holds on infrastructure while it
        // is still alive. teardownOrder() default 0 is fine unless this
        // module must run before/after a sibling.
        @Override
        public TeardownOwnership teardownOwnership() {
            return TeardownOwnership.APP;
        }

        // Idempotent + re-entrant + bounded — the LxStoppableInt contract the
        // teardown walk relies on. Second and later calls are success
        // no-ops; a prior failure may be retried.
        @Override
        public ProcessingResult<Boolean> stop() {
            if (this.stopped)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Consumer resource module was already stopped.", true);

            // release consumer resources here — bounded waits only
            this.stopped = true;
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Consumer resource module stopped.", true);
        }
    }

    // fetchAbandonedRuns() usage — call any time after bootstrap; safe on a
    // fresh manager (empty list) and safe to poll from an operator command.
    public static ProcessingResult<Integer> printAbandonedRunAudit() {
        try {
            ProcessingResult<List<AbandonedRunRecord>> abandoned = ModuleManager.getExecutionManager().fetchAbandonedRuns();

            if (!abandoned.getSuccess() || abandoned.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot fetch the abandoned-run audit: " + abandoned.getMessage());

            List<AbandonedRunRecord> records = abandoned.getData();

            for (AbandonedRunRecord record : records) {
                System.out.println("Abandoned run [" + record.getWorkloadRunId()
                    + "] reason [" + record.getAbandonReason()
                    + "] abandonedAtNanos [" + record.getAbandonedAtNanos()
                    + "] declaredOpenSlots [" + record.getDeclaredOpenTaskSlots()
                    + "] lateArrivals [" + record.getLateArrivalCount()
                    + "] workerObservedComplete [" + record.isWorkerObservedComplete() + "].");
            }

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "Abandoned-run audit printed [" + records.size() + "] record(s).", records.size());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while printing the abandoned-run audit.", e);
        }
    }
}
