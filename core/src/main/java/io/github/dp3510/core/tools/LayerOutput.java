package io.github.dp3510.core.tools;
// java
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.core.LayerDescriptorRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.modules.TerminalConfigurationsModule;
import io.github.dp3510.core.terminal.tools.AnsiText;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Layer-aware terminal output styling — the SINGLE public entry point for
 * layer identity resolution and layer&rarr;SGR style resolution
 * (plan/layer-colored-output sections/api-contract.md). LAYER-AGNOSTIC by
 * contract: core ships ZERO consumer layer names — every layer id is either
 * DECLARED by its owner (command {@code fetchCommandLayer} /
 * {@link LayerDescriptorRegistry} styleHint / {@code .conf} manifest dir) or
 * GENERICALLY INFERRED from the package namespace; anything else falls back
 * to the deterministic auto-palette.
 *
 * <p>Style precedence per call (api-contract &sect;3 — THE contract):
 * <ol>
 *   <li>{@code TERMINAL_OUTPUT_STYLING_ENABLED=false} &rarr; plain text
 *       everywhere</li>
 *   <li>layerId null/blank &rarr; {@code TERMINAL_OUTPUT_UNCLAIMED_STYLE}</li>
 *   <li>{@code TERMINAL_OUTPUT_LAYER_STYLES} CSV hit &rarr; configured style
 *       (operator override — highest precedence, can target ANY id)</li>
 *   <li>{@link LayerDescriptorRegistry} styleHint for the id (owner-declared
 *       default; absent registry &rarr; skip honestly)</li>
 *   <li>layerId {@code "core"} &rarr; built-in {@code "cyan"} (covers
 *       absent-registry prints)</li>
 *   <li>layerId {@code "app"}/{@code "unknown"} &rarr; unclaimed style</li>
 *   <li>every other id &rarr; {@code AUTO_PALETTE[floorMod(layerId.hashCode(), 12)]}
 *       — {@code String.hashCode()} is spec-stable, so the same id renders the
 *       same style in every run/process; collisions are possible (12 slots),
 *       rare, harmless and always CSV-overridable</li>
 * </ol>
 *
 * <p>SGR safety: style strings are validated against a fixed whitelist and
 * emitted through a fixed SGR table only — config/descriptor text never
 * reaches the terminal raw (injection-proof by construction), and no
 * cursor/erase sequences are ever produced.
 *
 * @since 2.1.0
 */
public final class LayerOutput {

    // VARIABLES — layer-id vocabulary (kebab-case strings; the ONLY ids core
    // names are the generic buckets — every other id is declared or inferred)
    private static final String LAYER_CORE = "core";
    private static final String LAYER_APP = "app";
    private static final String LAYER_UNKNOWN = "unknown";
    private static final String CORE_PACKAGE = "io.github.dp3510.core";
    private static final String DP3510_PACKAGE_PREFIX = "io.github.dp3510.";

    // the 12-style append-only auto-palette (api-contract §3 step 7 —
    // APPEND-ONLY: never reorder or remove entries, consumers may already
    // rely on the stable id->style mapping)
    private static final String[] AUTO_PALETTE = {
        "red", "green", "yellow", "blue", "magenta", "cyan", "white",
        "red+bold", "green+bold", "yellow+bold", "blue+bold", "magenta+bold"
    };

    // style grammar — IDENTICAL to the TerminalConfigurationsModuleBuilder
    // validators (plan/layer-colored-output sections/config-knobs.md):
    // style := component ("+" component)* where component is one whitelisted
    // color OR one whitelisted flag — at most one color, no duplicate flags,
    // every component non-empty. Case-insensitive; the canonical stored form
    // is lowercase. Keep this whitelist in sync with the builder's — both
    // sides of the knob boundary must accept exactly the same grammar.
    private static final Set<String> STYLE_COLORS = Set.of(
        "default", "black", "red", "green", "yellow", "blue", "magenta", "cyan", "white", "gray");
    private static final Set<String> STYLE_FLAGS = Set.of(
        "bold", "dim", "italic", "underline");

