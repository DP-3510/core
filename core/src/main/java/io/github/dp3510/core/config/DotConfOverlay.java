package io.github.dp3510.core.config;
// java
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfOverlay — the UNIVERSAL app-side .conf configuration loader
// (build-architecture-standard step S2; PLAN §2.2/§2.4/§2.5
// normative), generalized from the per-app overlay pattern into an
// SDK component: every consuming app injects ONE DotConfSpec
// (app name, sysprop seams, per-file prefix manifest, exception
// denylist) and shares this exact machinery — the same principle as
// $ rb-ui / UiRebuildRegistry.
//
//   LAYERS   shipped dir  -D<spec.configDirProperty>= (canonical
//            tree: <app>/configs — read-only defaults, never written)
//            user dir     -D<spec.overlayDirProperty>= else the
//            in-tree default <parent of shipped dir>/<spec.
//            overlayDirName> (the app root in the canonical tree).
//            IN-TREE-ONLY CONTRACT (user mandate): there is
//            deliberately NO XDG/HOME//tmp fallback — when the
//            config-dir sysprop is absent there is no in-tree
//            anchor and the overlay layer is simply OFF
//            (var-only; "$ var-sync" reports it
//            honestly). Missing dirs/files are NOT errors
//            (hermetic CI stays clean; absent = OS vars only).
//
//   PREFIX   every *.conf file contributes ONLY keys carrying one of
//            its manifest prefix-set entries (the spec manifest
//            doubles as the uniqueness partition — a key legally
//            belongs to exactly one file; one file may own several
//            prefixes). Foreign keys are ignored, never an error.
//            A *.conf file whose RELATIVE PATH (flat "x.conf" or
//            nested "layer/module.conf") is not in the manifest is
//            WARNED and skipped — never silently.
//
//   LAYOUT   configs/<layer-dir>/<module>.conf (user mandate): the
//            layer scan RECURSES subdirectories up to
//            MAX_SCAN_DEPTH levels so files may live in nested
//            dirs; the manifest keys and the scanned names are
//            '/'-separated paths relative to the layer root, and
//            the overlay dir mirrors the shipped subpath
//            (configs/core/x.conf <-> config-overlay/core/x.conf —
//            the same-relative-path pairing is the sanctioned
//            override channel). Flat files keep working during
//            transition. Deeper nesting is out of contract: a
//            directory at the depth bound that still contains
//            subdirectories is WARNED and not descended.
//
//   UNIQUENESS (user mandate Q2): every config key resolves
//            EXACTLY ONCE across the whole file set. The same key
//            in two DIFFERENT files — or twice in one file — is an
//            honest config ERROR and the whole overlay build fails
//            (all-or-nothing; no partial apply, ever). The ONE
//            sanctioned exception: the same key in the shipped file
//            AND the overlay file OF THE SAME RELATIVE PATH — the
//            overlay wins per-key while shipped siblings survive
//            (required for installed mode where /opt is read-only).
//            Uniqueness is checked AFTER the prefix filter and the
//            same-relative-path pairing.
//
//   EXCEPTION KEYS: spec.exceptionKeys() are launcher/path seams
//            consumed OUTSIDE the config-module machinery — they
//            are WARNED and DROPPED when present in .conf files:
//            accepting them would pretend they reload.
//
//   FILE OVER ENV: the base-var filter skips a .conf key ONLY when
//            the base carries it as an ARG-layer value (top
//            precedence). Genuinely var-sourced (OS env) entries do
//            NOT block the file layer — env is the fallback source,
//            so .conf values override env-sourced keys and take the
//            "file" origin (args > file > env). Overridden
//            (withAll/withFileLayer-sourced) base entries — i.e.
//            the previous .conf overlay — stay resubmittable, and
//            manifest-prefixed overridden keys absent from the
//            fresh load are pruned so a deleted .conf key cannot
//            linger as a phantom override. ModuleManager.
//            getVariables() is NEVER mutated BY RESOLUTION —
//            resolution returns a NEW LxVariablesInt via
//            with/withFileLayer (file-layer origin marking). The
//            explicit publishResolvedOverlay step is the ONLY
//            place a resolved overlay is swapped into the
//            registered VARIABLES module — reload paths call it
//            so $ var/$ var-get show post-reload values with
//            honest origins instead of stale boot-time state.
public final class DotConfOverlay {

