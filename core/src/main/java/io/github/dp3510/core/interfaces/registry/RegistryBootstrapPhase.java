package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Bootstrap-phase marker of the {@link LxRegistryManagerInt} (spec section
 * 16); the phase transitions exactly once from {@link #IN_PROGRESS} to
 * {@link #COMPLETED}.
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
    COMPLETED
}
