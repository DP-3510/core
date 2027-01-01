package io.github.dp3510.core.config;
// java
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
// mvn
// own
import io.github.dp3510.core.interfaces.variables.LxVarFileParserInt;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// CoreVarBootstrap — the LEVEL-0/LEVEL-1 var RESOLUTION ENGINE of
// the universal-app-config plan (step S2): the single entry point an
// L2 main(String[]) hands its raw arguments to BEFORE any starter
// runs. It parses RESOLVER DIRECTIVES (--config-*) first, resolves
// the active sources — OS process variables, app file layers
// (DotConfSpec two-layer overlay + --config-manifest-listed files +
// explicit --config-file entries through the LxVarFileParserInt SPI)
// and --KEY=VALUE arguments —
// into ONE unified LxVariablesInt behind the precedence chain, and
// returns it for the app to hand to the starter chain EXACTLY like
// the pre-engine DotConfOverlay.resolveOverlay seam: the starter
// publishes it via ModuleManager.setVariables during bootstrap.
//
//   CONTRACT FOR APPS (S5 wires every main()):
//       public static void main(String[] args) {
//           ProcessingResult<LxVariablesInt> vars =
//               CoreVarBootstrap.process(args, APP_DOTCONF_SPEC);
//           if (vars == null || !vars.getSuccess()) { /* honest boot
//               failure — never start on unresolved config */ }
//           new L2AppStarter(vars.getData()).processingWithResult();
//       }
//   Spec-less apps call process(args) — env-only unless directives
//   activate file/args sources. NO arguments at all reproduces
//   today's behavior byte-for-byte: OS variables only.
//
//   DIRECTIVE VOCABULARY (LEVEL 0 — meta-config, consumed by the
//   resolver, NEVER variables):
//     --config-source=env|file|args|both|all|<csv>  active sources
//                                                  (default: env)
//     --config-file=<name>[,<name>...]              repeatable; the
//                                                  files to load
//     --config-manifest=<path>                      repeatable; ONE
//                                                  line-based manifest
//                                                  file per occurrence
//                                                  (never csv) — every
//                                                  non-blank,
//                                                  non-'#' line is ONE
//                                                  file spec, loaded
//                                                  BEFORE the spec
//                                                  overlay and the
//                                                  --config-file
//                                                  entries
//     --config-format=<id>[,<id>...]                repeatable;
//                                                  registered parser
//                                                  ids (empty =
//                                                  extension inference)
//     --config-dir=<path>                           base dir for
//                                                  relative file specs
//     --config-path=relative|absolute               relative (default)
//                                                  resolves under
//                                                  --config-dir/cwd;
//                                                  absolute resolves
//                                                  against cwd directly
//     --config-fallback=on|off                      degrade-with-
//                                                  WARNING vs honest
//                                                  failure (default off)
//     --config-order=<csv>                          precedence chain,
//                                                  HIGHEST first;
//                                                  must be a
//                                                  permutation of the
//                                                  active sources
//                                                  (default: args,file,
//                                                  env filtered to
//                                                  active sources —
//                                                  env is the fallback
//                                                  layer)
//   Any other token starting with "--config" is an UNKNOWN directive
//   and fails honestly — the namespace is core-reserved. Non-directive
//   arguments are APP arguments: only "--KEY=VALUE" pairs become vars,
//   and only when the args source is active; everything else is left
//   for the app untouched.
//
//   HONEST FAILURE: unknown/malformed directives, invalid source or
//   order sets, unparsable --KEY=VALUE arg keys, duplicate arg keys,
//   missing/unreadable manifests or files and within-file duplicate
//   keys are all ERROR results; cross-file duplicate keys resolve
//   latest-wins with a WARNING only when the VALUES DIFFER
//   (identical-value duplicates merge silently). --config-fallback=on degrades
//   FILE-source failures only (the offending file — or the whole spec
//   overlay — is skipped with a WARNING); directive and argument
//   errors stay fatal — a typo'd meta-config must never silently
//   change resolution semantics.
//
//   PRECEDENCE/PROVENANCE: sources merge highest→lowest per
//   --config-order; the first writer of a key wins. Winners from file
//   layers mark fetchFileLayerKeys ("file" in $ var), winners from
//   args mark fetchArgLayerKeys ("arg"), process-variable winners
//   stay genuinely system-sourced. Declared secret var keys are
//   never injected from file layers (secret-zero s4); arg-supplied
//   secret keys follow the documented withAll runtime-override
//   residual. File values are never logged — counts only.
//
//   IN-TREE-ONLY: no implicit filesystem root is consulted — without
//   --config-dir/--config-file there is no file access at all; the
//   DotConfSpec dir sysprops keep their existing in-tree contract.
//   Explicit directives may point anywhere — the operator's own
//   choice, same as -D launcher seams.
//
// THREADING: process() is a pure function of its inputs plus
// System.getenv()/sysprops — safe to call from any lane; it mutates
// no shared state (the publish step belongs to the starter).
public final class CoreVarBootstrap {

    // CONSTANTS
    // the core-reserved directive namespace — "--config" itself and
    // every "--config-*" token is meta-config, never an app arg
    public static final String DIRECTIVE_PREFIX = "--config";

    // the var that supplies the DEFAULT precedence chain when
    // --config-order is absent — resolved from the ACTIVE args/env
    // layers only (args first, env as fallback), never from file
    // layers; the latched VariablesConfigurationsModule carries the
    // same var for $ var-stats
    public static final String PRECEDENCE_ORDER_VAR =
        "VARIABLES_PRECEDENCE_ORDER";

    private static final String SOURCE_ENV = "env";
    private static final String SOURCE_FILE = "file";
    private static final String SOURCE_ARGS = "args";

    private static final List<String> KNOWN_SOURCES =
        List.of(SOURCE_ENV, SOURCE_FILE, SOURCE_ARGS);

    // canonical default precedence, HIGHEST first — filtered to the
    // active sources when --config-order is absent. args on top
    // (explicit invocation beats everything), file above env
    // (consumer-declared config beats the OS-environment fallback —
    // env fills only keys no consumer source set)
    private static final List<String> DEFAULT_ORDER =
        List.of(SOURCE_ARGS, SOURCE_FILE, SOURCE_ENV);