    // LAYOUT BOUND DEFAULT — files may sit at the layer root (flat)
    // or in subdirectories up to this many levels deep (e.g.
    // "a/b.conf" and "a/b/c.conf" are in contract; "a/b/c/d.conf" is
    // not). The bound keeps the scan O(shallow tree) — a pathological
    // deep tree can never turn the config load into a recursive walk.
    // The EFFECTIVE bound is the VARIABLES_MAX_SCAN_DEPTH knob on the
    // latched VariablesConfigurationsModule (absent-module default =
    // this constant), resolved lazily per scan so bootstrap-time
    // resolves observe the default and "$ rb-modules" reloads pick
    // up configured values.
    public static final int MAX_SCAN_DEPTH = 2;

    private DotConfOverlay() { }

    // RESOLVE — the single entry point: base variables + both .conf layers
    // -> the effective LxVariablesInt every config builder
    // consumes. Sysprop/in-tree dir resolution through the spec;
    // a failed overlay build is an honest error result (the caller
    // decides: boot aborts, reload keeps the previous snapshot).
    // base == null is an error — never fabricate.
    public static ProcessingResult<LxVariablesInt> resolveOverlay(
        LxVariablesInt base,
        DotConfSpec spec
    ) {
        return resolveOverlay(base, shippedDir(spec), overlayDir(base, spec), spec);
    }

