package io.github.dp3510.core.config;
// core
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfVariableFileWriterRouter — the SINGLE LxVariableFileWriterInt
// the universal app-config surface latches under
// LxVariableFileWriterInt.MODULE_KEY ("variable-file-writer") when an
// app registers its DotConfSpec through DotConfSpecRegistry. It routes
// each "$ var-sync" persistence call to the ONE registered spec whose
// manifest claims the key's prefix — the same uniqueness partition
// the loader and DotConfWriter already enforce, so a persisted key
// always lands in the file a reload will actually read.
//
//   ROUTING   DotConfSpecRegistry.specForKey(key) — registration-order
//             deterministic; prefix-namespace collisions are rejected
//             at spec registration so first-match is unambiguous.
//             No owning spec -> honest error (the runtime value still
//             landed; only the file write is refused).
//
//   SECRETS   declared secret var keys are refused BEFORE any spec
//             resolution or file touch — same defense-in-depth
//             contract DotConfVariableFileWriter carries (core's
//             SetVariableCommand additionally skips the writer for
//             those keys entirely).
//
//   STATELSS  the router holds no per-spec state — it reads
//             DotConfSpecRegistry at call time, so specs registered
//             or unregistered later need no re-latch. It is safe to
//             share across the terminal lane.
public final class DotConfVariableFileWriterRouter
    implements LxVariableFileWriterInt {

    // CONSTRUCTORS — public so tests and diagnostics can exercise the
    // routing contract directly; the registry latches THE shared
    // instance (DotConfSpecRegistry.FILE_WRITER)
    public DotConfVariableFileWriterRouter(

    ) {

    }

    // LxVariableFileWriterInt — persist one var into the owning
    // spec's user overlay; never throws for expected failures
    @Override
    public ProcessingResult<Boolean> setValue(
        String key,
        String value
    ) {
        try {
            if (key != null
                && SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(key))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot persist the declared secret variable [" + key
                        + "] to the .conf file layer.", false);

            DotConfSpec spec = DotConfSpecRegistry.specForKey(key);

            if (spec == null)
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot persist the variable [" + key
                        + "] to the .conf file layer: no registered"
                        + " DotConfSpec claims a manifest prefix for it"
                        + " (registered apps: "
                        + registeredAppNames() + ").", false);

            // delegate to the per-spec writer — manifest routing,
            // exception-key denylist, key grammar, existing-file
            // validation, replace-in-place, atomic write and the
            // auto-created header all stay owned by DotConfWriter
            return new DotConfVariableFileWriter(spec).setValue(key, value);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while persisting the variable [" + key
                    + "] through the routed .conf file writer.", e,
                Boolean.FALSE);
        }
    }

    // diagnostic detail for the no-owner error — the registered app
    // names, never file contents or values
    private static String registeredAppNames() {
        try {
            StringBuilder names = new StringBuilder();
            for (DotConfSpec spec : DotConfSpecRegistry.snapshot()) {
                if (names.length() > 0)
                    names.append(", ");
                names.append(spec.appName());
            }

            return names.length() == 0 ? "none" : names.toString();
        }
        catch (Exception e) {
            return "unavailable";
        }
    }
}