    // fixed style->SGR whitelist tables — the ONLY path from a style string
    // to terminal bytes. "default" maps to NO code by design; flag emission
    // order is the canonical bold,dim,italic,underline regardless of the
    // order the flags appear in the style string.
    private static final Map<String, String> COLOR_SGR = new LinkedHashMap<>();
    private static final Map<String, String> FLAG_SGR = new LinkedHashMap<>();

    static {
        COLOR_SGR.put("default", "");
        COLOR_SGR.put("black", AnsiText.BLACK);
        COLOR_SGR.put("red", AnsiText.RED);
        COLOR_SGR.put("green", AnsiText.GREEN);
        COLOR_SGR.put("yellow", AnsiText.YELLOW);
        COLOR_SGR.put("blue", AnsiText.BLUE);
        COLOR_SGR.put("magenta", AnsiText.MAGENTA);
        COLOR_SGR.put("cyan", AnsiText.CYAN);
        COLOR_SGR.put("white", AnsiText.WHITE);
        COLOR_SGR.put("gray", AnsiText.GRAY);

        FLAG_SGR.put("bold", AnsiText.BOLD);
        FLAG_SGR.put("dim", AnsiText.DIM);
        FLAG_SGR.put("italic", AnsiText.ITALIC);
        FLAG_SGR.put("underline", AnsiText.UNDERLINE);
    }

    // palette cache — FIRST static mutable state in tools/: a synchronized
    // SINGLE-SLOT holder keyed on module IDENTITY (==), per api-contract §3.
    // A ConcurrentHashMap is wrong here: the cached value is one parsed CSV
    // snapshot per effective TerminalConfigurationsModule instance, and a
    // rebuilt module (new instance, same content) MUST trigger a reparse.
    // The absent-module path resolves to DEFAULT_MODULE — a static final
    // SINGLETON, never a fresh new ...() per call — so == identity stays
    // stable and the cache does not reparse on every print.
    private static final Object STYLE_CACHE_LOCK = new Object();
    private static final TerminalConfigurationsModule DEFAULT_MODULE =
        new TerminalConfigurationsModule();
    private static TerminalConfigurationsModule cachedModule;
    private static Map<String, String> cachedStyles;

    // CONSTRUCTORS
    private LayerOutput(

    ) {

    }

    // IDENTITY — generic resolution (api-contract §1). Declared ids win over
    // inference; until a command/registry declares one, the package rule is
    // the honest provenance signal.