    // RESOLVE — explicit dirs (hermetic tests, custom launchers).
    public static ProcessingResult<LxVariablesInt> resolveOverlay(
        LxVariablesInt base,
        Path shippedDir,
        Path overlayDir,
        DotConfSpec spec
    ) {
        try {
            if (base == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the .conf overlay without a base variables.");
            if (spec == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the .conf overlay without a DotConfSpec.");

            ProcessingResult<Map<String, String>> loaded =
                loadValues(shippedDir, overlayDir, spec);

            if (loaded == null || !loaded.getSuccess() || loaded.getData() == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot resolve the .conf configuration overlay: "
                        + (loaded != null && loaded.getMessage() != null
                            ? loaded.getMessage() : "unknown load failure"));

            // RUNTIME.CONF — core's built-in dedicated vars file joins
            // the file layer HERE, never through the manifest scan:
            // the latched CoreVarBootstrap path wins, else
            // <shippedDir>/runtime.conf (the canonical configs root).
            // It parses through the same .conf grammar and merges LAST
            // — latest-wins over every manifest file, matching the
            // bootstrap order where runtime.conf is appended to the
            // explicit file list — so "$ var-sync" output round-trips
            // through reloads exactly like it does through restarts.
            // The spec exception-key denylist still applies (launcher
            // seams stay unreachable through ANY file); manifest
            // prefixes do NOT — runtime.conf legitimately carries
            // unclaimed keys, and a hand-edited claimed key simply
            // wins by latest-wins like any cross-file duplicate.
            Map<String, String> fileValues =
                new LinkedHashMap<>(loaded.getData());

            {
                Path runtimeConf = RuntimeConfFile.resolve();
                if (runtimeConf == null && shippedDir != null)
                    runtimeConf = shippedDir.resolve(RuntimeConfFile.FILE_NAME);

                if (runtimeConf != null && Files.isRegularFile(runtimeConf)) {
                    ProcessingResult<Map<String, String>> runtimeParsed =
                        DotConfParser.parseFile(runtimeConf);

                    if (runtimeParsed == null || !runtimeParsed.getSuccess()
                        || runtimeParsed.getData() == null)
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Cannot resolve the .conf configuration overlay: the built-in ["
                                + RuntimeConfFile.FILE_NAME + "] file was rejected: "
                                + (runtimeParsed != null && runtimeParsed.getMessage() != null
                                    ? runtimeParsed.getMessage() : "unknown parse failure"));

                    List<String> denied = new ArrayList<>();
                    for (Map.Entry<String, String> entry
                        : runtimeParsed.getData().entrySet()) {
                        if (spec.exceptionKeys().contains(entry.getKey())) {
                            denied.add(entry.getKey());
                            continue;
                        }

                        if (fileValues.containsKey(entry.getKey()))
                            ProcessingResult.error(LogStatus.WARNING,
                                "Duplicate config key [" + entry.getKey()
                                    + "] across file sources; ["
                                    + RuntimeConfFile.FILE_NAME
                                    + "] wins (latest-wins).", null);

                        fileValues.put(entry.getKey(), entry.getValue());
                    }

                    for (String deniedKey : denied)
                        ProcessingResult.error(LogStatus.WARNING,
                            "The .conf key [" + deniedKey + "] in ["
                                + RuntimeConfFile.FILE_NAME
                                + "] is a reserved exception key; dropped.", null);
                }
            }

            // base-var filter (env-fallback contract): a .conf key is
            // skipped ONLY when the base carries it as an ARG-layer
            // value (--KEY=VALUE bootstrap args — top precedence).
            // Genuinely var-sourced (OS env) entries NO LONGER block
            // the file layer: env is the fallback source, so a .conf
            // value overrides an env-sourced key and takes the "file"
            // origin. An explicitly-empty real OS var (FOO=) is still
            // SET — it simply loses to the file value like any other
            // env entry (file > env > builder default).
            //
            // WHY overridden entries stay resubmittable (S4 fix): the
            // boot layer registers the BOOT-OVERLAID variables, so on
            // RELOAD the base already contains the previous .conf
            // values — marked isOverridden by withAll/withFileLayer.
            // A plain containsKey filter would treat those stale .conf
            // values as authoritative and silently drop every
            // re-submitted .conf edit, making runtime config edits
            // impossible.
            Set<String> overriddenKeys = base.fetchOverriddenKeys();
            // arg-layer keys (CoreVarBootstrap --KEY=VALUE sources)
            // are boot-latched authoritative values: a file layer
            // never resubmits over them and the stale-override prune
            // never removes them — args keep top precedence
            Set<String> argLayerKeys = base.fetchArgLayerKeys();
            Map<String, String> additions = new LinkedHashMap<>();

            for (Map.Entry<String, String> entry : fileValues.entrySet()) {
                if (argLayerKeys != null && argLayerKeys.contains(entry.getKey()))
                    continue;

                additions.put(entry.getKey(), entry.getValue());
            }

            // STALE .ENV KEYS (S4 fix): a base-overridden key that
            // carries a manifest prefix but is ABSENT from the
            // freshly loaded set was .conf-sourced and has since been
            // deleted from the files — it must not survive as a
            // phantom override (the knob would stay latched forever).
            // with(key, null) removes the value (VariablesModule
            // semantics — the only LxVariablesInt implementation).
            // Foreign-prefix overridden keys are NEVER touched: they
            // belong to other withAll producers, not the .conf layer.
            LxVariablesInt resolved = base;
            boolean changed = false;

            if (overriddenKeys != null) {
                for (String stale : overriddenKeys) {
                    if (fileValues.containsKey(stale)
                        || !ownsManifestPrefix(spec, stale)
                        || (argLayerKeys != null && argLayerKeys.contains(stale)))
                        continue;

                    resolved = resolved.with(stale, null);
                    changed = true;
                }
            }

            if (!additions.isEmpty()) {
                // withFileLayer (not withAll): .conf-sourced keys carry
                // the "file" origin in $ var, keep the core-enforced
                // var-wins guard and the secret-key injection block;
                // they still mark overridden so reload resubmission
                // and stale-key pruning behave exactly as before
                resolved = resolved.withFileLayer(additions);
                changed = true;
            }

            if (!changed)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "No .conf configuration values applied; the variables alone are effective.",
                    base);

            return ProcessingResult.success(LogStatus.INFO,
                "The .conf configuration overlay resolved [" + additions.size()
                    + "] value(s) applied over the variables.", resolved);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the .conf configuration overlay.", e);
        }
    }

    // PUBLISH — swap a successfully resolved overlay into the
    // registered VARIABLES module so $ var / $ var-get reflect the
    // post-reload values with honest origins ("file" for .conf-sourced
    // keys, "override" for runtime edits, "system" for real OS vars
    // that kept precedence). Reload paths call this right after a
    // successful resolveOverlay — WITHOUT it the terminal keeps
    // showing the stale boot-time snapshot until restart.
    //
    // The publish is guarded on IDENTITY: `base` must BE the
    // currently registered variables instance. Reload seams are
    // also driven hermetically with foreign base snapshots —
    // a foreign base must never replace the shared registry entry.
    // ModuleManager.setVariables itself is the honest gate: a
    // terminal-lifecycle rejection is logged by core and simply
    // leaves the previous snapshot — never a fabricated success.
    public static void publishResolvedOverlay(
        LxVariablesInt base,
        LxVariablesInt resolved
    ) {
        try {
            if (base == null || resolved == null)
                return;

            if (base != ModuleManager.getVariables())
                return;

            ModuleManager.setVariables(resolved);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.WARNING,
                "The resolved .conf overlay could not be published to the VARIABLES module.", e);
        }
    }