    private static final Pattern ARG_KEY_PATTERN =
        Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    // VARIABLES — the LAST SUCCESSFUL resolution's report: sources,
    // effective precedence order and the consulted config file
    // locations, for "$ var-stats". Cleared at the start of every
    // resolve() and set only on success, so a failed bootstrap never
    // leaves a stale report and an env-only JVM (process() never
    // called) reports honestly INACTIVE. Same volatile-latch
    // discipline as RuntimeConfFile.
    private static volatile VarBootstrapReport report;

    private CoreVarBootstrap() { }

    // PROCESS — the app entry point: raw main() args + optional app
    // DotConfSpec -> the resolved unified variables. The result is
    // handed to the starter chain (never published here — the
    // starter owns ModuleManager.setVariables during bootstrap).
    public static ProcessingResult<LxVariablesInt> process(
        String[] args
    ) {
        return process(args, null);
    }

    public static ProcessingResult<LxVariablesInt> process(
        String[] args,
        DotConfSpec spec
    ) {
        return resolve(args, spec, null, null);
    }

    // REPORT — the latched VarBootstrapReport of the last SUCCESSFUL
    // resolve, or null when bootstrap never ran / last failed (the
    // "$ var-stats" observability seam; paths and source names only,
    // never values)
    public static VarBootstrapReport resolveReport() {
        return report;
    }

    // RESET — test seam: drops the latch entirely so hermetic tests
    // never inherit a report from an earlier bootstrap
    public static void resetReport() {
        report = null;
    }

    // PARSE — directive parsing/validation exposed for diagnostics
    // and hermetic tests; resolution consumes the same result.
    public static ProcessingResult<VarBootstrapDirectives> parseDirectives(
        String[] args
    ) {
        try {
            Set<String> sources = null;
            List<String> files = new ArrayList<>();
            List<String> manifests = new ArrayList<>();
            Set<String> formats = new LinkedHashSet<>();
            String configDir = null;
            boolean absolutePaths = false;
            boolean fallback = false;
            List<String> order = null;

            boolean seenSource = false;
            boolean seenDir = false;
            boolean seenPath = false;
            boolean seenFallback = false;
            boolean seenOrder = false;

            if (args != null) {
                for (String arg : args) {
                    if (arg == null || !isDirective(arg))
                        continue;

                    int equals = arg.indexOf('=');
                    String head = equals < 0 ? arg : arg.substring(0, equals);
                    String value = equals < 0 ? null : arg.substring(equals + 1);
                    // "--config" bare and "--config-" yield an empty
                    // name -> the default branch reports the unknown
                    // directive honestly (never a substring crash)
                    String name = head.length() > DIRECTIVE_PREFIX.length() + 1
                        ? head.substring(DIRECTIVE_PREFIX.length() + 1)
                        : "";

                    switch (name) {
                        case "source" -> {
                            if (seenSource)
                                return directiveError("--config-source was given more than once.");
                            seenSource = true;

                            ProcessingResult<Set<String>> parsed = parseSourceList(value);
                            if (parsed == null || !parsed.getSuccess())
                                return directiveError(parsed != null && parsed.getMessage() != null
                                    ? parsed.getMessage() : "invalid --config-source value.");

                            sources = parsed.getData();
                        }
                        case "file" -> {
                            ProcessingResult<List<String>> parsed = parseFileList(value);
                            if (parsed == null || !parsed.getSuccess())
                                return directiveError(parsed != null && parsed.getMessage() != null
                                    ? parsed.getMessage() : "invalid --config-file value.");

                            files.addAll(parsed.getData());
                        }
                        case "manifest" -> {
                            // repeatable, ONE manifest path per
                            // occurrence — the value is a single
                            // path, never a csv list
                            if (value == null || value.isBlank())
                                return directiveError(
                                    "--config-manifest requires a non-blank path.");

                            manifests.add(value.trim());
                        }
                        case "format" -> {
                            ProcessingResult<Set<String>> parsed = parseFormatList(value);
                            if (parsed == null || !parsed.getSuccess())
                                return directiveError(parsed != null && parsed.getMessage() != null
                                    ? parsed.getMessage() : "invalid --config-format value.");

                            formats.addAll(parsed.getData());
                        }
                        case "dir" -> {
                            if (seenDir)
                                return directiveError("--config-dir was given more than once.");
                            seenDir = true;

                            if (value == null || value.isBlank())
                                return directiveError("--config-dir requires a non-blank path.");

                            configDir = value.trim();
                        }
                        case "path" -> {
                            if (seenPath)
                                return directiveError("--config-path was given more than once.");
                            seenPath = true;

                            if ("relative".equals(value))
                                absolutePaths = false;
                            else if ("absolute".equals(value))
                                absolutePaths = true;
                            else
                                return directiveError(
                                    "--config-path must be [relative] or [absolute], got ["
                                        + (value == null ? "<none>" : value) + "].");
                        }
                        case "fallback" -> {
                            if (seenFallback)
                                return directiveError("--config-fallback was given more than once.");
                            seenFallback = true;

                            if ("on".equals(value))
                                fallback = true;
                            else if ("off".equals(value))
                                fallback = false;
                            else
                                return directiveError(
                                    "--config-fallback must be [on] or [off], got ["
                                        + (value == null ? "<none>" : value) + "].");
                        }
                        case "order" -> {
                            if (seenOrder)
                                return directiveError("--config-order was given more than once.");
                            seenOrder = true;

                            ProcessingResult<List<String>> parsed = parseOrderList(value);
                            if (parsed == null || !parsed.getSuccess())
                                return directiveError(parsed != null && parsed.getMessage() != null
                                    ? parsed.getMessage() : "invalid --config-order value.");

                            order = parsed.getData();
                        }
                        default -> {
                            return directiveError(
                                "Unknown bootstrap directive [" + head
                                    + "]; the --config-* namespace is reserved by core.");
                        }
                    }
                }
            }

            if (sources == null)
                sources = Set.of(SOURCE_ENV);

            // ORDER — explicit --config-order must name each active
            // source exactly once (a permutation); the default is the
            // canonical chain filtered to the active sources
            List<String> resolvedOrder;
            if (order == null) {
                resolvedOrder = new ArrayList<>();
                for (String candidate : DEFAULT_ORDER)
                    if (sources.contains(candidate))
                        resolvedOrder.add(candidate);
            }
            else {
                Set<String> orderSet = new LinkedHashSet<>(order);
                if (!orderSet.equals(sources))
                    return directiveError(
                        "--config-order [" + String.join(",", order)
                            + "] must list every active source ["
                            + String.join(",", sources)
                            + "] exactly once — it defines the precedence chain.");

                resolvedOrder = order;
            }

            VarBootstrapDirectives directives = new VarBootstrapDirectives(
                java.util.Collections.unmodifiableSet(new LinkedHashSet<>(sources)),
                List.copyOf(files),
                List.copyOf(manifests),
                java.util.Collections.unmodifiableSet(new LinkedHashSet<>(formats)),
                configDir,
                absolutePaths,
                fallback,
                List.copyOf(resolvedOrder));

            return ProcessingResult.success(LogStatus.INFO,
                "The var bootstrap directives resolved: sources ["
                    + String.join(",", directives.sources()) + "], order ["
                    + String.join(",", directives.order()) + "].", directives);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while parsing the var bootstrap directives.", e);
        }
    }

