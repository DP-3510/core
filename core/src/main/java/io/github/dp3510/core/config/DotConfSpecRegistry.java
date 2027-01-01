package io.github.dp3510.core.config;
// java
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfSpecRegistry — the UNIVERSAL app-config registration seam
// (universal-app-config plan S6): an app declares its file-config
// contract ONCE by registering its DotConfSpec here, and the file
// layer comes for free — the routed file persistence behind "$ var-sync"
// (DotConfVariableFileWriterRouter latched under
// LxVariableFileWriterInt.MODULE_KEY), the overlay resolve at boot and
// on consumer-invoked reloads (DotConfOverlay / DotConfSpecReloader),
// and per-key provenance in "$ var". Variable INTERACTION stays on the
// unified var-* surface regardless of source — there is no separate
// config command family. Zero per-app command or writer classes.
//
//   KEYED      by DotConfSpec.appName() — one spec per app identity;
//              a process hosts few apps (a layered app like the lab
//              covers ALL its layers inside ONE manifest, exactly
//              like LabDotConfOverlay.spec() does today).
//
//   BOUNDS     MAX_DOTCONF_SPECS caps live registrations — apps per
//              process are few; the cap rejects pathological
//              registration honestly.
//
//   PREFIXES   every spec's manifest prefixes form ONE global
//              namespace: a key must route to exactly ONE spec for
//              "$ var-sync" and the file writer. A new
//              spec whose prefixes intersect — identically OR by
//              startsWith nesting — an already-registered spec's
//              prefixes is an honest registration error (ambiguous
//              routing is rejected up front, never resolved by
//              registration order silently).
//
//   WRITER     registration latches the shared
//              DotConfVariableFileWriterRouter under
//              LxVariableFileWriterInt.MODULE_KEY so "$ var-sync"
//              persists through whichever spec owns the key's
//              prefix — no app wiring. A FOREIGN writer already
//              occupying the seam is an honest registration error
//              and the spec registration rolls back (no half state:
//              a registered spec without its persistence path would
//              pretend file-config works).
//
//   THREADING  every method is synchronized; snapshot() returns a
//              detached list so callers never iterate under the
//              registry monitor. Registration happens on the app's
//              bootstrap lane; command reads come from the terminal
//              lane.
public final class DotConfSpecRegistry {

    // CONSTANTS
    // declared residency bound DEFAULT — apps per process are few;
    // the cap rejects pathological registration honestly. The
    // EFFECTIVE bound is the VARIABLES_MAX_DOTCONF_SPECS knob on the
    // latched VariablesConfigurationsModule (absent-module default =
    // this constant), resolved lazily at registration time
    public static final int MAX_DOTCONF_SPECS = 8;

    // the shared routed writer — ONE instance latched under
    // LxVariableFileWriterInt.MODULE_KEY; it resolves the owning
    // spec per key at call time so later registrations need no
    // re-latch
    private static final DotConfVariableFileWriterRouter FILE_WRITER =
        new DotConfVariableFileWriterRouter();

    // VARIABLES — appName -> spec; LinkedHashMap = registration
    // order, the deterministic save/fan-out order
    private static final Map<String, DotConfSpec> SPECS = new LinkedHashMap<>();

    private DotConfSpecRegistry() { }

