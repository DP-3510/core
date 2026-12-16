package io.github.dp3510.core.interfaces.execution;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Consumer-implemented role interface for the actual dataset. The engine
 * treats the loaded data as an opaque {@code Object} — consumers cast it
 * back inside their own processor.
 *
 * @since 2.0.0-beta
 */
public interface LxDataSourceInt {

    /**
     * @return the source identifier matching
     *         {@code LxDataConfigurationInt.getSourceId()}
     */
    public String getSourceId();

    /**
     * Loads the raw dataset.
     *
     * @return the dataset object (type is the consumer's; the engine
     *         treats it as opaque); an error {@link ProcessingResult} on
     *         load failure
     */
    public ProcessingResult<Object> load();

    /**
     * For {@code COPY_PER_TASK} data strategies: produces this task's own
     * copy of the source data.
     *
     * @param source the shared source data object
     * @return the task-local copy; an error {@link ProcessingResult} on
     *         failure
     */
    public ProcessingResult<Object> copyData(
        Object source
    );

    /**
     * For {@code RELOAD_PER_TASK} data strategies; implementations may
     * delegate to {@link #load()}.
     *
     * @return the reloaded dataset object; an error
     *         {@link ProcessingResult} on failure
     */
    public ProcessingResult<Object> reload();

    /**
     * Consumer-side validation of the loaded dataset.
     *
     * @param data the loaded dataset object
     * @return {@code true} when the data is usable; an error
     *         {@link ProcessingResult} describing the problem otherwise
     */
    public ProcessingResult<Boolean> validateSource(
        Object data
    );
}