    // LOAD — parse BOTH config layers into the effective .conf value
    // map (post prefix-filter, exception-denylist, same-relative-path
    // pairing and cross-file uniqueness; PRE base-var filter — the
    // caller applies var precedence). Missing dirs/files yield an
    // empty map; any file error or uniqueness violation fails the
    // WHOLE build (all-or-nothing, no partial apply).
    public static ProcessingResult<Map<String, String>> loadValues(
        Path shippedDir,
        Path overlayDir,
        DotConfSpec spec
    ) {
        if (spec == null)
            return ProcessingResult.error(LogStatus.ERROR,
                "Cannot load the .conf configuration layers without a DotConfSpec.",
                Map.of());

        return loadValues(shippedDir, overlayDir,
            spec.filePrefixes(), spec.exceptionKeys());
    }

    // LOAD — manifest/denylist-injectable seam for hermetic tests:
    // the uniqueness partition is only reachable when two manifest
    // filenames share a prefix, which a disjoint-prefix manifest
    // forbids — the check stays load-bearing for future manifests.
    // Each file maps to its ORDERED prefix SET (one layer may own
    // several env-var families — e.g. core.conf carries
    // FILE_LOGGING_*, TERMINAL_*, SECURITY_*, ...).
    public static ProcessingResult<Map<String, String>> loadValues(
        Path shippedDir,
        Path overlayDir,
        Map<String, Set<String>> filePrefixes,
        Set<String> exceptionKeys
    ) {
        try {
            // deterministic sorted enumeration of the union of
            // *.conf RELATIVE PATHS (flat names and nested
            // "layer/module.conf" paths) across both layers
            TreeSet<String> relPaths = new TreeSet<>();
            ProcessingResult<Void> shippedScan = scanConfFiles(shippedDir, "", 0, relPaths);
            if (shippedScan != null && !shippedScan.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot enumerate the shipped configs dir [" + shippedDir + "]: "
                        + shippedScan.getMessage(), Map.of());

            ProcessingResult<Void> overlayScan = scanConfFiles(overlayDir, "", 0, relPaths);
            if (overlayScan != null && !overlayScan.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot enumerate the user configs dir [" + overlayDir + "]: "
                        + overlayScan.getMessage(), Map.of());

            // relative path -> merged values (shipped then overlay —
            // overlay wins per key for the SAME relative path only)
            Map<String, Map<String, String>> perFile = new LinkedHashMap<>();

            for (String relPath : relPaths) {
                Set<String> prefixes = filePrefixes.get(relPath);

                // runtime.conf is CORE'S built-in dedicated vars file
                // (RuntimeConfFile) — reserved name, loaded through
                // the explicit-file path, never manifest-owned; it is
                // skipped silently here (root level only — a nested
                // "core/runtime.conf" is still warned)
                if (prefixes == null || prefixes.isEmpty()) {
                    if (RuntimeConfFile.FILE_NAME.equals(relPath))
                        continue;

                    ProcessingResult.error(LogStatus.WARNING,
                        "The .conf file [" + relPath + "] is not in the config manifest; skipped.");
                    continue;
                }

                Map<String, String> merged = new LinkedHashMap<>();

                Path shippedFile = shippedDir == null ? null : shippedDir.resolve(relPath);
                Path overlayFile = overlayDir == null ? null : overlayDir.resolve(relPath);

                // shipped layer first, overlay second — a same-named
                // overlay key overwrites the shipped value (the
                // sanctioned override channel); every other shipped
                // sibling survives
                ProcessingResult<Boolean> shippedParsed =
                    parseInto(shippedFile, prefixes, merged, exceptionKeys);
                if (shippedParsed != null && !shippedParsed.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The shipped .conf file [" + shippedFile + "] was rejected: "
                            + shippedParsed.getMessage(), Map.of());

                ProcessingResult<Boolean> overlayParsed =
                    parseInto(overlayFile, prefixes, merged, exceptionKeys);
                if (overlayParsed != null && !overlayParsed.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The user .conf file [" + overlayFile + "] was rejected: "
                            + overlayParsed.getMessage(), Map.of());

                perFile.put(relPath, merged);
            }

            // UNIQUENESS (user Q2): every key resolves exactly once
            // across DIFFERENT files — checked after prefix filter +
            // same-relative-path pairing. A duplicate is a config ERROR,
            // never a silent winner.
            Map<String, String> effective = new LinkedHashMap<>();
            Map<String, String> keyOwner = new HashMap<>();

            for (Map.Entry<String, Map<String, String>> fileEntry : perFile.entrySet()) {
                for (Map.Entry<String, String> kv : fileEntry.getValue().entrySet()) {
                    String owner = keyOwner.get(kv.getKey());
                    if (owner != null)
                        return ProcessingResult.error(LogStatus.ERROR,
                            "Duplicate config key [" + kv.getKey() + "] across the .conf files ["
                                + owner + "] and [" + fileEntry.getKey()
                                + "]; every config key must be set exactly once.", Map.of());

                    keyOwner.put(kv.getKey(), fileEntry.getKey());
                    effective.put(kv.getKey(), kv.getValue());
                }
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The .conf configuration layers resolved [" + effective.size()
                    + "] key(s).", effective);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while loading the .conf configuration layers.", e, Map.of());
        }
    }

    // SECTION — dir resolution seams (launcher-owned sysprops — the
    // generated app launcher always passes them; absent = layer off)

    // sysprop seam: -D<spec.configDirProperty>= — absent means NO
    // shipped layer (OS vars only for that layer; never an error).
    public static Path shippedDir(DotConfSpec spec) {
        if (spec == null)
            return null;

        return sysPropPath(spec.configDirProperty());
    }

    // sysprop seam first, then the IN-TREE default: the user overlay
    // lives at <parent of config dir>/<spec.overlayDirName()> — the
    // app root in the canonical tree (run.sh always passes both).
    // IN-TREE-ONLY contract (user mandate): NO
    // XDG_CONFIG_HOME/HOME//tmp fallback exists — without a
    // config dir there is no in-tree anchor and the overlay layer
    // is OFF (null = no overlay, never an error on read; the
    // spec edit command reports it honestly on write). The `base`
    // parameter is retained for signature symmetry — var values do
    // not influence dir resolution.
    public static Path overlayDir(LxVariablesInt base, DotConfSpec spec) {
        if (spec == null)
            return null;

        Path explicit = sysPropPath(spec.overlayDirProperty());
        if (explicit != null)
            return explicit;

        Path shipped = shippedDir(spec);
        if (shipped == null)
            return null;

        Path appRoot = shipped.toAbsolutePath().getParent();
        return appRoot == null ? null : appRoot.resolve(spec.overlayDirName());
    }

    // LIST — the *.conf RELATIVE PATHS actually present in ONE layer
    // dir ("x.conf" flat, "layer/module.conf" nested — the same
    // bounded scan loadValues runs). Diagnostics seam for "$ var-stats":
    // a missing/non-directory dir yields an EMPTY list (layer off is
    // not an error); an IO failure is an honest error result. Values
    // are never touched — file names only.
    public static ProcessingResult<List<String>> listConfFiles(
        Path dir
    ) {
        try {
            TreeSet<String> relPaths = new TreeSet<>();
            ProcessingResult<Void> scan = scanConfFiles(dir, "", 0, relPaths);

            if (scan != null && !scan.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot enumerate the .conf files in [" + dir + "]: "
                        + scan.getMessage(), List.of());

            return ProcessingResult.success(LogStatus.INFO,
                "The .conf layer [" + dir + "] holds [" + relPaths.size()
                    + "] file(s).", List.copyOf(relPaths));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while listing the .conf files in [" + dir + "].", e, List.of());
        }
    }

    // SECTION — internals

    // does `key` carry one of the manifest layer prefixes — i.e. could
    // the .conf layer have produced it? Used ONLY for the stale-override
    // prune: foreign-prefix overridden keys belong to other withAll
    // producers and are never touched.
    private static boolean ownsManifestPrefix(DotConfSpec spec, String key) {
        if (key == null || spec == null)
            return false;

        for (Set<String> prefixes : spec.filePrefixes().values())
            for (String prefix : prefixes)
                if (key.startsWith(prefix))
                    return true;

        return false;
    }

    private static Path sysPropPath(String property) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank())
            return null;

