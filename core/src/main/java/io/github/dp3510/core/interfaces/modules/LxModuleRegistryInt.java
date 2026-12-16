package io.github.dp3510.core.interfaces.modules;
// java
import java.util.List;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleFactoryRegistry;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * Module registry contract: the typed and keyed storage behind
 * {@code ModuleManager} — the composition root holding every built-in
 * module, tool and consumer-registered module.
 *
 * <p>Implemented by {@code ModuleManagerModule}. Two parallel namespaces
 * exist: <b>typed</b> entries keyed by {@link Class} and <b>keyed</b>
 * entries keyed by {@code String} (kebab-case module keys, including the
 * {@code additional-modules} map). A fixed set of "fixed root" types and
 * keys is protected: they cannot be re-registered, replaced or removed
 * through this contract (composition-root bootstrap uses an internal
 * bypass). {@code replaceModule} fails when the entry is absent — it does
 * not upsert; use {@code addModule} for first registration.
 * {@link #storeModule(Class, Object)} is the unconditional upsert used by
 * the framework itself: a {@code null} module removes the typed entry.
 *
 * <p>Returned sets preserve registration order (LinkedHashSet semantics).
 * The registry is a process-wide singleton; thread safety is provided by
 * the implementation's concurrent maps.
 *
 * @since 2.0.0-beta
 */
public interface LxModuleRegistryInt {

    // TYPED REGISTRY
    /**
     * Registers a module under its {@link Class} type.
     *
     * @param type the module type key
     * @param module the module instance; must not be {@code null}
     * @return {@code true} when the module was registered; {@code false}
     *         on invalid arguments, when the type is already registered,
     *         or on internal error (logged)
     */
    public <T> boolean addModule(
        Class<T> type,
        T module
    );

    /**
     * Replaces an already-registered typed module. Fails for fixed-root
     * types and when no module is registered under {@code type}.
     *
     * @param type the module type key
     * @param module the new module instance; must not be {@code null}
     * @return {@code true} when the module was replaced; {@code false}
     *         otherwise (logged)
     */
    public <T> boolean replaceModule(
        Class<T> type,
        T module
    );

    /**
     * @param type the module type key
     * @return the registered module cast to {@code T}, or {@code null}
     *         when absent
     */
    public <T> T getModule(
        Class<T> type
    );

    /**
     * Removes a typed module. Fails for fixed-root types.
     *
     * @param type the module type key
     * @return {@code true} when a module was removed; {@code false} when
     *         absent, protected, or on error (logged)
     */
    public boolean removeModule(
        Class<?> type
    );

    /**
     * @param type the module type key
     * @return {@code true} when a module is registered under {@code type}
     */
    public boolean existModule(
        Class<?> type
    );

    /**
     * @return the registered type keys in registration order
     */
    public Set<Class<?>> getTypedModuleTypes();

    /**
     * Fetches a typed module or fails when absent.
     *
     * @param type the module type key
     * @return the registered module; an error {@link ProcessingResult}
     *         when absent or {@code type} is {@code null}
     */
    public <T> ProcessingResult<T> requireModule(
        Class<T> type
    );

    // KEYED REGISTRY
    /**
     * Registers a module under a {@code String} key.
     *
     * @param key the module key (kebab-case)
     * @param module the module instance; must not be {@code null}
     * @return {@code true} when registered; {@code false} on invalid
     *         arguments, duplicate key, fixed-root key, or error (logged)
     */
    public boolean addModule(
        String key,
        Object module
    );

    /**
     * Replaces an already-registered keyed module. Fails for fixed-root
     * keys and when no module is registered under {@code key}.
     *
     * @param key the module key
     * @param module the new module instance; must not be {@code null}
     * @return {@code true} when replaced; {@code false} otherwise (logged)
     */
    public boolean replaceModule(
        String key,
        Object module
    );

    /**
     * @param key the module key
     * @return the registered module, or {@code null} when absent
     */
    public Object getModule(
        String key
    );

    /**
     * Removes a keyed module. Fails for fixed-root keys.
     *
     * @param key the module key
     * @return {@code true} when a module was removed; {@code false} when
     *         absent, protected, or on error (logged)
     */
    public boolean removeModule(
        String key
    );

    /**
     * @param key the module key
     * @return {@code true} when a module is registered under {@code key}
     */
    public boolean existModule(
        String key
    );

    /**
     * @return the registered module keys in registration order
     */
    public Set<String> getModuleKeys();

    /**
     * Fetches a keyed module or fails when absent.
     *
     * @param key the module key
     * @return the registered module; an error {@link ProcessingResult}
     *         when absent or {@code key} is null/empty
     */
    public ProcessingResult<Object> requireModule(
        String key
    );

    // BUILDER & FACTORY REGISTRIES
    /**
     * @return the registry of {@link LxBuildableInt} builders used during
     *         bootstrap
     */
    public BuilderRegistry getBuilderRegistry();

    /**
     * @return the registry of {@link LxModuleFactoryInt} factories used for
     *         on-demand module creation
     */
    public ModuleFactoryRegistry getModuleFactoryRegistry();

    // ADDITIONAL REGISTRY API
    /**
     * Unconditional typed upsert used by the framework itself: stores the
     * module when non-{@code null}, removes the typed entry when
     * {@code null}. Silently skips fixed-root types. Returns {@code void} —
     * failures are logged, not reported.
     *
     * @param type the module type key
     * @param module the module instance, or {@code null} to remove
     */
    public <T> void storeModule(
        Class<T> type,
        T module
    );

    /**
     * Fetches a keyed module and verifies its runtime type in one call.
     *
     * @param key the module key
     * @param type the expected module type
     * @return the module cast to {@code T}; an error
     *         {@link ProcessingResult} when absent, mistyped, or
     *         arguments are invalid
     */
    public <T> ProcessingResult<T> requireModule(
        String key,
        Class<T> type
    );
}
