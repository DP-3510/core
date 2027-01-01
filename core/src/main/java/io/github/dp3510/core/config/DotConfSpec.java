package io.github.dp3510.core.config;
// java
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

// DotConfSpec — the app-injected configuration of the universal .conf
// overlay machinery (io.github.dp3510.core.config). Every DP-3510 app
// supplies ONE spec describing its own two-layer configs contract;
// the parser/loader/writer stay identical across apps — the same
// principle as $ rb-ui / UiRebuildRegistry: the mechanism is SDK
// infrastructure, the manifest is app data.
//
//   appName            diagnostic label of the consuming app
//                      (e.g. "ui-component-lab") — used in warnings
//                      and docs, never in path resolution.
//   configDirProperty  sysprop naming the SHIPPED configs dir
//                      (e.g. "ui.lab.config.dir" — the canonical
//                      <app>/configs, read-only). Absent = that
//                      layer is OFF (never an error).
//   overlayDirProperty sysprop naming the USER OVERLAY dir
//                      explicitly (e.g. "ui.lab.config.overlay").
//                      Absent -> the in-tree default below.
//   overlayDirName     in-tree default overlay dir name resolved
//                      as the PARENT of the shipped configs dir
//                      (the app root in the canonical tree) —
//                      e.g. "config-overlay" -> <app>/config-overlay/.
//                      IN-TREE-ONLY CONTRACT (user mandate): there
//                      is deliberately NO XDG_CONFIG_HOME/HOME//tmp
//                      fallback — without configDirProperty there is
//                      no in-tree anchor and the overlay layer is
//                      OFF (null = no overlay, never an error on
//                      read; the writer reports it honestly).
//   filePrefixes       the per-layer RELATIVE-PATH -> prefix-SET
//                      manifest, an ORDERED map of files
//                      (deterministic enumeration) whose values are
//                      ORDERED prefix sets. Keys are paths relative
//                      to the layer root using '/' separators — a
//                      flat "ui-sdk.conf" or a nested
//                      "core/file-logging.conf" are both legal, and
//                      the overlay dir mirrors the same subpath
//                      (configs/core/x.conf <-> config-overlay/core/
//                      x.conf). Files may live in subdirectories up
//                      to DotConfOverlay.MAX_SCAN_DEPTH levels deep;
//                      the scan is bounded and non-recursive beyond
//                      that. One file may claim SEVERAL prefixes —
//                      a single config module can own multiple
//                      env-var families, and the manifest IS the
//                      uniqueness partition: a key legally belongs
//                      to exactly one *.conf file. A *.conf file
//                      whose relative path is not in the manifest
//                      is WARNED and skipped.
//   exceptionKeys      launcher/path seams consumed OUTSIDE the
//                      config-module machinery — WARNED and DROPPED
//                      on read, REJECTED on write (a .conf line for
//                      them would pretend to reload).
//   editCommand        the command shown in auto-created overlay
//                      file headers (e.g. "$ lab-config-set").
//   reloadCommand      the command shown in auto-created overlay
//                      file headers that applies edits
//                      (e.g. "$ lab-reload-all-config").
//
// The spec is immutable and safe to share; build it once per app
// (a private static final) and pass it to every DotConf* call.
public final class DotConfSpec {

    private final String appName;
    private final String configDirProperty;
    private final String overlayDirProperty;
    private final String overlayDirName;
    private final Map<String, Set<String>> filePrefixes;
    private final Set<String> exceptionKeys;
    private final String editCommand;
    private final String reloadCommand;

