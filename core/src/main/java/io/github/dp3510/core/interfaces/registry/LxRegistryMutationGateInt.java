package io.github.dp3510.core.interfaces.registry;
// java
// mvn
// own

/**
 * Lifecycle-aware mutation gate consulted by registry stores before an
 * entry mutation is applied (lifecycle-hardening a-01).
 *
 * <p>The gate is invoked INSIDE the registry's mutation monitor by every
 * entry-mutation path — the typed/keyed register/replace/remove bodies and
 * every op of a {@code RegistryMutationBatch}. It is the single seam
 * through which lifecycle policy (core lifecycle state, registry bootstrap
 * phase, terminal freeze flags) denies mutations without the store
 * re-entering the module registry or constructing result objects under the
 * monitor.
 *
 * <p>Implementations MUST be allocation-light, MUST NOT construct
 * {@code ProcessingResult}, MUST NOT acquire other locks, and MUST NOT
 * invoke foreign SPI — a volatile/field read only (T-0002 + final-sec-002
 * discipline, the same rule that keeps token applicability outside the
 * monitor).
 *
 * @since 2.0.0
 */
public interface LxRegistryMutationGateInt {

    /**
     * Consulted inside the registry's mutation monitor by every
     * entry-mutation path.
     *
     * @param registryId the id of the {@link LxRegistryInt} being mutated
     * @param type       the typed-entry key, or {@code null} for keyed ops
     * @param key        the keyed-entry key, or {@code null} for typed ops
     * @return {@code true} when the mutation may proceed; {@code false}
     *         rejects it (the store surfaces the rejection as a
     *         {@code LogStatus.WARNING} deferred result)
     */
    public boolean permitsEntryMutation(
        String registryId,
        Class<?> type,
        String key
    );
}
