package io.github.dp3510.core.interfaces.execution;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.interfaces.configuration.LxWorkloadConfigurationInt;

/**
 * Consumer-submitted top-level execution unit; a workload is a definition,
 * not a thread — submitting registers it, running is a separate explicit
 * act ({@link LxExecutionManagerInt#runWorkload}).
 *
 * @since 2.0.0-beta
 */
public interface LxWorkloadInt {

    /**
     * @return the unique kebab/dot id, used in logs, progress names and
     *         module keys
     */
    public String getWorkloadId();

    /**
     * @return the human-readable workload name
     */
    public String getWorkloadName();

    /**
     * Called ONCE PER {@code runWorkload} invocation — a fresh list each
     * run (the task set may differ between runs; never cached by the
     * engine).
     *
     * @return the tasks in declared execution order; an error
     *         {@link ProcessingResult} when the task list cannot be built
     */
    public ProcessingResult<List<LxTaskInt>> fetchTasks();

    /**
     * @return the workload-level configuration, or {@code null} — the
     *         resolver then falls through to defaults
     */
    public LxWorkloadConfigurationInt getConfiguration();

    /**
     * Consumer-side validation; the engine calls it before running.
     *
     * @return {@code true} when the workload definition is valid; an error
     *         {@link ProcessingResult} describing the problem otherwise
     */
    public ProcessingResult<Boolean> validate();

    /**
     * @return {@code false} to suppress the workload AND task progress
     *         bars for this run entirely — for perpetual maintenance
     *         workloads (scheduled drain/poll drivers) a completion
     *         fraction is meaningless: the bar would sit at 0% forever
     *         and every repaint lands as a fresh console/scrollback
     *         line, which is noise, not observability. The opt-out
     *         suppresses only the run-level workload and task progress
     *         bars — task-INTERNAL progress sessions a task may open
     *         itself (e.g., cycle-level bars via CycleControllerModule)
     *         are unaffected. Default {@code true} keeps the historical
     *         bar behavior for every existing workload (BC-safe default
     *         method).
     */
    public default boolean isProgressReportingEnabled() {
        return true;
    }
}
