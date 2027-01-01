package io.github.dp3510.core.config;
// java
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
// mvn
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// VarFileParserRegistry — the static, keyed registry of
// LxVarFileParserInt format parsers behind CoreVarBootstrap's file
// source (universal-app-config plan S2). Same registry discipline as
// ModuleRebuildRegistry / UiRebuildRegistry: mechanism is SDK
// infrastructure, formats are pluggable modules.
//
//   formatId    the --config-format= directive value ("conf",
//               "dotenv" [docker-compat alias], "json",
//               "properties", "txt", …)
//   extensions  the filename suffixes the parser claims for
//               EXTENSION INFERENCE when --config-format is absent —
//               each extension may be claimed by exactly ONE parser
//               (first registration wins nothing: a duplicate claim
//               is an honest registration error, never a silent
//               overwrite, so inference stays deterministic)
//
// Built-ins self-register in the static initializer: conf, json,
// properties, txt — plus the docker-compat "dotenv" format id over
// the SAME conf grammar claiming the legacy ".env" extension
// (docker .env/env_file presets are unchanged; builds use .conf). A consumer registers additional formats via
// register() during bootstrap; unregistration is deliberately absent
// — a live format is process-lifetime configuration.
//
// THREADING: every method is synchronized; lookups hand out the
// stateless parser instances which must themselves be thread-safe
// (contract on LxVarFileParserInt).
public final class VarFileParserRegistry {

    // CONSTANTS
    // declared residency bound DEFAULT — file formats are few; the
    // cap rejects pathological registration honestly. The EFFECTIVE
    // bound is the VARIABLES_MAX_FILE_PARSERS knob on the latched
    // VariablesConfigurationsModule (absent-module default = this
    // constant), resolved lazily at registration time so a
    // "$ var-set" + "$ rb-modules" cycle applies to later
    // registrations
    public static final int MAX_VAR_FILE_PARSERS = 32;

    // VARIABLES — formatId -> parser; extension (lowercase, leading
    // dot) -> formatId. LinkedHashMap = deterministic iteration
    private static final Map<String, LxVarFileParserInt> PARSERS = new LinkedHashMap<>();
    private static final Map<String, String> EXTENSIONS = new LinkedHashMap<>();

    static {
        // built-ins — valid by construction; registration failures
        // here would be a programming defect, surfaced by tests
        registerUnchecked(new DotConfVarFileParser(), ".conf");
        // docker-compat alias — identical grammar, legacy id/extension
        registerUnchecked(new DotConfVarFileParser("dotenv"), ".env");
        registerUnchecked(new JsonVarFileParser(), ".json");
        registerUnchecked(new PropertiesVarFileParser(), ".properties");
        registerUnchecked(new TxtVarFileParser(), ".txt");
    }

    private VarFileParserRegistry() { }

    // REGISTRATION — identity-checked: re-registering the SAME parser
    // instance under its own formatId is a warning-level no-op
    // rejection; a DIFFERENT parser under an existing formatId or an
    // already-claimed extension is an honest error (no silent
    // overwrite of a live format).
    public static synchronized ProcessingResult<Boolean> register(
        LxVarFileParserInt parser,
        String... extensions
    ) {
        try {
            if (parser == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a null variable-file parser.");

            String formatId = parser.formatId();
            if (formatId == null || formatId.isBlank())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a variable-file parser without a format id.");

            LxVarFileParserInt existing = PARSERS.get(formatId);
            if (existing != null) {
                if (existing == parser)
                    return ProcessingResult.error(LogStatus.WARNING,
                        "The variable-file parser [" + formatId
                            + "] is already registered.");

                return ProcessingResult.error(LogStatus.ERROR,
                    "A different variable-file parser is already registered under ["
                        + formatId + "].");
            }

            int maxFileParsers = fetchMaxFileParsersBound();
            if (PARSERS.size() >= maxFileParsers)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The variable-file parser registry is full ["
                        + maxFileParsers + " formats].");

            // validate every claimed extension BEFORE mutating — a
            // rejected registration leaves no partial claims behind
            if (extensions != null) {
                for (String raw : extensions) {
                    if (raw == null || raw.isBlank())
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Cannot register [" + formatId
                                + "] with a blank file extension.");

                    String extension = normalizeExtension(raw);
                    String owner = EXTENSIONS.get(extension);
                    if (owner != null && !owner.equals(formatId))
                        return ProcessingResult.error(LogStatus.ERROR,
                            "The file extension [" + extension + "] is already"
                                + " claimed by the variable-file parser [" + owner + "].");
                }
            }

            PARSERS.put(formatId, parser);

            if (extensions != null) {
                for (String raw : extensions)
                    EXTENSIONS.put(normalizeExtension(raw), formatId);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The variable-file parser [" + formatId + "] was registered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while registering a variable-file parser.", e);
        }
    }

    // LOOKUP — by explicit --config-format id; null when unknown
    public static synchronized LxVarFileParserInt find(
        String formatId
    ) {
        if (formatId == null)
            return null;

        return PARSERS.get(formatId.trim().toLowerCase(java.util.Locale.ROOT));
    }

    // LOOKUP — by filename extension for --config-format inference;
    // null when no registered parser claims the suffix
    public static synchronized LxVarFileParserInt findForFileName(
        String fileName
    ) {
        if (fileName == null)
            return null;

        String lower = fileName.toLowerCase(java.util.Locale.ROOT);

        // longest claimed extension wins so ".tar.conf"-style compound
        // suffixes resolve deterministically regardless of
        // registration order
        String best = null;
        for (String extension : EXTENSIONS.keySet()) {
            if (!lower.endsWith(extension))
                continue;

            if (best == null || extension.length() > best.length())
                best = extension;
        }

        return best == null ? null : PARSERS.get(EXTENSIONS.get(best));
    }

    // LOOKUP — every registered format id (sorted, deterministic —
    // used by directive validation and diagnostics)
    public static synchronized Set<String> formatIds() {
        return java.util.Collections.unmodifiableSet(
            new TreeSet<>(PARSERS.keySet()));
    }

    // LOOKUP — registered parser count (diagnostics/tests)
    public static synchronized int size() {
        return PARSERS.size();
    }

    // INTERNALS

    // the EFFECTIVE residency bound — the latched
    // VariablesConfigurationsModule knob with the absent-module
    // default (MAX_VAR_FILE_PARSERS). The getter is peek-based and
    // never constructs the registry, so bootstrap-time and
    // static-init registrations observe the default honestly
    private static int fetchMaxFileParsersBound() {
        try {
            return Math.max(1,
                ModuleManager.getVariablesConfigurations().VARIABLES_MAX_FILE_PARSERS);
        }
        catch (Exception e) {
            return MAX_VAR_FILE_PARSERS;
        }
    }

    private static void registerUnchecked(
        LxVarFileParserInt parser,
        String... extensions
    ) {
        PARSERS.put(parser.formatId(), parser);

        if (extensions != null) {
            for (String raw : extensions)
                EXTENSIONS.put(normalizeExtension(raw), parser.formatId());
        }
    }

    private static String normalizeExtension(
        String raw
    ) {
        String trimmed = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return trimmed.startsWith(".") ? trimmed : "." + trimmed;
    }
}
