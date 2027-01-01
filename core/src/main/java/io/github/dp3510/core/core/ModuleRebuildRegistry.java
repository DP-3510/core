package io.github.dp3510.core.core;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
// mvn
// own
import io.github.dp3510.core.interfaces.modules.LxModuleRebuildInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * ModuleRebuildRegistry — the bounded, keyed registry of
 * {@link LxModuleRebuildInt} builders {@code $ rb-modules}
 * ({@code BuildModulesCommand}) invokes after the core basic and
 * additional module groups are rebuilt, so one command rebuilds core
 * modules AND every registered application configuration layer from
 * the current variables.
 *
 * <p>KEYED-MODULE SEAM (same discipline as the ui-sdk
 * {@code UiRebuildRegistry} behind {@code $ rb-ui}): the registry is
 * meant to be latched as the keyed additional module
 * {@link #ADDITIONAL_MODULE_KEY} —
 * {@code ModuleManager.getAdditionalModules(KEY)} resolves it;
 * an ABSENT module is an honest EMPTY register ({@code $ rb-modules}
 * simply rebuilds core modules, exactly the pre-registry behavior —
 * never an exception, never a fabricated builder). Composition is
 * consumer-side: nothing wires it into the starter.
 *
 * <p>BOUNDS: {@link #MAX_MODULE_REBUILDERS} caps live registrations —
 * one builder per consumer surface and a process has few; the cap
 * rejects pathological registration honestly. Residency is
 * O(builders).
 *
 * <p>THREADING: every method is synchronized — registration happens
 * on the consumer's bootstrap lane, {@code $ rb-modules} reads may
 * come from the terminal lane; {@link #snapshot()} returns a detached
 * list so iteration never runs under the registry monitor.
 *
 * @since 2.0.0
 */
public final class ModuleRebuildRegistry {

    // CONSTANTS
    // keyed additional-module registry key (kebab-case per convention)
    public static final String ADDITIONAL_MODULE_KEY = "module-rebuild";

    // declared residency bound — builders are per-consumer-surface;
    // the cap rejects pathological registration honestly
    public static final int MAX_MODULE_REBUILDERS = 16;

    // one registry entry — the stable consumer key plus its builder;
    // exposed through snapshot() so the command can name each outcome
    public record Entry(
        String key,
        LxModuleRebuildInt builder
    ) {
    }

    // VARIABLES — keyed by consumer key (LinkedHashMap = registration
    // order, the "$ rb-modules" invocation order)
    private final Map<String, LxModuleRebuildInt> BUILDERS = new LinkedHashMap<>();

    // CONSTRUCTORS
    public ModuleRebuildRegistry() {
    }

    // REGISTRATION — identity-checked: re-registering the SAME
    // builder instance under its key is a warning-level no-op
    // rejection; a DIFFERENT builder under an existing key is an
    // honest error (unregister first, then register — no silent
    // overwrite of a live rebuild path)
    public synchronized ProcessingResult<Boolean> register(
        String key,
        LxModuleRebuildInt builder
    ) {
        try {
            if (key == null || key.isBlank())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a module rebuild builder: the key must be a non-blank string.", false);

            if (builder == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a module rebuild builder [" + key + "]: the builder must not be null.", false);

            LxModuleRebuildInt existing = this.BUILDERS.get(key);

            if (existing == builder)
                return ProcessingResult.error(LogStatus.WARNING,
                    "Cannot register module rebuild builder [" + key + "]: it is already registered.", false);

            if (existing != null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register module rebuild builder [" + key
                        + "]: a different builder is already registered under that key.", false);

            if (this.BUILDERS.size() >= MAX_MODULE_REBUILDERS)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register module rebuild builder [" + key
                        + "]: the builder bound [" + MAX_MODULE_REBUILDERS + "] is reached.", false);

            this.BUILDERS.put(key, builder);

            return ProcessingResult.success(LogStatus.INFO,
                "Module rebuild builder [" + key + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while registering a module rebuild builder.", e);
        }
    }

    // drop tracking WITHOUT touching the builder — an unknown key or
    // a builder-instance mismatch is an honest error, never a silent
    // no-op
    public synchronized ProcessingResult<Boolean> unregister(
        String key,
        LxModuleRebuildInt builder
    ) {
        try {
            if (key == null || key.isBlank())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister a module rebuild builder: the key must be a non-blank string.", false);

            LxModuleRebuildInt existing = this.BUILDERS.get(key);

            if (existing == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister module rebuild builder [" + key + "]: no builder is registered under that key.", false);

            if (builder != null && existing != builder)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister module rebuild builder [" + key
                        + "]: the supplied builder is not the registered instance.", false);

            this.BUILDERS.remove(key);

            return ProcessingResult.success(LogStatus.INFO,
                "Module rebuild builder [" + key + "] was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while unregistering a module rebuild builder.", e);
        }
    }

    // READS
    public synchronized LxModuleRebuildInt getBuilder(
        String key
    ) {
        try {
            return key == null ? null : this.BUILDERS.get(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving a module rebuild builder.", e);
            return null;
        }
    }

    public synchronized boolean contains(
        String key
    ) {
        try {
            return key != null && this.BUILDERS.containsKey(key);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while checking a module rebuild builder.", e);
            return false;
        }
    }

    public synchronized int size() {
        try {
            return this.BUILDERS.size();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while counting module rebuild builders.", e);
            return 0;
        }
    }

    // detached registration-ordered snapshot — the "$ rb-modules"
    // iteration order; safe to walk off-monitor
    public synchronized List<Entry> snapshot() {
        try {
            List<Entry> entries = new ArrayList<>(this.BUILDERS.size());

            for (Map.Entry<String, LxModuleRebuildInt> entry : this.BUILDERS.entrySet())
                entries.add(new Entry(entry.getKey(), entry.getValue()));

            return entries;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while snapshotting the module rebuild registry.", e);
            return List.of();
        }
    }

    // the latched registry — null when no consumer registered one
    // ("$ rb-modules" then rebuilds core modules only, the
    // pre-registry behavior)
    public static ModuleRebuildRegistry resolve() {
        try {
            Object module = ModuleManager.getAdditionalModules(ADDITIONAL_MODULE_KEY);

            return module instanceof ModuleRebuildRegistry registry ? registry : null;
        }
        catch (Exception e) {
            return null;
        }
    }
}
