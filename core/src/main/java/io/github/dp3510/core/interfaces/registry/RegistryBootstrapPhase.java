package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Bootstrap-phase marker of the {@link LxRegistryManagerInt} (spec section
 * 16); the phase transitions exactly once from {@link #IN_PROGRESS} to
 * {@link #COMPLETED}, and {@link #COMPLETED} may transition exactly once
 * more to the terminal {@link #TERMINATED} marker.
 *
 * @since 2.0.0-beta
 */
public enum RegistryBootstrapPhase {
    /**
     * Initial availability window: any registry registration or
     * unregistration is allowed while bootstrap is in progress.
     */
    IN_PROGRESS,

    /**
     * Bootstrap finished: the D-UR-2 root-protection rules fully engage.
     */
    COMPLETED,

    /**
     * Terminal post-shutdown marker (lifecycle-hardening a-04): latched by
     * {@code RegistryManagerModule.terminateRegistryManagement()} during
     * shutdown slot-3. While TERMINATED every registry-set mutation
     * (register/unregister) is denied and every registered
     * {@code RegistryModule} rejects entry mutations via its own
     * terminal freeze; reads stay open and lock-state transitions remain
     * allowed. The phase is latched — it has no outgoing transitions, so
     * {@code completeBootstrap()} and protection-mode selection can never
     * resurrect or reconfigure a terminated manager.
     */
    TERMINATED
}