    // RESOLVE — the full engine: directives -> per-source maps ->
    // precedence merge -> unified LxVariablesInt. shippedDir /
    // overlayDir are the hermetic test seams: null resolves the
    // spec's own sysprop/in-tree dirs.
    static ProcessingResult<LxVariablesInt> resolve(
        String[] args,
        DotConfSpec spec,
        Path shippedDir,
        Path overlayDir
    ) {
        try {
            // a fresh resolution supersedes any earlier report — a
            // failed resolve below leaves the latch EMPTY (never a
            // stale success story)
            report = null;

            ProcessingResult<VarBootstrapDirectives> directivesResult =
                parseDirectives(args);

            if (directivesResult == null || !directivesResult.getSuccess()
                || directivesResult.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the variables: "
                        + (directivesResult != null && directivesResult.getMessage() != null
                            ? directivesResult.getMessage() : "bootstrap directives failed to parse"));

            VarBootstrapDirectives directives = directivesResult.getData();

            // RUNTIME.CONF — core's built-in dedicated vars file
            // (RuntimeConfFile): resolved once against the configured
            // files root and latched for "$ var-sync". Null when no
            // file source root exists (env-only mode) — the latch is
            // cleared every resolve so a stale path never leaks into
            // a later env-only bootstrap.
            Path runtimeConf = resolveRuntimeConfPath(directives, spec, shippedDir);
            RuntimeConfFile.register(runtimeConf);

            // SOURCE MAPS — env / file / args resolved independently;
            // precedence is applied ONLY in the merge below
            Map<String, String> envValues = directives.sources().contains(SOURCE_ENV)
                ? new LinkedHashMap<>(VariablesModule.system().asMap())
                : Map.of();

            ProcessingResult<Map<String, String>> argResult =
                collectArgValues(args, directives);

            if (argResult == null || !argResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the variables from bootstrap arguments: "
                        + (argResult != null && argResult.getMessage() != null
                            ? argResult.getMessage() : "argument parsing failed"));

            Map<String, String> argValues = argResult.getData();

            // manifestFileSpecs collects the EXPANDED --config-manifest
            // file specs (load order) for the report latch — pure
            // observability, filled only on the success path
            List<String> manifestFileSpecs = new ArrayList<>();

            ProcessingResult<Map<String, String>> fileResult =
                collectFileValues(directives, spec, shippedDir, overlayDir, runtimeConf,
                    manifestFileSpecs);

            if (fileResult == null || !fileResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the variables from file sources: "
                        + (fileResult != null && fileResult.getMessage() != null
                            ? fileResult.getMessage() : "file loading failed"));

            Map<String, String> fileValues = fileResult.getData();

            // EFFECTIVE ORDER — an explicit --config-order directive
            // wins; otherwise the VARIABLES_PRECEDENCE_ORDER var may
            // replace the canonical default. The knob is read from
            // the ACTIVE args/env layers only: a file-layer value
            // cannot steer the merge that produces it (documented
            // bootstrap scope — the latched
            // VariablesConfigurationsModule reports the same var for
            // $ var-stats). Absent both, directives.order() — the
            // canonical args,file,env chain filtered to the active
            // sources — stands.
            List<String> order = directives.order();

            if (!hasConfigOrderDirective(args)) {
                ProcessingResult<List<String>> knobOrder =
                    resolvePrecedenceOrderVar(argValues, envValues);

                if (knobOrder == null || !knobOrder.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot resolve the variables: "
                            + (knobOrder != null && knobOrder.getMessage() != null
                                ? knobOrder.getMessage() : "precedence-order var failed to resolve"));

                if (knobOrder.getData() != null)
                    order = filterOrderToActiveSources(knobOrder.getData(), directives.sources());
            }

            // PRECEDENCE MERGE — order is HIGHEST first; the first
            // writer of a key wins, provenance follows the winner
            Map<String, String> values = new LinkedHashMap<>();
            Set<String> fileLayerKeys = new LinkedHashSet<>();
            Set<String> argLayerKeys = new LinkedHashSet<>();

            for (String source : order) {
                Map<String, String> sourceValues = switch (source) {
                    case SOURCE_ENV -> envValues;
                    case SOURCE_FILE -> fileValues;
                    case SOURCE_ARGS -> argValues;
                    default -> Map.of();
                };

                for (Map.Entry<String, String> entry : sourceValues.entrySet()) {
                    if (values.containsKey(entry.getKey()))
                        continue;

                    values.put(entry.getKey(), entry.getValue());

                    if (SOURCE_FILE.equals(source))
                        fileLayerKeys.add(entry.getKey());
                    else if (SOURCE_ARGS.equals(source))
                        argLayerKeys.add(entry.getKey());
                }
            }

            // every non-env winner is "overridden" in the snapshot
            // sense — genuinely var-sourced (env) keys stay
            // non-overridden so $ var reports "system"; env is the
            // fallback layer, so file layers may still override them
            // later via withFileLayer/DotConfOverlay
            Set<String> overriddenKeys = new LinkedHashSet<>(fileLayerKeys);
            overriddenKeys.addAll(argLayerKeys);

            LxVariablesInt resolved = VariablesModule.resolved(
                values, overriddenKeys, fileLayerKeys, argLayerKeys);

            // REPORT LATCH — the observability snapshot "$ var-stats"
            // renders: active sources, the effective precedence order
            // and the consulted config file locations. Resolved file
            // paths are pure path math (resolveVarFile does no IO) and
            // are only computed when the file source was active — an
            // inactive source consulted nothing. runtimeConf is the
            // path already registered with RuntimeConfFile above.
            List<Path> resolvedFiles = new ArrayList<>();
            List<Path> resolvedManifests = new ArrayList<>();
            List<Path> resolvedManifestFiles = new ArrayList<>();
            if (directives.sources().contains(SOURCE_FILE)) {
                for (String fileSpec : directives.files())
                    resolvedFiles.add(resolveVarFile(fileSpec, directives));
                for (String manifestSpec : directives.manifests())
                    resolvedManifests.add(resolveVarFile(manifestSpec, directives));
                for (String manifestFileSpec : manifestFileSpecs)
                    resolvedManifestFiles.add(resolveVarFile(manifestFileSpec, directives));
            }

            report = new VarBootstrapReport(
                directives.sources(),
                order,
                directives.configDir(),
                directives.files(),
                resolvedFiles,
                directives.manifests(),
                resolvedManifests,
                manifestFileSpecs,
                resolvedManifestFiles,
                runtimeConf);

            return ProcessingResult.success(LogStatus.INFO,
                "The var bootstrap resolved [" + values.size()
                    + "] variable(s) from sources ["
                    + String.join(",", directives.sources()) + "] (order ["
                    + String.join(",", order) + "]).",
                resolved);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the variables.", e);
        }
    }