    // REGISTRATION — declarative and idempotent: re-registering the
    // SAME spec instance is a success no-op (a repeated app bootstrap
    // in one JVM stays safe); a DIFFERENT spec under an existing
    // appName, a prefix-namespace collision, or a full registry is an
    // honest error. On success the routed file writer is latched (or
    // verified) under LxVariableFileWriterInt.MODULE_KEY — a latch
    // failure rolls the registration back.
    public static synchronized ProcessingResult<Boolean> register(
        DotConfSpec spec
    ) {
        try {
            if (spec == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a null DotConfSpec.", false);

            String appName = spec.appName();
            if (appName == null || appName.isBlank())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register a DotConfSpec without an app name.", false);

            DotConfSpec existing = SPECS.get(appName);

            if (existing == spec) {
                // idempotent re-registration still verifies the
                // writer latch — a latch removed out-of-band is
                // restored here rather than left silently missing
                ProcessingResult<Boolean> writerLatch = latchFileWriter();
                if (writerLatch == null || !writerLatch.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR,
                        "The DotConfSpec [" + appName
                            + "] is registered but its file-layer writer"
                            + " seam is not latched: "
                            + (writerLatch != null && writerLatch.getMessage() != null
                                ? writerLatch.getMessage() : "no result"), false);

                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The DotConfSpec [" + appName + "] is already registered.", true);
            }

            if (existing != null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register the DotConfSpec [" + appName
                        + "]: a different spec is already registered under that app name.", false);

            int maxDotConfSpecs = fetchMaxDotConfSpecsBound();
            if (SPECS.size() >= maxDotConfSpecs)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register the DotConfSpec [" + appName
                        + "]: the spec bound [" + maxDotConfSpecs + "] is reached.", false);

            // prefix-namespace uniqueness: a config key must route to
            // exactly ONE spec — identical prefixes AND startsWith
            // nesting both make routing ambiguous, so both are
            // rejected up front
            for (DotConfSpec other : SPECS.values()) {
                for (Set<String> prefixes : spec.filePrefixes().values()) {
                    for (String prefix : prefixes) {
                        for (Set<String> otherPrefixes : other.filePrefixes().values()) {
                            for (String otherPrefix : otherPrefixes) {
                                if (prefix.equals(otherPrefix)
                                    || prefix.startsWith(otherPrefix)
                                    || otherPrefix.startsWith(prefix))
                                    return ProcessingResult.error(LogStatus.ERROR,
                                        "Cannot register the DotConfSpec [" + appName
                                            + "]: its prefix [" + prefix
                                            + "] collides with the prefix [" + otherPrefix
                                            + "] already claimed by the spec [" + other.appName()
                                            + "]; every config-key prefix must route to exactly one spec.", false);
                            }
                        }
                    }
                }
            }

            SPECS.put(appName, spec);

            ProcessingResult<Boolean> writerLatch = latchFileWriter();
            if (writerLatch == null || !writerLatch.getSuccess()) {
                // honest rollback — a spec without its persistence
                // path would pretend "$ var-sync" file writes work
                SPECS.remove(appName);

                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot register the DotConfSpec [" + appName
                        + "]: the file-layer writer seam could not be latched: "
                        + (writerLatch != null && writerLatch.getMessage() != null
                            ? writerLatch.getMessage() : "no result"), false);
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The DotConfSpec [" + appName + "] was registered; the routed"
                    + " file-layer writer is active under ["
                    + LxVariableFileWriterInt.MODULE_KEY + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while registering a DotConfSpec.", e);
        }
    }

    // UNREGISTRATION — identity-checked like ModuleRebuildRegistry:
    // the supplied spec must BE the registered instance; an unknown
    // appName or a mismatched instance is an honest error. When the
    // LAST spec leaves, the routed writer latch is released (only
    // when it is still OUR router — a foreign replacement is never
    // touched).
    public static synchronized ProcessingResult<Boolean> unregister(
        DotConfSpec spec
    ) {
        try {
            if (spec == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister a null DotConfSpec.", false);

            String appName = spec.appName();
            DotConfSpec existing = appName == null ? null : SPECS.get(appName);

            if (existing == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister the DotConfSpec [" + appName
                        + "]: no spec is registered under that app name.", false);

            if (existing != spec)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot unregister the DotConfSpec [" + appName
                        + "]: the supplied spec is not the registered instance.", false);

            SPECS.remove(appName);

            if (SPECS.isEmpty()) {
                try {
                    Object writer = ModuleManager.getAdditionalModules(
                        LxVariableFileWriterInt.MODULE_KEY);

                    if (writer == FILE_WRITER)
                        ModuleManager.removeAdditionalModule(
                            LxVariableFileWriterInt.MODULE_KEY);
                }
                catch (Exception e) {
                    ProcessingResult.error(LogStatus.WARNING,
                        "The routed file-layer writer could not be released"
                            + " after the last DotConfSpec was unregistered.", e);
                }
            }

            return ProcessingResult.success(LogStatus.INFO,
                "The DotConfSpec [" + appName + "] was unregistered.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while unregistering a DotConfSpec.", e);
        }
    }

    // LOOKUP — by app name; null when absent (honest empty, never an
    // exception)
    public static synchronized DotConfSpec find(
        String appName
    ) {
        try {
            return appName == null ? null : SPECS.get(appName);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving a DotConfSpec.", e);
            return null;
        }
    }

    // LOOKUP — the ONE spec whose manifest claims the key's prefix,
    // or null when no registered spec owns it. Registration-order
    // iteration is deterministic; prefix-namespace uniqueness
    // (enforced at register()) makes "first match" unambiguous.
    public static synchronized DotConfSpec specForKey(
        String key
    ) {
        try {
            if (key == null || key.isBlank())
                return null;

            for (DotConfSpec spec : SPECS.values()) {
                for (Set<String> prefixes : spec.filePrefixes().values()) {
                    for (String prefix : prefixes) {
                        if (key.startsWith(prefix))
                            return spec;
                    }
                }
            }

            return null;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while resolving the DotConfSpec for a config key.", e);
            return null;
        }
    }

    // READS
    public static synchronized int size() {
        try {
            return SPECS.size();
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while counting DotConfSpecs.", e);
            return 0;
        }
    }

    // detached registration-ordered snapshot — the "$ var-sync" /
    // reload fan-out iteration order; safe to walk off-monitor
    public static synchronized List<DotConfSpec> snapshot() {
        try {
            return new ArrayList<>(SPECS.values());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while snapshotting the DotConfSpec registry.", e);
            return List.of();
        }
    }

    // the latched routed writer instance (diagnostics/tests)
    public static DotConfVariableFileWriterRouter fileWriter() {
        return FILE_WRITER;
    }

    // INTERNALS

    // the EFFECTIVE residency bound — the latched
    // VariablesConfigurationsModule knob with the absent-module
    // default (MAX_DOTCONF_SPECS). The getter is peek-based and
    // never constructs the registry, so pre-bootstrap and
    // hermetic-test registrations observe the default honestly
    private static int fetchMaxDotConfSpecsBound() {
        try {
            return Math.max(1,
                ModuleManager.getVariablesConfigurations().VARIABLES_MAX_DOTCONF_SPECS);
        }
        catch (Exception e) {
            return MAX_DOTCONF_SPECS;
        }
    }

    // latch (or verify) the shared routed writer under
    // the core file-writer seam. Absent seam -> add; our router ->
    // ok (it resolves specs dynamically); ANY foreign occupant ->
    // honest error so registration can roll back.
    private static ProcessingResult<Boolean> latchFileWriter() {
        try {
            Object existing = ModuleManager.getAdditionalModules(
                LxVariableFileWriterInt.MODULE_KEY);

            if (existing == FILE_WRITER)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                    "The routed file-layer writer is already latched.", true);

            if (existing != null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "The additional module [" + LxVariableFileWriterInt.MODULE_KEY
                        + "] is already occupied by a foreign writer; remove the"
                        + " app's manual registration so the universal routed writer"
                        + " can be latched.", false);

            if (!ModuleManager.addAdditionalModule(
                LxVariableFileWriterInt.MODULE_KEY, FILE_WRITER))
                return ProcessingResult.error(LogStatus.ERROR,
                    "The additional module [" + LxVariableFileWriterInt.MODULE_KEY
                        + "] registration was rejected by the module registry.", false);

            return ProcessingResult.success(LogStatus.INFO,
                "The routed file-layer writer was latched under ["
                    + LxVariableFileWriterInt.MODULE_KEY + "].", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while latching the routed file-layer writer.", e);
        }
    }
}
