package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Teardown contract: the polymorphic surface the shutdown teardown walk
 * uses to discover, classify and stop modules registered in the module
 * registry.
 *
 * <p>{@code LxTeardownInt} extends {@link LxStoppableInt} rather than
 * replacing it: {@link #stop()} already returns
 * {@link ProcessingResult} and is the established stop vocabulary;
 * {@code LxTeardownInt} narrows participation to "safe to invoke during
 * the shutdown sequence" and adds the ownership classification the walk
 * orders by. A module that wants teardown participation but keeps a
 * public {@code stop()} for other callers implements both surfaces
 * through the one method — this interface adds classification, not a
 * second stop path.
 *
 * <p>Implementations MUST honour the {@link LxStoppableInt#stop()}
 * contract: {@code stop()} MUST be re-entrant and idempotent — safe to
 * invoke any number of times, including concurrently, including after a
 * prior failed {@code stop()}, and MUST NOT block indefinitely. The
 * shutdown walk invokes {@code stop()} on every discovered implementor
 * without per-module guards, and a module may legitimately observe
 * {@code stop()} twice in one shutdown (once from the walk, once from an
 * explicit orchestration step such as the file-logging controller).
 *
 * @since 2.0.0
 */
public interface LxTeardownInt extends LxStoppableInt {

    /**
     * Ownership class used by the shutdown teardown walk for ordering
     * and audit. Must be stable for the module's lifetime — the walk
     * snapshots candidates once per shutdown and re-reading a changing
     * classification would tear ordering assumptions.
     *
     * @return the {@link TeardownOwnership} of this module; never
     *         {@code null}
     */
    public TeardownOwnership teardownOwnership();

    /**
     * Ordering hint within the same ownership class; lower runs first.
     *
     * <p>Default {@code 0} — modules with real ordering needs (for
     * example a module that must stop before its dependency, or the
     * file-logging surface that must outlive every other teardown step)
     * override with a negative or large positive value. Cross-class
     * ordering is fixed and not influenced by this hint:
     * {@link TeardownOwnership#APP} always runs before
     * {@link TeardownOwnership#CORE_INFRA} (consumers stop before the
     * providers they depend on), and {@link TeardownOwnership#EXTERNAL}
     * is never invoked.
     *
     * @return the intra-class ordering hint; ties break on reverse
     *         registration order (last registered stops first)
     */
    public default int teardownOrder() {
        return 0;
    }
}