        return Paths.get(value.trim());
    }

    // collect the *.conf regular files of one layer dir into the
    // union set as '/'-separated RELATIVE PATHS ("x.conf" at the
    // root, "layer/module.conf" in subdirs). The scan RECURSES
    // subdirectories up to MAX_SCAN_DEPTH levels — deeper nesting
    // is out of contract and WARNED, never silently skipped. A
    // missing/non-directory dir contributes nothing. Returns null
    // on success or an error result on IO failure (never silent).
    private static ProcessingResult<Void> scanConfFiles(
        Path dir,
        String relPrefix,
        int depth,
        TreeSet<String> relPaths
    ) {
        if (dir == null || !Files.isDirectory(dir))
            return null;

        List<String> files = new ArrayList<>();
        List<String> subdirs = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (Files.isRegularFile(entry)
                    && entry.getFileName().toString().endsWith(".conf"))
                    files.add(entry.getFileName().toString());
                else if (Files.isDirectory(entry))
                    subdirs.add(entry.getFileName().toString());
            }
        }
        catch (IOException e) {
            return ProcessingResult.error(LogStatus.ERROR,
                "Cannot list the .conf files in [" + dir + "].", e);
        }

        for (String file : files)
            relPaths.add(relPrefix + file);

        int maxScanDepth = fetchMaxScanDepthBound();
        if (depth >= maxScanDepth) {
            for (String subdir : subdirs)
                ProcessingResult.error(LogStatus.WARNING,
                    "The .conf dir [" + dir.resolve(subdir)
                        + "] exceeds the config scan depth bound ["
                        + maxScanDepth + "]; its contents are not scanned.");

            return null;
        }

        for (String subdir : subdirs) {
            ProcessingResult<Void> nested = scanConfFiles(
                dir.resolve(subdir), relPrefix + subdir + "/", depth + 1,
                relPaths);
            if (nested != null && !nested.getSuccess())
                return nested;
        }

        return null;
    }

    // parse one layer file (when present) into the per-filename
    // merged map: prefix-set filter first (a key is admitted when it
    // starts with ANY of the file's prefixes; foreign keys ignored,
    // never an error), then the exception-key denylist (WARN + drop —
    // the key is never applied). Returns null when the file is absent.
    private static ProcessingResult<Boolean> parseInto(
        Path file,
        Set<String> prefixes,
        Map<String, String> merged,
        Set<String> exceptionKeys
    ) {
        if (file == null || !Files.isRegularFile(file))
            return null;

        ProcessingResult<Map<String, String>> parsed =
            DotConfParser.parseFile(file);

        if (parsed == null || !parsed.getSuccess() || parsed.getData() == null)
            return ProcessingResult.error(LogStatus.ERROR,
                parsed != null && parsed.getMessage() != null
                    ? parsed.getMessage() : "unparsable file");

        for (Map.Entry<String, String> entry : parsed.getData().entrySet()) {
            String key = entry.getKey();

            boolean admitted = false;
            for (String prefix : prefixes) {
                if (key.startsWith(prefix)) {
                    admitted = true;
                    break;
                }
            }
            if (!admitted)
                continue; // foreign-prefix key — ignored by contract

            if (exceptionKeys != null && exceptionKeys.contains(key)) {
                ProcessingResult.error(LogStatus.WARNING,
                    "The .conf file [" + file + "] sets the exception key ["
                        + key + "]; launcher/path seams cannot be .conf-edited —"
                        + " the key was dropped.");
                continue;
            }

            merged.put(key, entry.getValue());
        }

        return ProcessingResult.success(LogStatus.INFO, "parsed", true);
    }

    // the EFFECTIVE scan-depth bound — the latched
    // VariablesConfigurationsModule knob with the absent-module
    // default (MAX_SCAN_DEPTH). The getter is peek-based and never
    // constructs the registry, so CoreVarBootstrap-time resolves
    // (before the starter touches ModuleManager) observe the
    // default honestly and "$ rb-modules" reloads pick up
    // configured values
    private static int fetchMaxScanDepthBound() {
        try {
            return Math.max(1,
                ModuleManager.getVariablesConfigurations().VARIABLES_MAX_SCAN_DEPTH);
        }
        catch (Exception e) {
            return MAX_SCAN_DEPTH;
        }
    }
}
