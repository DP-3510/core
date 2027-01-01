package io.github.dp3510.core.core;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * LayerDescriptorRegistry — the bounded, keyed registry of declared
 * layer-identity {@link Descriptor}s behind layer-aware terminal output
 * (plan/layer-colored-output sections/api-contract.md §2). Each
 * descriptor carries the OWNER-DECLARED metadata core cannot know:
 * the kebab-case {@code layerId}, an optional display name (consumed by
 * {@code $ help} grouping) and an optional {@code styleHint} (the
 * owner-declared default style, below the operator CSV override and
 * above every built-in/fallback in {@code LayerOutput}'s precedence
 * chain).
 *
 * <p>KEYED-MODULE SEAM (ModuleRebuildRegistry shape verbatim — same
 * discipline as the ui-sdk {@code UiRebuildRegistry}): the registry is
 * meant to be latched as the keyed additional module
 * {@link #ADDITIONAL_MODULE_KEY} —
 * {@code ModuleManager.getAdditionalModules(KEY)} resolves it; an
 * ABSENT module is an honest EMPTY register ({@code LayerOutput}
 * style-hint lookup and {@code $ help} descriptor scans simply find
 * nothing — never an exception, never a fabricated descriptor).
 * Composition is consumer-side: CORE self-seeds ONLY its own
 * {@code {core, "CORE", "cyan"}} descriptor during bootstrap
 * ({@code CoreStarterModule}); upper layers register their own
 * descriptors at THEIR bootstrap.
 *
 * <p>UPSERT SEMANTICS: {@link #register(Descriptor)} replaces an
 * existing entry under the same {@code layerId} — owner re-declaration
 * is idempotent by design (a respawned bootstrap or a repeated seed
 * converges to the same state). The bound
 * {@link #MAX_DESCRIPTORS} caps DISTINCT layer ids — re-declaring an
 * existing id never grows the register.
 *
 * <p>RESOLVE-FIRST, NEVER RE-LATCH (api-contract §9 — load-bearing):
 * consumers MUST call {@link #resolve()} first and only create + latch
 * a registry when it returns null —
 * {@code ModuleManager.addAdditionalModule} silently returns
 * {@code false} on a duplicate key, so latching when a registry
 * already exists would DROP the new descriptors silently.
 *
 * <p>BOUNDS: {@link #MAX_DESCRIPTORS} caps live registrations — one
 * descriptor per consumer layer and a process has few; the cap rejects
 * pathological registration honestly. Residency is O(descriptors).
 *
 * <p>THREADING: every method is synchronized — registration happens
 * on the consumer's bootstrap lane, style/help reads may come from
 * the terminal lane; {@link #snapshot()} returns a detached list so
 * iteration never runs under the registry monitor.
 *
 * @since 2.1.0
 */
public final class LayerDescriptorRegistry {

    // CONSTANTS
    // keyed additional-module registry key (kebab-case per convention)
    public static final String ADDITIONAL_MODULE_KEY = "layer-output";

    // declared residency bound — descriptors are per-consumer-layer;
    // the cap rejects pathological registration honestly
    public static final int MAX_DESCRIPTORS = 16;

    // layerId grammar — kebab-case ids matching the .conf manifest-dir
    // convention: [a-z0-9][a-z0-9-]* (api-contract §2)
    private static final Pattern LAYER_ID_PATTERN =
        Pattern.compile("[a-z0-9][a-z0-9-]*");

    // displayName bound — a short label for help grouping; 64 chars is
    // generous for a layer name and bounds residency honestly
    private static final int MAX_DISPLAY_NAME_LENGTH = 64;

    /**
     * One registry entry — the declared layer identity plus its owner
     * metadata; exposed through {@link #snapshot()} so consumers
     * ({@code LayerOutput} style hints, {@code $ help}
     * display/ordering) can scan without widening the public surface.
     *
     * @param layerId the kebab-case layer id ({@code [a-z0-9][a-z0-9-]*})
     * @param displayName optional short label for {@code $ help} grouping;
     *        non-blank and at most {@value #MAX_DISPLAY_NAME_LENGTH}
     *        characters when present, else {@code null}
     * @param styleHint optional owner-declared default style (validated by
     *        {@code LayerOutput.isValidStyleSyntax}); {@code null} when the
     *        owner declares none
     */
    public record Descriptor(
        String layerId,
        String displayName,
        String styleHint
    ) {
    }

    // VARIABLES — keyed by layerId (LinkedHashMap = first-registration
    // order; upserts keep the original position)
    private final Map<String, Descriptor> DESCRIPTORS = new LinkedHashMap<>();

    // CONSTRUCTORS
    public LayerDescriptorRegistry() {
    }

    /**
     * Registers (or updates) a layer descriptor — UPSERT by
     * {@code layerId}: re-declaring an existing id replaces its metadata
     * in place (owner re-declaration is idempotent); a NEW id beyond
     * {@link #MAX_DESCRIPTORS} is an honest error. The descriptor's
     * {@code layerId} must be a non-blank kebab-case id, its
     * {@code displayName} (when present) non-blank and bounded, and its
     * {@code styleHint} (when present) a valid style per
     * {@code LayerOutput.isValidStyleSyntax} — any violation is an
     * honest {@code ERROR} result, never a partial write.
     *
     * @param descriptor the descriptor to register; must not be null
     * @return {@code ProcessingResult<Boolean>} — {@code true} on success
     */
    public synchronized ProcessingResult<Boolean> register(
        Descriptor descriptor
    ) {
        try {
            if (descriptor == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a layer descriptor: the descriptor must not be null.", false);

            String layerId = descriptor.layerId();

            if (layerId == null || layerId.isBlank()
                || !LAYER_ID_PATTERN.matcher(layerId).matches())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a layer descriptor: the layerId [" + layerId
                        + "] must be a non-blank kebab-case id ([a-z0-9][a-z0-9-]*).", false);

            String displayName = descriptor.displayName();

            if (displayName != null
                && (displayName.isBlank()
                    || displayName.length() > MAX_DISPLAY_NAME_LENGTH))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register layer descriptor [" + layerId
                        + "]: the displayName must be non-blank and at most ["
                        + MAX_DISPLAY_NAME_LENGTH + "] characters when present.", false);

            String styleHint = descriptor.styleHint();

            if (styleHint != null && !LayerOutput.isValidStyleSyntax(styleHint))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register layer descriptor [" + layerId
                        + "]: the styleHint [" + styleHint
                        + "] is not a valid style (see LayerOutput.isValidStyleSyntax).", false);

            boolean replacing = this.DESCRIPTORS.containsKey(layerId);

            if (!replacing && this.DESCRIPTORS.size() >= MAX_DESCRIPTORS)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register layer descriptor [" + layerId
                        + "]: the descriptor bound [" + MAX_DESCRIPTORS + "] is reached.", false);

            this.DESCRIPTORS.put(layerId, descriptor);

            return ProcessingResult.success(LogStatus.INFO,
                "Layer descriptor [" + layerId + "] was "
                    + (replacing ? "updated." : "registered."), true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while registering a layer descriptor.", e);
        }
    }

    /**
     * Drops tracking of the descriptor registered under
     * {@code layerId} WITHOUT touching the descriptor object itself —
     * a null/blank or unknown {@code layerId} is an honest error,
     * never a silent no-op.
     *
     * @param layerId the layer id to unregister; must be non-blank
     * @return {@code ProcessingResult<Boolean>} — {@code true} on success
     */
    public synchronized ProcessingResult<Boolean> unregister(
        String layerId
    ) {
        try {
            if (layerId == null || layerId.isBlank())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister a layer descriptor: the layerId must be a non-blank string.", false);

            if (this.DESCRIPTORS.remove(layerId) == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister layer descriptor [" + layerId + "]: no descriptor is registered under that layerId.", false);

            return ProcessingResult.success(LogStatus.INFO,
                "Layer descriptor [" + layerId + "] was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while unregistering a layer descriptor.", e);
        }
    }

    /**
     * Resolves the descriptor registered under {@code layerId}.
     *
     * @param layerId the layer id to look up; may be null
     * @return the registered {@link Descriptor}, or {@code null} when
     *         absent (or on internal failure — reads degrade honestly)
     */
    public synchronized Descriptor getDescriptor(
        String layerId
    ) {
        try {
            return layerId == null ? null : this.DESCRIPTORS.get(layerId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving a layer descriptor.", e);
            return null;
        }
    }

    /**
     * Whether a descriptor is registered under {@code layerId}.
     *
     * @param layerId the layer id to check; may be null
     * @return {@code true} when a descriptor exists under the id
     */
    public synchronized boolean contains(
        String layerId
    ) {
        try {
            return layerId != null && this.DESCRIPTORS.containsKey(layerId);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while checking a layer descriptor.", e);
            return false;
        }
    }

    /**
     * The number of registered descriptors (distinct layer ids).
     *
     * @return the live registration count; {@code 0} on internal failure
     */
    public synchronized int size() {
        try {
            return this.DESCRIPTORS.size();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while counting layer descriptors.", e);
            return 0;
        }
    }

    /**
     * A detached first-registration-ordered snapshot of every
     * registered descriptor — the {@code $ help} ordering and
     * {@code LayerOutput} hint-scan order; safe to iterate off-monitor.
     *
     * @return the descriptors in first-registration order; empty on
     *         internal failure
     */
    public synchronized List<Descriptor> snapshot() {
        try {
            return new ArrayList<>(this.DESCRIPTORS.values());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while snapshotting the layer descriptor registry.", e);
            return List.of();
        }
    }

    /**
     * Resolves the latched registry — the keyed additional module
     * {@link #ADDITIONAL_MODULE_KEY} ({@code "layer-output"}) via
     * {@code ModuleManager.getAdditionalModules}.
     *
     * <p>CONSUMERS MUST RESOLVE-FIRST, NEVER RE-LATCH: call this first
     * and only create + latch a registry when it returns {@code null} —
     * {@code ModuleManager.addAdditionalModule} silently refuses
     * duplicate keys, so latching when a registry already exists would
     * DROP the new descriptors silently.</p>
     *
     * @return the latched registry, or {@code null} when no consumer
     *         registered one (style-hint lookup and descriptor scans
     *         then treat the register as empty — the honest
     *         absent-module contract)
     */
    public static LayerDescriptorRegistry resolve() {
        try {
            Object module = ModuleManager.getAdditionalModules(ADDITIONAL_MODULE_KEY);

            return module instanceof LayerDescriptorRegistry registry ? registry : null;
        }
        catch (Exception e) {
            return null;
        }
    }
}