    // is an explicit --config-order directive present in the raw
    // args? (the var-based default must yield to it)
    private static boolean hasConfigOrderDirective(
        String[] args
    ) {
        if (args == null)
            return false;

        for (String arg : args) {
            if (arg == null || !isDirective(arg))
                continue;

            int equals = arg.indexOf('=');
            String head = equals < 0 ? arg : arg.substring(0, equals);
            String name = head.length() > DIRECTIVE_PREFIX.length() + 1
                ? head.substring(DIRECTIVE_PREFIX.length() + 1)
                : "";

            if ("order".equals(name))
                return true;
        }

        return false;
    }

    // VARIABLES_PRECEDENCE_ORDER — csv of source names, highest
    // precedence first; every token must be a known source and no
    // source may repeat. Returns the validated token list, or null
    // data when the var is absent/blank (canonical default applies).
    // Args beat env for the knob itself — the same precedence the
    // merge will apply.
    private static ProcessingResult<List<String>> resolvePrecedenceOrderVar(
        Map<String, String> argValues,
        Map<String, String> envValues
    ) {
        String raw = argValues != null ? argValues.get(PRECEDENCE_ORDER_VAR) : null;
        if (raw == null || raw.isBlank())
            raw = envValues != null ? envValues.get(PRECEDENCE_ORDER_VAR) : null;

        if (raw == null || raw.isBlank())
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "No [" + PRECEDENCE_ORDER_VAR + "] var; the canonical default order applies.",
                null);

        List<String> tokens = new ArrayList<>();
        for (String token : raw.split(",")) {
            String source = token.trim().toLowerCase(Locale.ROOT);
            if (source.isEmpty())
                continue;

            if (!KNOWN_SOURCES.contains(source))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [" + PRECEDENCE_ORDER_VAR + "] lists unknown"
                        + " source [" + source + "]; expected a subset of"
                        + " env, file, args.");

            if (tokens.contains(source))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Variable [" + PRECEDENCE_ORDER_VAR + "] lists ["
                        + source + "] more than once.");

