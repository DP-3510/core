package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own

/**
 * Ownership classification of a module participating in the shutdown
 * teardown walk ({@link LxTeardownInt}).
 *
 * <p>The shutdown walk partitions every discovered teardown candidate by
 * ownership class and invokes them in a fixed cross-class order:
 * {@link #APP} modules are torn down BEFORE {@link #CORE_INFRA} modules —
 * consumers release their holds on core infrastructure (progress sessions,
 * tokens, senders, registries) while that infrastructure is still alive.
 * Within one class, candidates run ordered by
 * {@link LxTeardownInt#teardownOrder()} ascending, then by reverse
 * registration order (last registered stops first, mirroring construction
 * order).
 *
 * <p>There is deliberately no {@code UNKNOWN} class: a module that does
 * not implement {@link LxTeardownInt} simply does not declare teardown
 * ownership. A plain {@link LxStoppableInt} that was never migrated is
 * classified {@link #CORE_INFRA} by the walk with a one-time WARNING audit
 * (see {@code TeardownCandidate}), not by a fourth enum constant.
 *
 * @since 2.0.0
 */
public enum TeardownOwnership {

    /**
     * Core-seeded engine/tooling modules owned by the core itself.
     *
     * <p>Shutdown-walk policy: ALWAYS torn down, in reverse registration
     * order within the class (after ordering hints), and AFTER every
     * {@link #APP} module — consumers stop before the providers they
     * depend on. Examples: the execution engine, the network request
     * sender, the token manager, progress/metrics registries, the
     * terminal and the file-logging controller.
     */
    CORE_INFRA,

    /**
     * Modules registered through the consumer/typed path that opted in
     * to teardown participation by implementing {@link LxTeardownInt}.
     *
     * <p>Shutdown-walk policy: torn down BEFORE {@link #CORE_INFRA}, in
     * reverse registration order within the class. Failure isolation is
     * identical to {@link #CORE_INFRA}: an {@code APP} module whose
     * {@code stop()} fails never blocks later teardown steps.
     */
    APP,

    /**
     * Foreign/vendor implementations whose lifecycle the core must never
     * drive.
     *
     * <p>Shutdown-walk policy: NEVER invoked by the teardown walk; the
     * module is listed in the teardown audit log only. A module declares
     * {@code EXTERNAL} when its {@code stop()} has side effects outside
     * the core's ownership boundary — for example when it would close
     * resources the embedding host still needs after core shutdown.
     */
    EXTERNAL
}
