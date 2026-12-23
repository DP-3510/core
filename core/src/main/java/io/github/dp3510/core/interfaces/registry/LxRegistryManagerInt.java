package io.github.dp3510.core.interfaces.registry;
// java
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Registry-of-registries contract: owns every {@link LxRegistryInt},
 * exposes registry enumeration, and carries the bootstrap-phase marker
 * (spec section 16) that gates the initial availability window before the
 * root registry protection engages.
 *
 * <p>Registry-set mutations are gated so the D-UR-2 root protection cannot
 * be bypassed through the manager:
 * <ul>
 *   <li>while the bootstrap phase is {@link RegistryBootstrapPhase#IN_PROGRESS}
 *       any registration or unregistration is allowed (initial availability
 *       window);</li>
 *   <li>after {@link RegistryBootstrapPhase#COMPLETED} only non-root
 *       registries may be registered or unregistered, and registering a
 *       root-flagged registry is rejected once a root already exists
 *       (exactly one root, returned by {@link #getRootRegistry()});</li>
 *   <li>{@code unregisterRegistry} on the root registry is a root-registry
 *       mutation and MUST be rejected unless the root registry's own lock
 *       state is {@link RegistryLockState#UNLOCKED} — the manager consults
 *       {@link LxRegistryInt#getLockState()} and never keeps a parallel gate
 *       that could diverge from it. For an exact {@code RegistryModule}
 *       the UNLOCKED check and consume are atomic; for foreign
 *       implementations the gate is best-effort (the lock-state sample is
 *       not atomic with the removal).</li>
 *   <li>while the bootstrap phase is {@link RegistryBootstrapPhase#TERMINATED}
 *       (lifecycle-hardening a-04, a terminal post-shutdown marker latched
 *       by the implementation's registry-management freeze) EVERY
 *       registry-set mutation — {@code registerRegistry} and
 *       {@code unregisterRegistry} alike — is rejected; reads
 *       ({@link #getRegistry}, {@link #requireRegistry},
 *       {@link #getRegistryIds}, {@link #getRootRegistry},
 *       {@link #getBootstrapPhase}, {@link #getProtectionMode}) stay open.
 *       The phase is latched with no outgoing transitions, so
 *       {@link #completeBootstrap()} and protection-mode selection can
 *       never resurrect or reconfigure a terminated manager. The freeze
 *       seam itself is implementation-only
 *       ({@code RegistryManagerModule.terminateRegistryManagement()}),
 *       deliberately not part of this contract.</li>
 * </ul>
 *
 * <p>Thread safety is an implementation concern; the contract fixes the
 * gating rules but not the concurrency mechanism behind them.
 *
 * @since 2.0.0-beta
 */
public interface LxRegistryManagerInt {

    // RESERVED IDS
    // the id of the single root registry installed by the bootstrap
    // composition root; the manager enforces that this id may only ever
    // be carried by a root-flagged registry (audit F27/F40).
    // RegistryBootstrapModule.ROOT_REGISTRY_ID aliases this constant
    String ROOT_REGISTRY_ID = "core-root";

    // REGISTRY OF REGISTRIES
    /**
     * Registers a {@link LxRegistryInt} with this manager, subject to the
     * bootstrap-phase and root-protection rules described on the type.
     *
     * @param registry the registry to register
     * @return {@code true} when the registry was registered; an error
     *         {@link ProcessingResult} when registration is rejected by the
     *         bootstrap phase, root protection, or invalid arguments
     */
    public ProcessingResult<Boolean> registerRegistry(
        LxRegistryInt registry
    );

    /**
     * Removes a non-root registry, or the root registry only while its own
     * lock state is {@link RegistryLockState#UNLOCKED}.
     *
     * @param registryId the id of the registry to remove
     * @return {@code true} when the registry was removed; an error
     *         {@link ProcessingResult} when removal is rejected by the
     *         bootstrap phase, root protection, or the registry is unknown
     */
    public ProcessingResult<Boolean> unregisterRegistry(
        String registryId
    );

    /**
     * @param registryId the id of the registry
     * @return the registered {@link LxRegistryInt}, or {@code null} when no
     *         registry with that id exists
     */
    public LxRegistryInt getRegistry(
        String registryId
    );

    /**
     * @param registryId the id of the registry
     * @return the registered {@link LxRegistryInt}; an error
     *         {@link ProcessingResult} when no registry with that id exists
     */
    public ProcessingResult<LxRegistryInt> requireRegistry(
        String registryId
    );

    /**
     * Registry ids preserve registration order (LinkedHashSet semantics).
     *
     * @return all registered registry ids in registration order
     */
    public Set<String> getRegistryIds();

    /**
     * @return the single root registry; {@code null} while bootstrap has not
     *         installed it
     */
    public LxRegistryInt getRootRegistry();

    // BOOTSTRAP PHASE
    /**
     * @return the current {@link RegistryBootstrapPhase}
     */
    public RegistryBootstrapPhase getBootstrapPhase();

    /**
     * Transitions the phase exactly once
     * {@link RegistryBootstrapPhase#IN_PROGRESS} -&gt;
     * {@link RegistryBootstrapPhase#COMPLETED}, after which the
     * root-protection rules on {@link #registerRegistry(LxRegistryInt)}
     * and {@link #unregisterRegistry(String)} fully engage. Permitted
     * ONLY while {@code IN_PROGRESS}: a {@code COMPLETED} phase is
     * rejected as before, and a {@code TERMINATED} phase can never be
     * resurrected (lifecycle-hardening a-04).
     *
     * @return the resulting phase; a WARNING {@link ProcessingResult} when
     *         the phase is not {@code IN_PROGRESS}
     */
    public ProcessingResult<RegistryBootstrapPhase> completeBootstrap();

    // ROOT PROTECTION MODE
    /**
     * @return the latched {@link RootProtectionMode}; {@code null} while the
     *         bootstrap phase is {@link RegistryBootstrapPhase#IN_PROGRESS}
     *         and no mode has been selected yet
     */
    public RootProtectionMode getProtectionMode();
}