            tokens.add(source);
        }

        if (tokens.isEmpty())
            return ProcessingResult.error(LogStatus.ERROR,
                "Variable [" + PRECEDENCE_ORDER_VAR + "] is set but names"
                    + " no var source.");

        return ProcessingResult.success(LogStatus.INFO,
            "The [" + PRECEDENCE_ORDER_VAR + "] var supplies the default"
                + " precedence order [" + String.join(",", tokens) + "].",
            List.copyOf(tokens));
    }

    // filter a validated precedence chain to the ACTIVE sources —
    // same contract as the canonical DEFAULT_ORDER filtering
    private static List<String> filterOrderToActiveSources(
        List<String> chain,
        Set<String> activeSources
    ) {
        List<String> filtered = new ArrayList<>();
        for (String source : chain)
            if (activeSources.contains(source))
                filtered.add(source);

        return filtered;
    }

    // SECTION — directive parsing internals

    // is this token inside the core-reserved --config namespace?
    // "--config" itself and every "--config-*" token; "--configuration"
    // and friends are NOT directives (app arguments)
    private static boolean isDirective(
        String arg
    ) {
        return DIRECTIVE_PREFIX.equals(arg) || arg.startsWith(DIRECTIVE_PREFIX + "-");
    }

    private static ProcessingResult<VarBootstrapDirectives> directiveError(
        String message
    ) {
        return ProcessingResult.error(LogStatus.ERROR, message);
    }

    // --config-source=csv — tokens: env, file, args plus the
    // convenience aliases both=env+file and all=env+file+args
    private static ProcessingResult<Set<String>> parseSourceList(
        String value
    ) {
        if (value == null || value.isBlank())
            return ProcessingResult.error(LogStatus.ERROR,
                "--config-source requires a value.");

        Set<String> sources = new LinkedHashSet<>();
        for (String token : value.split(",")) {
            String source = token.trim().toLowerCase(Locale.ROOT);

            switch (source) {
                case SOURCE_ENV, SOURCE_FILE, SOURCE_ARGS -> {
                    if (!sources.add(source))
                        return ProcessingResult.error(LogStatus.ERROR,
                            "--config-source lists [" + source + "] more than once.");
                }
                case "both" -> {
                    if (!sources.add(SOURCE_ENV) || !sources.add(SOURCE_FILE))
                        return ProcessingResult.error(LogStatus.ERROR,
                            "--config-source lists a source more than once.");
                }
                case "all" -> {
                    for (String every : KNOWN_SOURCES)
                        if (!sources.add(every))
                            return ProcessingResult.error(LogStatus.ERROR,
                                "--config-source lists a source more than once.");
                }
                default -> {
                    return ProcessingResult.error(LogStatus.ERROR,
                        "Unknown --config-source token [" + token.trim()
                            + "]; expected env, file, args, both or all.");
                }
            }
        }

        if (sources.isEmpty())
            return ProcessingResult.error(LogStatus.ERROR,
                "--config-source resolved to an empty source set.");

        return ProcessingResult.success(LogStatus.INFO, "sources parsed", sources);
    }

    // --config-file=csv — repeatable flag AND comma-separated; every
    // entry must be non-blank
    private static ProcessingResult<List<String>> parseFileList(
        String value
    ) {
        if (value == null || value.isBlank())
            return ProcessingResult.error(LogStatus.ERROR,
                "--config-file requires a value.");

        List<String> files = new ArrayList<>();
        for (String token : value.split(",")) {
            String file = token.trim();
            if (file.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "--config-file contains an empty file name.");

            files.add(file);
        }

        return ProcessingResult.success(LogStatus.INFO, "files parsed", files);
    }

    // --config-format=csv — repeatable flag AND comma-separated; every
    // id must name a REGISTERED LxVarFileParserInt (the honest
    // "unsupported format" gate — a typo or an unregistered format
    // fails at parse time, never silently at load time)
    private static ProcessingResult<Set<String>> parseFormatList(
        String value
    ) {
        if (value == null || value.isBlank())
            return ProcessingResult.error(LogStatus.ERROR,
                "--config-format requires a value.");

        Set<String> formats = new LinkedHashSet<>();
        for (String token : value.split(",")) {
            String format = token.trim().toLowerCase(Locale.ROOT);
            if (format.isEmpty())
                return ProcessingResult.error(LogStatus.ERROR,
                    "--config-format contains an empty format id.");

            if (VarFileParserRegistry.find(format) == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Unsupported variable-file format [" + token.trim()
                        + "]; registered formats are ["
                        + String.join(",", VarFileParserRegistry.formatIds()) + "].");

            formats.add(format);
        }

        return ProcessingResult.success(LogStatus.INFO, "formats parsed", formats);
    }

    // --config-order=csv — a permutation of the ACTIVE sources is
    // validated after all directives are collected (sources may be
    // declared after the order token)
    private static ProcessingResult<List<String>> parseOrderList(
        String value
    ) {
        if (value == null || value.isBlank())
            return ProcessingResult.error(LogStatus.ERROR,
                "--config-order requires a value.");

        List<String> order = new ArrayList<>();
        for (String token : value.split(",")) {
            String source = token.trim().toLowerCase(Locale.ROOT);

            if (!KNOWN_SOURCES.contains(source))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Unknown --config-order source [" + token.trim()
                        + "]; expected env, file or args.");

            if (order.contains(source))
                return ProcessingResult.error(LogStatus.ERROR,
                    "--config-order lists [" + source + "] more than once.");

            order.add(source);
        }

        return ProcessingResult.success(LogStatus.INFO, "order parsed", order);
    }

    // SECTION — source collection internals

    // ARGS — the --KEY=VALUE pairs become variables ONLY when the
    // args source is active; every other non-directive token is an
    // app argument and is left untouched. Directive tokens are
    // consumed by parseDirectives and never reach the var store.
    private static ProcessingResult<Map<String, String>> collectArgValues(
        String[] args,
        VarBootstrapDirectives directives
    ) {
        try {
            Map<String, String> values = new LinkedHashMap<>();

            if (!directives.sources().contains(SOURCE_ARGS) || args == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The args source is inactive; no argument variables collected.", values);

            for (String arg : args) {
                if (arg == null || isDirective(arg) || !arg.startsWith("--"))
                    continue;

                int equals = arg.indexOf('=');
                if (equals < 0) {
                    ProcessingResult.error(LogStatus.WARNING,
                        "The bootstrap argument [" + arg
                            + "] is not KEY=VALUE form; ignored (app arguments are left untouched).");
                    continue;
                }

                String key = arg.substring(2, equals);
                if (!ARG_KEY_PATTERN.matcher(key).matches())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The bootstrap argument [" + arg
                            + "] has an invalid variable key; expected --[A-Za-z_][A-Za-z0-9_]*=VALUE.");

                if (values.containsKey(key))
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The bootstrap argument [" + arg
                            + "] sets the variable [" + key + "] more than once.");

                values.put(key, arg.substring(equals + 1));
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The bootstrap arguments resolved [" + values.size()
                    + "] variable(s).", values);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while collecting bootstrap argument variables.", e, Map.of());
        }
    }

    // FILE — --config-manifest-expanded entries FIRST, then the
    // spec-driven two-layer overlay (DotConfSpec dir sysprops /
    // in-tree defaults), then explicit --config-file entries through
    // the parser SPI, with runtime.conf appended last. Every file
    // value merges into ONE map under latest-wins: a duplicate key
    // across file sources is overwritten by the later file and WARNED
    // only when the values differ. Missing/unparsable files and
    // manifests degrade per --config-fallback.
    private static ProcessingResult<Map<String, String>> collectFileValues(
        VarBootstrapDirectives directives,
        DotConfSpec spec,
        Path shippedDirOverride,
        Path overlayDirOverride,
        Path runtimeConf,
        List<String> manifestFileSpecsOut
    ) {
        try {
            Map<String, String> values = new LinkedHashMap<>();
            Map<String, String> owners = new LinkedHashMap<>();

            if (!directives.sources().contains(SOURCE_FILE))
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The file source is inactive; no file variables collected.", values);

            // MANIFEST FILES — every --config-manifest expands to file
            // specs that load FIRST, before the spec overlay merges:
            // the overlay (which already merged user config-overlay/
            // edits per key) still outranks shipped manifest files on
            // conflict, and --config-file entries + runtime.conf keep
            // their later positions. Missing/unreadable manifests are
            // honest errors unless --config-fallback=on skips them.
            ProcessingResult<List<String>> manifestSpecs =
                expandManifestFiles(directives);

            if (manifestSpecs == null || !manifestSpecs.getSuccess()
                || manifestSpecs.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the variables from config manifests: "
                        + (manifestSpecs != null && manifestSpecs.getMessage() != null
                            ? manifestSpecs.getMessage() : "manifest expansion failed"));

            ProcessingResult<Boolean> manifestMerged = mergeExplicitFileSpecs(
                values, owners, manifestSpecs.getData(), null, directives, spec);

            if (manifestMerged == null || !manifestMerged.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot merge the config-manifest file values: "
                        + (manifestMerged != null && manifestMerged.getMessage() != null
                            ? manifestMerged.getMessage() : "unknown merge failure"));

            // report observability — the expanded specs in load order
            if (manifestFileSpecsOut != null)
                manifestFileSpecsOut.addAll(manifestSpecs.getData());

            // SPEC LAYER — the app-declared DotConfSpec two-layer
            // contract (shipped configs dir + user overlay dir)
            if (spec != null) {
                Path shippedDir = shippedDirOverride != null
                    ? shippedDirOverride : DotConfOverlay.shippedDir(spec);
                Path overlayDir = overlayDirOverride != null
                    ? overlayDirOverride : DotConfOverlay.overlayDir(null, spec);

                ProcessingResult<Map<String, String>> loaded =
                    DotConfOverlay.loadValues(shippedDir, overlayDir, spec);

                if (loaded == null || !loaded.getSuccess() || loaded.getData() == null) {
                    String detail = loaded != null && loaded.getMessage() != null
                        ? loaded.getMessage() : "unknown load failure";

                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The app .conf overlay failed to load [" + detail
                                + "]; --config-fallback=on degrades to no spec file values.");
                    }
                    else {
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Cannot load the app .conf configuration overlay: " + detail);
                    }
                }
                else {
                    ProcessingResult<Boolean> merged = mergeFileValues(
                        values, owners, loaded.getData(),
                        "the app .conf overlay [" + spec.appName() + "]");

                    // mergeFileValues resolves duplicates latest-wins
                    // with a WARNING — a rejected merge added NOTHING,
                    // so fallback simply drops the whole spec overlay
                    // contribution
                    if (merged == null || !merged.getSuccess()) {
                        if (directives.fallback()) {
                            ProcessingResult.error(LogStatus.WARNING,
                                "The app .conf overlay conflicts with already-loaded file values ["
                                    + (merged != null ? merged.getMessage() : "unknown")
                                    + "]; --config-fallback=on drops the spec overlay values.");
                        }
                        else {
                            return ProcessingResult.error(LogStatus.ERROR,
                                "Cannot merge the app .conf overlay: "
                                    + (merged != null ? merged.getMessage() : "unknown merge failure"));
                        }
                    }
                }
            }

            // EXPLICIT FILES — --config-file entries resolved per
            // --config-dir/--config-path, parsed through the
            // LxVarFileParserInt SPI. The built-in runtime.conf is
            // APPENDED LAST when it exists on disk: latest-wins makes
            // it the highest-precedence file source, so variables
            // persisted by "$ var-sync" override every other file.
            // It is always parsed as .conf (a consumer --config-format
            // pin applies to THEIR files, never to core's own file).
            List<String> fileSpecs = new ArrayList<>(directives.files());
            String runtimeConfSpec = null;
            if (runtimeConf != null && Files.isRegularFile(runtimeConf)) {
                runtimeConfSpec = runtimeConf.toString();
                fileSpecs.add(runtimeConfSpec);
            }

            ProcessingResult<Boolean> filesMerged = mergeExplicitFileSpecs(
                values, owners, fileSpecs, runtimeConfSpec, directives, spec);

            if (filesMerged == null || !filesMerged.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot merge the explicit file values: "
                        + (filesMerged != null && filesMerged.getMessage() != null
                            ? filesMerged.getMessage() : "unknown merge failure"));

            // SECRET FILTER — declared secret var keys are never
            // injected into the snapshot from file layers
            // (secret-zero s4, same guard as withFileLayer); arg-
            // supplied secret keys follow the documented withAll
            // runtime-override residual and are NOT filtered here
            int droppedSecrets = 0;
            for (String secretKey : SecretVarKeys.DECLARED_SECRET_VAR_KEYS) {
                if (values.containsKey(secretKey)) {
                    values.remove(secretKey);
                    owners.remove(secretKey);
                    droppedSecrets++;
                }
            }

            if (droppedSecrets > 0)
                ProcessingResult.error(LogStatus.WARNING,
                    "Dropped [" + droppedSecrets
                        + "] declared secret key(s) supplied by file sources;"
                        + " secret-grade vars resolve through the live secret channel only.");

            // honest empty-configuration signal: file source active,
            // spec absent AND no explicit files or manifests — nothing
            // can ever resolve from this source
            if (spec == null && directives.files().isEmpty()
                && directives.manifests().isEmpty() && values.isEmpty())
                ProcessingResult.error(LogStatus.WARNING,
                    "The file source is active but no DotConfSpec, no --config-file"
                        + " or --config-manifest entries and no runtime.conf were"
                        + " configured; no file variables will resolve.");

            return ProcessingResult.success(LogStatus.INFO,
                "The file sources resolved [" + values.size() + "] variable(s).", values);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while collecting file-source variables.", e, Map.of());
        }
    }

    // MANIFEST EXPANSION — every --config-manifest=<path> names ONE
    // line-based manifest file resolved under the same
    // --config-dir/--config-path rules as --config-file. Each
    // non-blank line whose first non-whitespace character is not '#'
    // is ONE file spec, collected in manifest/line order. A missing,
    // non-regular or unreadable manifest is an honest error unless
    // --config-fallback=on degrades it to a WARNING skip (the same
    // contract as a missing --config-file). An EMPTY manifest is
    // honest — it simply contributes no specs.
    private static ProcessingResult<List<String>> expandManifestFiles(
        VarBootstrapDirectives directives
    ) {
        try {
            List<String> specs = new ArrayList<>();

            if (directives.manifests().isEmpty())
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "No --config-manifest entries; nothing to expand.", specs);

            for (String manifestArg : directives.manifests()) {
                Path manifest = resolveVarFile(manifestArg, directives);

                List<String> lines = null;
                if (manifest != null && Files.isRegularFile(manifest)) {
                    try {
                        lines = Files.readAllLines(manifest);
                    }
                    catch (Exception readFailure) {
                        lines = null;
                    }
                }

                if (lines == null) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The config manifest [" + manifestArg + "] is missing"
                                + " or unreadable; --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "The config manifest [" + manifestArg + "] does not exist,"
                            + " is not a regular file or could not be read.");
                }

                int entries = 0;
                for (String line : lines) {
                    if (line == null)
                        continue;

                    String spec = line.trim();
                    if (spec.isEmpty() || spec.startsWith("#"))
                        continue;

                    specs.add(spec);
                    entries++;
                }

                if (entries == 0)
                    ProcessingResult.error(LogStatus.INFO,
                        "The config manifest [" + manifestArg + "] listed no file"
                            + " entries; it contributes nothing.");
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The config manifests expanded [" + specs.size()
                    + "] file spec(s).", specs);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while expanding the config manifests.", e, List.of());
        }
    }

    // the shared per-file-spec load/parse/merge routine — used for
    // BOTH the manifest-expanded batch (runtimeConfSpec null) and the
    // --config-file + runtime.conf batch. Each spec resolves under
    // --config-dir/--config-path, parses through the
    // LxVarFileParserInt SPI, loses spec exception keys, passes the
    // within-file duplicate guard and merges latest-wins; every
    // failure degrades per --config-fallback exactly like before.
    private static ProcessingResult<Boolean> mergeExplicitFileSpecs(
        Map<String, String> values,
        Map<String, String> owners,
        List<String> fileSpecs,
        String runtimeConfSpec,
        VarBootstrapDirectives directives,
        DotConfSpec spec
    ) {
        try {
            for (String fileSpec : fileSpecs) {
                Path file = resolveVarFile(fileSpec, directives);

                if (file == null || !Files.isRegularFile(file)) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The variable file [" + fileSpec + "] is missing;"
                                + " --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileSpec + "] does not exist or is not a regular file.");
                }

                boolean isRuntimeConf = fileSpec.equals(runtimeConfSpec);
                LxVarFileParserInt parser = isRuntimeConf
                    ? VarFileParserRegistry.findForFileName(fileSpec)
                    : selectParser(fileSpec, directives.formats());

                if (parser == null) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "Cannot determine the variable-file format of [" + fileSpec
                                + "]; --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot determine the variable-file format of [" + fileSpec
                            + "]; pass --config-format or use a registered extension.");
                }

                ProcessingResult<Map<String, String>> parsed = parser.parseFile(file);

                if (parsed == null || !parsed.getSuccess() || parsed.getData() == null) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The variable file [" + fileSpec + "] was rejected ["
                                + (parsed != null ? parsed.getMessage() : "unknown parse failure")
                                + "]; --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileSpec + "] was rejected: "
                            + (parsed != null ? parsed.getMessage() : "unknown parse failure"));
                }

                // exception-key denylist (spec-owned launcher/path
                // seams) applies to EXPLICIT files too — a .conf line
                // for them would pretend to reload
                Map<String, String> fileEntries = new LinkedHashMap<>();
                int droppedExceptions = 0;

                if (spec != null) {
                    for (Map.Entry<String, String> entry : parsed.getData().entrySet()) {
                        if (spec.exceptionKeys().contains(entry.getKey())) {
                            droppedExceptions++;
                            continue;
                        }

                        fileEntries.put(entry.getKey(), entry.getValue());
                    }
                }
                else {
                    fileEntries.putAll(parsed.getData());
                }

                if (droppedExceptions > 0)
                    ProcessingResult.error(LogStatus.WARNING,
                        "The variable file [" + fileSpec + "] set [" + droppedExceptions
                            + "] exception key(s); launcher/path seams cannot be file-edited — dropped.");

                // within-file duplicate guard (custom parsers are not
                // contractually required to reject duplicates) then
                // the cross-source uniqueness merge
                Set<String> withinFile = new LinkedHashSet<>();
                boolean intraDuplicate = false;
                for (String key : fileEntries.keySet()) {
                    if (!withinFile.add(key)) {
                        intraDuplicate = true;
                        break;
                    }
                }

                if (intraDuplicate) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The variable file [" + fileSpec + "] sets a key more than once;"
                                + " --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "The variable file [" + fileSpec + "] sets a key more than once.");
                }

                ProcessingResult<Boolean> merged = mergeFileValues(
                    values, owners, fileEntries, "the variable file [" + file + "]");

                if (merged == null || !merged.getSuccess()) {
                    if (directives.fallback()) {
                        ProcessingResult.error(LogStatus.WARNING,
                            "The variable file [" + fileSpec + "] conflicts with already-loaded"
                                + " file values [" + (merged != null ? merged.getMessage() : "unknown")
                                + "]; --config-fallback=on skips it.");
                        continue;
                    }

                    return ProcessingResult.error(LogStatus.ERROR,
                        "Cannot merge the variable file [" + fileSpec + "]: "
                            + (merged != null ? merged.getMessage() : "unknown merge failure"));
                }
            }

            return ProcessingResult.success(LogStatus.INFO,
                "merged [" + fileSpecs.size() + "] explicit file spec(s).", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while merging explicit file specifications.", e);
        }
    }

    // best-effort SILENT probe for the runtime.conf anchor: the
    // first file spec listed by the first readable --config-manifest
    // (resolveRuntimeConfPath fallback when no --config-dir, spec or
    // --config-file root exists). The honest expansion — errors,
    // warnings, full spec list — happens in collectFileValues; this
    // probe never logs and never fails.
    private static String firstManifestFileSpec(
        VarBootstrapDirectives directives
    ) {
        try {
            for (String manifestArg : directives.manifests()) {
                Path manifest = resolveVarFile(manifestArg, directives);
                if (manifest == null || !Files.isRegularFile(manifest))
                    continue;

                for (String line : Files.readAllLines(manifest)) {
                    if (line == null)
                        continue;

                    String spec = line.trim();
                    if (!spec.isEmpty() && !spec.startsWith("#"))
                        return spec;
                }
            }
        }
        catch (Exception ignored) { }

        return null;
    }

    // merge one file's entries into the accumulated map — LATEST-WINS
    // (docker-style, user-mandated): a key already supplied by an
    // earlier file source is OVERWRITTEN by the later file. A
    // duplicate key WARNS only when the incoming VALUE DIFFERS from
    // the existing one — identical-value duplicates (the manifest
    // lists shipped files the spec overlay also loads) merge
    // silently, owner still updated. Load order decides the winner:
    // manifest-expanded files merge first, then the spec overlay,
    // then --config-file entries in argument order, and the built-in
    // runtime.conf is appended last — it therefore outranks every
    // other file source.
    private static ProcessingResult<Boolean> mergeFileValues(
        Map<String, String> target,
        Map<String, String> owners,
        Map<String, String> incoming,
        String owner
    ) {
        try {
            if (incoming == null || incoming.isEmpty())
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "no values to merge", true);

            List<String> conflicts = new ArrayList<>();
            for (Map.Entry<String, String> entry : incoming.entrySet()) {
                if (owners.containsKey(entry.getKey())
                    && !Objects.equals(target.get(entry.getKey()), entry.getValue()))
                    conflicts.add(entry.getKey());
            }

            if (!conflicts.isEmpty()) {
                String shown = conflicts.size() <= 10
                    ? String.join(", ", conflicts)
                    : String.join(", ", conflicts.subList(0, 10))
                        + " and " + (conflicts.size() - 10) + " more";

                ProcessingResult.error(LogStatus.WARNING,
                    "Duplicate config key(s) [" + shown + "] differ across file"
                        + " sources; the later file [" + owner
                        + "] wins (latest-wins).", null);
            }

            for (Map.Entry<String, String> entry : incoming.entrySet()) {
                target.put(entry.getKey(), entry.getValue());
                owners.put(entry.getKey(), owner);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "merged [" + incoming.size() + "] key(s)"
                    + (conflicts.isEmpty() ? "" : " (" + conflicts.size()
                        + " differing duplicate(s) resolved latest-wins)"), true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while merging file-source variables.", e);
        }
    }

    // RUNTIME.CONF ROOT — the built-in dedicated vars file lives at
    // the root of the configured files folder, resolved in order:
    //   1. --config-dir          the explicitly declared files root
    //   2. DotConfSpec           the shipped configs dir (the canonical
    //                             configs root — configs/runtime.conf
    //                             sits beside configs/core/ etc.)
    //   3. parent of the first   ad-hoc --config-file entry's folder,
    //      --config-file           else the first --config-manifest
    //      (else first manifest    entry's folder (best-effort silent
    //       entry)                 probe — the honest expansion runs
    //                              in collectFileValues)
    // No file source or no resolvable root -> null (env-only mode:
    // "$ var-sync" has nothing to write into).
    private static Path resolveRuntimeConfPath(
        VarBootstrapDirectives directives,
        DotConfSpec spec,
        Path shippedDirOverride
    ) {
        try {
            if (!directives.sources().contains(SOURCE_FILE))
                return null;

            Path root = null;

            if (directives.configDir() != null && !directives.configDir().isBlank())
                root = configDirPath(directives.configDir());

            if (root == null && spec != null)
                root = shippedDirOverride != null
                    ? shippedDirOverride : DotConfOverlay.shippedDir(spec);

            if (root == null) {
                String firstSpec = !directives.files().isEmpty()
                    ? directives.files().get(0)
                    : firstManifestFileSpec(directives);

                if (firstSpec != null) {
                    Path first = resolveVarFile(firstSpec, directives);
                    if (first != null)
                        root = first.getParent();
                }
            }

            return root == null ? null : root.resolve(RuntimeConfFile.FILE_NAME);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.ERROR,
                "Exception while resolving the runtime.conf location.", e);
            return null;
        }
    }

    // resolve one --config-file spec to a Path: absolute specs pass
    // through in both modes; relative specs resolve under
    // --config-dir (relative mode, default) or against the cwd
    // directly (absolute mode). No config-dir means cwd-relative.
    private static Path resolveVarFile(
        String fileSpec,
        VarBootstrapDirectives directives
    ) {
        try {
            Path path = Paths.get(fileSpec);
            if (path.isAbsolute())
                return path;

            if (directives.absolutePaths())
                return workingDir().resolve(path);

            Path configDir = configDirPath(directives.configDir());
            return (configDir != null ? configDir : workingDir()).resolve(path);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.ERROR,
                "The variable file spec [" + fileSpec + "] is not a valid path.", e);
            return null;
        }
    }

    private static Path configDirPath(
        String configDir
    ) {
        if (configDir == null || configDir.isBlank())
            return null;

        Path path = Paths.get(configDir);
        return path.isAbsolute() ? path : workingDir().resolve(path);
    }

    private static Path workingDir() {
        return Paths.get("").toAbsolutePath();
    }

    // parser selection: a single --config-format id forces that
    // parser for every explicit file; otherwise the file's extension
    // picks among the registered parsers — ambiguity/unmatched is
    // an honest null (the caller degrades or fails)
    private static LxVarFileParserInt selectParser(
        String fileSpec,
        Set<String> formats
    ) {
        try {
            if (formats.size() == 1)
                return VarFileParserRegistry.find(formats.iterator().next());

            if (!formats.isEmpty()) {
                // multiple eligible formats: extension must
                // disambiguate — findForFileName claims the suffix
                // only when exactly one eligible parser owns it
                LxVarFileParserInt byExtension =
                    VarFileParserRegistry.findForFileName(fileSpec);

                if (byExtension != null && formats.contains(byExtension.formatId()))
                    return byExtension;

                return null;
            }

            return VarFileParserRegistry.findForFileName(fileSpec);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.ERROR,
                "Exception while selecting the variable-file parser for [" + fileSpec + "].", e);
            return null;
        }
    }
}
