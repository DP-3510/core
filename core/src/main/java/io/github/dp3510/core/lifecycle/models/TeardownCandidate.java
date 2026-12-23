package io.github.dp3510.core.lifecycle.models;
// java
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.lifecycle.LxStoppableInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable description of one module-registry entry that participates
 * in the shutdown teardown walk: the registered instance plus the
 * classification ({@link TeardownOwnership}, intra-class
 * {@code teardownOrder}) and the {@code registrationSeq} the walk uses
 * for its reverse-registration (LIFO) ordering.
 *
 * <p>This is the lifecycle package's internal contract between the
 * registry snapshot ({@code ModuleManagerModule.snapshotModules()}) and
 * the shutdown walk — it is public only so the walk can live in the
 * {@code io.github.dp3510.core.lifecycle} package; it is NOT a consumer
 * API and consumers must not construct or depend on it.
 *
 * @since 2.0.0
 */
public final class TeardownCandidate {

    // VARIABLES
    private final String REGISTRY_KEY;
    private final Class<?> REGISTRY_TYPE;
    private final Object MODULE;
    private final TeardownOwnership OWNERSHIP;
    private final int TEARDOWN_ORDER;
    private final long REGISTRATION_SEQ;

    // one-time WARNING audit for stoppable modules that never migrated
    // to LxTeardownInt — keyed by module class name so a module
    // registered under several keys warns exactly once per class
    private static final Set<String> UNDECLARED_OWNERSHIP_WARNED = ConcurrentHashMap.newKeySet();

    // CONSTRUCTORS
    private TeardownCandidate(
        String registryKey,
        Class<?> registryType,
        Object module,
        TeardownOwnership ownership,
        int teardownOrder,
        long registrationSeq
    ) {
        this.REGISTRY_KEY = registryKey;
        this.REGISTRY_TYPE = registryType;
        this.MODULE = module;
        this.OWNERSHIP = ownership;
        this.TEARDOWN_ORDER = teardownOrder;
        this.REGISTRATION_SEQ = registrationSeq;
    }

    // GETTERS & SETTERS
    /**
     * @return the registry identity of the entry: the keyed module key,
     *         or the typed entry's type name when the entry is
     *         type-registered only; never {@code null}
     */
    public String getRegistryKey() { return this.REGISTRY_KEY; }

    /**
     * @return the {@link Class} the entry was registered under, or
     *         {@code null} for keyed-only entries
     */
    public Class<?> getRegistryType() { return this.REGISTRY_TYPE; }

    /**
     * @return the registered module instance the walk invokes
     *         {@code stop()} on
     */
    public Object getModule() { return this.MODULE; }

    /**
     * @return the declared {@link TeardownOwnership}; never {@code null}
     */
    public TeardownOwnership getOwnership() { return this.OWNERSHIP; }

    /**
     * @return the {@link LxTeardownInt#teardownOrder()} hint captured at
     *         classification time ({@code 0} for undeclared stoppable
     *         modules)
     */
    public int getTeardownOrder() { return this.TEARDOWN_ORDER; }

    /**
     * @return the snapshot registration sequence; the walk sorts
     *         descending within one ownership class so the last
     *         registered module stops first
     */
    public long getRegistrationSeq() { return this.REGISTRATION_SEQ; }

    // CLASSIFICATION
    /**
     * Classifies one registered module into a {@link TeardownCandidate},
     * or returns {@code null} when the module does not participate in
     * teardown at all (not an {@link LxStoppableInt}).
     *
     * <p>Classification rules:
     * <ul>
     *   <li>{@code module instanceof LxTeardownInt} → the ownership and
     *       ordering hint the module declares;</li>
     *   <li>{@code module instanceof LxStoppableInt} but NOT
     *       {@code LxTeardownInt} → {@link TeardownOwnership#CORE_INFRA}
     *       with order {@code 0} and a ONE-TIME WARNING audit per module
     *       class ("stoppable module X participates in teardown without
     *       declaring ownership — defaulted to CORE_INFRA; migrate to
     *       LxTeardownInt");</li>
     *   <li>anything else → {@code null}: non-stoppable modules never
     *       produce a candidate.</li>
     * </ul>
     *
     * <p>A {@code null} module or a throwing {@code teardownOwnership()} /
     * {@code teardownOrder()} is a contract defect: it is logged and the
     * module degrades to {@link TeardownOwnership#CORE_INFRA} order
     * {@code 0} rather than escaping into the shutdown path.
     *
     * @param module the registered module instance; {@code null} yields
     *        {@code null}
     * @param key the resolved registry key (keyed key or typed type
     *        name); may be {@code null} for defensive callers
     * @param type the {@link Class} the entry was registered under;
     *        {@code null} for keyed-only entries
     * @param seq the snapshot registration sequence of the entry
     * @return the classified candidate, or {@code null} when the module
     *         is not teardown-relevant
     */
    public static TeardownCandidate of(
        Object module,
        String key,
        Class<?> type,
        long seq
    ) {
        try {
            if (module == null)
                return null;

            if (module instanceof LxTeardownInt) {
                LxTeardownInt teardown = (LxTeardownInt) module;

                TeardownOwnership ownership = safeOwnership(teardown);
                int order = safeTeardownOrder(teardown);

                return new TeardownCandidate(key, type, module, ownership, order, seq);
            }

            if (module instanceof LxStoppableInt) {
                String className = module.getClass().getName();

                if (UNDECLARED_OWNERSHIP_WARNED.add(className)) {
                    ProcessingResult.error(
                        LogStatus.WARNING,
                        "Stoppable module [" + className + "] participates in teardown without declaring ownership — defaulted to CORE_INFRA; migrate to LxTeardownInt."
                    );
                }

                return new TeardownCandidate(key, type, module, TeardownOwnership.CORE_INFRA, 0, seq);
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while classifying teardown candidate for registry entry [" + key + "].", e);
            return null;
        }
    }

    // INTERNAL
    private static TeardownOwnership safeOwnership(
        LxTeardownInt teardown
    ) {
        try {
            TeardownOwnership ownership = teardown.teardownOwnership();

            if (ownership == null) {
                ProcessingResult.error(LogStatus.WARNING, "Teardown module [" + teardown.getClass().getName() + "] returned a null teardownOwnership() — defaulted to CORE_INFRA.");
                return TeardownOwnership.CORE_INFRA;
            }

            return ownership;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading teardownOwnership() of module [" + teardown.getClass().getName() + "] — defaulted to CORE_INFRA.", e);
            return TeardownOwnership.CORE_INFRA;
        }
    }

    private static int safeTeardownOrder(
        LxTeardownInt teardown
    ) {
        try {
            return teardown.teardownOrder();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while reading teardownOrder() of module [" + teardown.getClass().getName() + "] — defaulted to 0.", e);
            return 0;
        }
    }
}