    /**
     * Resolves the layer id of a command (or any owner object) to the
     * kebab-case layer vocabulary.
     *
     * <p>DECLARED-id branch FIRST (api-contract §1/§6/§7): an
     * {@link LxCommandInt} whose {@code fetchCommandLayer()} returns a
     * non-blank id is resolved to that id VERBATIM — the owner's
     * declaration beats package inference (delegating wrappers,
     * foreign namespaces, manifest-id alignment). A null/blank
     * declaration — the default — falls through to the generic
     * package-inference path; a throwing override degrades to
     * inference honestly rather than failing the print path.</p>
     *
     * @param command the command/owner object; may be null
     * @return the resolved layer id; {@code "unknown"} when unresolvable
     */
    public static String resolveCommand(
        Object command
    ) {
        try {
            if (command == null)
                return LAYER_UNKNOWN;

            // declared-id branch (api-contract §1 channel 1): a
            // non-blank LxCommandInt.fetchCommandLayer() wins verbatim;
            // null/blank/absent keeps the generic package rule
            if (command instanceof LxCommandInt commandInt) {
                try {
                    String declared = commandInt.fetchCommandLayer();
                    if (declared != null && !declared.isBlank())
                        return declared;
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.EXCEPTION,
                        "Exception while fetching the declared layer of ["
                            + command.getClass().getName() + "]; falling back to package inference.", e);
                }
            }

            return resolvePackageName(command.getClass().getPackageName());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the layer of ["
                    + (command == null ? "null" : command.getClass().getName()) + "].", e);
            return LAYER_UNKNOWN;
        }
    }

    /**
     * Generic package-to-layer rule (api-contract §1.2) — LAYER-AGNOSTIC:
     * <ul>
     *   <li>{@code io.github.dp3510.core[.*]} → {@code "core"}</li>
     *   <li>{@code io.github.dp3510.<seg>[.*]} → {@code <seg>} with
     *       {@code '_'}→{@code '-'} (first segment only)</li>
     *   <li>any other package → {@code "app"} (foreign/L2 namespace)</li>
     *   <li>null/blank/exception → {@code "unknown"}</li>
     * </ul>
     * Per-provenance divergence is BY DESIGN: a package-inferred id may
     * legitimately differ from the same owner's manifest-dir id; owners
     * align them via declaration, operators may style both ids.
     *
     * @param packageName the Java package name; may be null
     * @return the inferred layer id
     */
    public static String resolvePackageName(
        String packageName
    ) {
        try {
            if (packageName == null || packageName.isBlank())
                return LAYER_UNKNOWN;

            if (packageName.equals(CORE_PACKAGE)
                || packageName.startsWith(CORE_PACKAGE + "."))
                return LAYER_CORE;

            if (packageName.startsWith(DP3510_PACKAGE_PREFIX)) {
                String remainder = packageName.substring(DP3510_PACKAGE_PREFIX.length());
                int separator = remainder.indexOf('.');
                String segment = separator < 0 ? remainder : remainder.substring(0, separator);

                if (!segment.isEmpty())
                    return segment.replace('_', '-');
            }

            return LAYER_APP;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the layer for package [" + packageName + "].", e);
            return LAYER_UNKNOWN;
        }
    }

    /**
     * Manifest-path layer resolution (api-contract §1.1 channel 3): the
     * first {@code '/'}-segment of a {@code .conf} manifest path IS the
     * owner's declared layer dir ({@code core/}, {@code <appName>/}, …).
     *
     * @param manifestFile the manifest-relative file path (e.g.
     *        {@code "core/terminal.conf"}); may be null
     * @return the first path segment, or {@code null} when the path has no
     *         usable leading segment (callers treat null as unclaimed)
     */
    public static String resolveManifestPathLayer(
        String manifestFile
    ) {
        try {
            if (manifestFile == null || manifestFile.isBlank())
                return null;

            int separator = manifestFile.indexOf('/');
            if (separator <= 0)
                return null;

            String segment = manifestFile.substring(0, separator);
            return segment.isBlank() ? null : segment;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the manifest layer of [" + manifestFile + "].", e);
            return null;
        }
    }

    // STYLE — grammar + resolution

    /**
     * Grammar + whitelist check for a single style value — the SAME
     * grammar {@code TerminalConfigurationsModuleBuilder} enforces on the
     * {@code TERMINAL_OUTPUT_*} knobs: {@code style := component
     * ("+" component)*}, component ∈ whitelisted color ∪ whitelisted flag,
     * at most one color, no duplicate flags, case-insensitive.
     *
     * @param style the style string; may be null
     * @return {@code true} when the style is syntactically valid
     */
    public static boolean isValidStyleSyntax(
        String style
    ) {
        try {
            return normalizeStyle(style) != null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while validating the style [" + style + "].", e);
            return false;
        }
    }

    /**
     * Whether layer styling is enabled process-wide
     * ({@code TERMINAL_OUTPUT_STYLING_ENABLED}, default {@code true}).
     * Resolves {@code TerminalConfigurationsModule} lazily per call;
     * absent module → the shared defaults instance.
     *
     * @return {@code true} when layer styling is on
     */
    public static boolean isStylingEnabled() {
        try {
            return resolveConfigurationsModule().TERMINAL_OUTPUT_STYLING_ENABLED;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the output-styling toggle.", e);
            return false;
        }
    }

    /**
     * Resolves the SGR prefix for a layer id through the full precedence
     * chain (api-contract §3): disabled → {@code ""}; null/blank →
     * unclaimed; CSV hit → configured; descriptor styleHint → hint;
     * {@code "core"} → {@code cyan}; {@code "app"}/{@code "unknown"} →
     * unclaimed; every other id → deterministic auto-palette.
     *
     * @param layerId the resolved layer id; may be null
     * @return the SGR escape prefix (possibly empty — e.g. style
     *         {@code "default"} emits no code), never null
     */
    public static String fetchStyleSgr(
        String layerId
    ) {
        try {
            TerminalConfigurationsModule module = resolveConfigurationsModule();
            if (!module.TERMINAL_OUTPUT_STYLING_ENABLED)
                return "";

            Map<String, String> layerStyles = fetchCachedLayerStyles(module);
            return styleToSgr(resolveStyle(layerId, module, layerStyles));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the style of layer [" + layerId + "].", e);
            return "";
        }
    }

    /**
     * Applies a layer's resolved style to text: {@code SGR-codes + text +
     * ESC[0m}. Returns {@code text} unchanged when styling is disabled or
     * the resolved style emits no code (e.g. {@code "default"}); a null
     * {@code text} renders as the empty string.
     *
     * @param layerId the resolved layer id; may be null (unclaimed style)
     * @param text the text to style; may be null
     * @return the styled text, ANSI-safe for table-cell and decorated-title
     *         paths (SGR sequences are zero-width for
     *         {@code AnsiText.fetchVisibleLength})
     */
    public static String applyStyle(
        String layerId,
        String text
    ) {
        try {
            String safeText = text == null ? "" : text;
            String sgr = fetchStyleSgr(layerId);

            if (sgr.isEmpty())
                return safeText;

            return sgr + safeText + AnsiText.RESET;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying the style of layer [" + layerId + "] to text.", e);
            return text == null ? "" : text;
        }
    }

    // INTERNAL — module + cache

    // effective TerminalConfigurationsModule: the latched typed module, or
    // the stable DEFAULT_MODULE sentinel when absent (F3 — the sentinel
    // keeps == identity stable so the style cache never reparses per print)
    private static TerminalConfigurationsModule resolveConfigurationsModule() {
        TerminalConfigurationsModule module =
            ModuleManager.getModule(TerminalConfigurationsModule.class);
        return module == null ? DEFAULT_MODULE : module;
    }

    // single-slot identity-keyed cache: reparse ONLY when the effective
    // module instance changed (a rebuilt module is a new instance → the
    // next print picks up the new values automatically — no latch, no
    // reloader; config-knobs.md "Reload / latency")
    private static Map<String, String> fetchCachedLayerStyles(
        TerminalConfigurationsModule module
    ) {
        synchronized (STYLE_CACHE_LOCK) {
            if (module != cachedModule) {
                cachedModule = module;
                cachedStyles = parseLayerStyles(module.TERMINAL_OUTPUT_LAYER_STYLES);
            }

            return cachedStyles;
        }
    }

    // parse the canonical "layer=style,layer=style" CSV into a lookup map;
    // defensive — the builder guarantees canonical input, but hand-built
    // module instances (tests, future callers) may carry anything, so
    // malformed entries are skipped rather than failing the print path
    private static Map<String, String> parseLayerStyles(
        String csv
    ) {
        Map<String, String> styles = new LinkedHashMap<>();

        if (csv == null || csv.isBlank())
            return styles;

        for (String entry : csv.split(",", -1)) {
            int separator = entry.indexOf('=');
            if (separator <= 0 || separator == entry.length() - 1)
                continue;

            String layer = entry.substring(0, separator).trim();
            String style = entry.substring(separator + 1).trim();

            if (!layer.isEmpty() && !style.isEmpty())
                styles.put(layer, style);
        }

        return styles;
    }

    // the §3 precedence chain — returns the winning STYLE STRING (not SGR);
    // styleToSgr performs the whitelist emission
    private static String resolveStyle(
        String layerId,
        TerminalConfigurationsModule module,
        Map<String, String> layerStyles
    ) {
        // 2. null/blank layerId -> caller-visible unclaimed bucket
        if (layerId == null || layerId.isBlank())
            return module.TERMINAL_OUTPUT_UNCLAIMED_STYLE;

        // 3. operator CSV override — highest precedence, any id
        String configured = layerStyles.get(layerId);
        if (configured != null)
            return configured;

        // 4. owner-declared descriptor styleHint (below CSV, above all
        //    fallbacks) — LayerDescriptorRegistry.resolve() is the
        //    keyed "layer-output" additional module; an absent registry
        //    or absent descriptor yields no hint honestly, and a
        //    registered-but-invalid hint is ignored the same way so a
        //    bad declaration can never emit bytes
        String hint = fetchDescriptorStyleHint(layerId);
        if (hint != null && isValidStyleSyntax(hint))
            return hint;

        // 5. core built-in — covers absent-registry / pre-seed prints
        //    (normally redundant with core's seeded descriptor — the
        //    CSV entry "core=cyan" is the shipped default anyway)
        if (LAYER_CORE.equals(layerId))
            return "cyan";

        // 6. generic buckets -> unclaimed style. A registered descriptor
        //    for these ids still wins at step 4 — declared beats fallback.
        if (LAYER_APP.equals(layerId) || LAYER_UNKNOWN.equals(layerId))
            return module.TERMINAL_OUTPUT_UNCLAIMED_STYLE;

        // 7. deterministic auto-palette — spec-stable String.hashCode(),
        //    floorMod keeps the index in [0,12) for negative hashes
        return AUTO_PALETTE[Math.floorMod(layerId.hashCode(), AUTO_PALETTE.length)];
    }

    // descriptor styleHint lookup for the precedence chain — scans the
    // latched LayerDescriptorRegistry (keyed "layer-output" additional
    // module) snapshot for layerId and returns its styleHint, or null
    // when the registry/descriptor/hint is absent (callers treat null
    // as "no hint" and the chain falls through honestly). Package-
    // private so tests can exercise the seam without widening the
    // public surface.
    static String fetchDescriptorStyleHint(
        String layerId
    ) {
        try {
            if (layerId == null || layerId.isBlank())
                return null;

            LayerDescriptorRegistry registry = LayerDescriptorRegistry.resolve();

            if (registry == null)
                return null;

            for (LayerDescriptorRegistry.Descriptor descriptor : registry.snapshot()) {
                if (layerId.equals(descriptor.layerId()))
                    return descriptor.styleHint();
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the descriptor style hint of layer [" + layerId + "].", e);
            return null;
        }
    }

    // style string -> SGR prefix through the fixed whitelist tables only.
    // The style is normalized first (same grammar as the knob validators),
    // so every emitted byte comes from COLOR_SGR/FLAG_SGR — config or
    // descriptor text can never reach the terminal raw.
    private static String styleToSgr(
        String style
    ) {
        String normalized = normalizeStyle(style);
        if (normalized == null)
            return "";

        StringBuilder sgr = new StringBuilder();
        Set<String> flags = new LinkedHashSet<>();
        boolean colorEmitted = false;

        for (String component : normalized.split("\\+", -1)) {
            String colorSgr = COLOR_SGR.get(component);
            if (colorSgr != null && !colorEmitted) {
                sgr.append(colorSgr);
                colorEmitted = true;
                continue;
            }

            if (FLAG_SGR.containsKey(component))
                flags.add(component);
        }

        // canonical flag order bold,dim,italic,underline regardless of the
        // order the flags appear in the style string
        for (Map.Entry<String, String> flag : FLAG_SGR.entrySet()) {
            if (flags.contains(flag.getKey()))
                sgr.append(flag.getValue());
        }

        return sgr.toString();
    }

    // normalize a single style value — grammar identical to the
    // TerminalConfigurationsModuleBuilder.normalizeStyle copy (kept private
    // on both sides deliberately: the knob boundary validates at build time,
    // this side re-validates defensively at emission time). Returns the
    // canonical lowercase "+"-joined form, or null on any violation.
    private static String normalizeStyle(
        String raw
    ) {
        if (raw == null || raw.isBlank())
            return null;

        boolean colorSeen = false;
        Set<String> flagsSeen = new LinkedHashSet<>();
        StringBuilder normalized = new StringBuilder();

        for (String component : raw.split("\\+", -1)) {
            String token = component.trim().toLowerCase(Locale.ROOT);

            if (token.isEmpty())
                return null;

            if (STYLE_COLORS.contains(token)) {
                if (colorSeen)
                    return null;
                colorSeen = true;
            }
            else if (STYLE_FLAGS.contains(token)) {
                if (!flagsSeen.add(token))
                    return null;
            }
            else
                return null;

            if (normalized.length() > 0)
                normalized.append('+');
            normalized.append(token);
        }

        return normalized.length() == 0 ? null : normalized.toString();
    }
}
