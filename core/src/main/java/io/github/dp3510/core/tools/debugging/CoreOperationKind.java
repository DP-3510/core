package io.github.dp3510.core.tools.debugging;
// java
// mvn
// core
// sdk
// own

/**
 * Operation kind of a {@link CoreOperationEvent}: one value per
 * core-infrastructure management entry point so audit consumers can
 * classify every management/security state change without parsing the
 * message text.
 *
 * <p>Registry-scoped operations keep their own
 * {@code registry.RegistryOperationKind} (including
 * {@code PROTECTION_MODE_SELECTED}); token-lifecycle operations keep
 * {@code security.TokenOperationKind}. This enum covers the remaining
 * management surface: the module-registry facade, the fixed-root store,
 * core lifecycle/bootstrap transitions, the shutdown controller and the
 * generic root-protection denial carrier.
 *
 * @since 2.0.0-beta
 */
public enum CoreOperationKind {

    // MODULE-REGISTRY FACADE (ModuleManagerModule / ModuleManager)
    /** Module-registry add outcome (typed or keyed register). */
    MODULE_REGISTERED,
    /** Module-registry replace/set outcome (typed or keyed upsert, ModuleManager set* placements). */
    MODULE_REPLACED,
    /** Module-registry remove outcome or fixed-root removal denial. */
    MODULE_REMOVED,

    // FIXED-ROOT STORE (composition root only)
    /** Fixed-root module store outcome or denial (storeFixedRootModule). */
    FIXED_ROOT_STORED,

    // LIFECYCLE / BOOTSTRAP
    /** Core lifecycle state change or bootstrap step outcome. */
    LIFECYCLE_STATE_CHANGED,
    /** Bootstrap-transaction rollback outcome (lifecycle-hardening a-03): emitted once per rollback with the failed step as subject and the rollback summary as detail; never carries secret material. */
    BOOTSTRAP_ROLLBACK,

    // SHUTDOWN
    /** Shutdown-controller step failure or shutdown sequence outcome. */
    SHUTDOWN_STEP,

    // ROOT PROTECTION
    /** Generic root-protection denial carrier (issuance gates, mode resolution failures). */
    ROOT_PROTECTION_DENIED

}