    public DotConfSpec(
        String appName,
        String configDirProperty,
        String overlayDirProperty,
        String overlayDirName,
        Map<String, Set<String>> filePrefixes,
        Set<String> exceptionKeys,
        String editCommand,
        String reloadCommand
    ) {
        if (appName == null || appName.isBlank())
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-blank appName.");
        if (configDirProperty == null || configDirProperty.isBlank())
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-blank configDirProperty.");
        if (overlayDirProperty == null || overlayDirProperty.isBlank())
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-blank overlayDirProperty.");
        if (overlayDirName == null || overlayDirName.isBlank())
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-blank overlayDirName.");
        if (filePrefixes == null || filePrefixes.isEmpty())
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-empty file-prefix manifest.");
        if (exceptionKeys == null)
            throw new IllegalArgumentException(
                "DotConfSpec requires a non-null exception-key set.");

        // defensive ordered copies — the manifest is the uniqueness
        // partition and its iteration order is the prefix-routing
        // order (first file match wins in DotConfWriter), so it must
        // stay a LinkedHashMap of LinkedHashSets, never Map.copyOf /
        // Set.copyOf (unordered)
        Map<String, Set<String>> manifestCopy = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> entry : filePrefixes.entrySet()) {
            if (entry.getKey() == null)
                throw new IllegalArgumentException(
                    "DotConfSpec file-prefix manifest keys must be non-null relative .conf paths.");

            validateManifestPath(entry.getKey());
            if (entry.getValue() == null || entry.getValue().isEmpty())
                throw new IllegalArgumentException(
                    "DotConfSpec file-prefix manifest entry [" + entry.getKey()
                        + "] requires a non-empty prefix set.");

            Set<String> prefixCopy = new LinkedHashSet<>();
            for (String prefix : entry.getValue()) {
                if (prefix == null || prefix.isBlank())
                    throw new IllegalArgumentException(
                        "DotConfSpec file-prefix manifest entry [" + entry.getKey()
                            + "] contains a null/blank prefix.");
                prefixCopy.add(prefix);
            }
            manifestCopy.put(entry.getKey(),
                Collections.unmodifiableSet(prefixCopy));
        }

        this.appName = appName;
        this.configDirProperty = configDirProperty;
        this.overlayDirProperty = overlayDirProperty;
        this.overlayDirName = overlayDirName;
        this.filePrefixes = Collections.unmodifiableMap(manifestCopy);
        this.exceptionKeys = Set.copyOf(exceptionKeys);
        this.editCommand = editCommand == null ? "" : editCommand;
        this.reloadCommand = reloadCommand == null ? "" : reloadCommand;
    }

    // MANIFEST PATH — a manifest key is a '/'-separated path relative
    // to the layer root: "core.conf" (flat) and "core/file-logging.conf"
    // (nested) are both legal; absolute paths, backslashes, empty or
    // dot segments and non-.conf names are rejected up front so a
    // manifest entry can never escape the layer dir or name a file
    // the loader would not scan.
    private static void validateManifestPath(
        String path
    ) {
        if (path.isBlank())
            throw new IllegalArgumentException(
                "DotConfSpec file-prefix manifest keys must be non-blank relative .conf paths.");

        if (path.startsWith("/") || path.indexOf('\\') >= 0
            || path.indexOf('\0') >= 0)
            throw new IllegalArgumentException(
                "DotConfSpec file-prefix manifest key [" + path
                    + "] must be a '/'-separated path relative to the layer root.");

        if (!path.endsWith(".conf"))
            throw new IllegalArgumentException(
                "DotConfSpec file-prefix manifest key [" + path
                    + "] must name a .conf file.");

        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.equals(".")
                || segment.equals(".."))
                throw new IllegalArgumentException(
                    "DotConfSpec file-prefix manifest key [" + path
                        + "] contains an illegal path segment.");
        }
    }

    // ACCESSORS
    public String appName() {
        return appName;
    }

    public String configDirProperty() {
        return configDirProperty;
    }

    public String overlayDirProperty() {
        return overlayDirProperty;
    }

    public String overlayDirName() {
        return overlayDirName;
    }

    // file -> ordered prefix set; a key belongs to the file when it
    // starts with ANY of the file's prefixes. Map keys are RELATIVE
    // PATHS from the layer root ('/'-separated — flat "x.conf" or
    // nested "layer/module.conf"), never absolute paths.
    public Map<String, Set<String>> filePrefixes() {
        return filePrefixes;
    }

    // MANIFEST LOOKUP — the relative .conf path whose prefix set
    // claims the key, or null when no file in this spec's manifest
    // owns it. Manifest iteration order is the declaration order
    // (LinkedHashMap) and prefix uniqueness inside the spec makes
    // the first match unambiguous. Combined with
    // DotConfSpecRegistry.specForKey this exposes WHICH layer file
    // owns a config key — e.g. "ui-component-lab/ui-component-lab.conf"
    // (the app's own layer dir) vs "core/file-logging.conf" (a core
    // layer file inside the same app manifest) — for honest per-key
    // classification such as the $ var application-variable legend.
    public String manifestFileForKey(
        String key
    ) {
        if (key == null || key.isBlank())
            return null;

        for (Map.Entry<String, Set<String>> entry : filePrefixes.entrySet()) {
            for (String prefix : entry.getValue()) {
                if (key.startsWith(prefix))
                    return entry.getKey();
            }
        }

        return null;
    }

    public Set<String> exceptionKeys() {
        return exceptionKeys;
    }

    public String editCommand() {
        return editCommand;
    }

    public String reloadCommand() {
        return reloadCommand;
    }
}
