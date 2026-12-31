package io.github.dp3510.core.config;
// java
import java.nio.file.Path;
// mvn
// core
import io.github.dp3510.core.interfaces.variables.LxVariableFileWriterInt;
import io.github.dp3510.core.tools.SecretVarKeys;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// DotConfVariableFileWriter — the LxVariableFileWriterInt adapter that
// binds the universal .conf write path (DotConfWriter) to core's
// file-layer persistence seam, so "$ var-sync" lands runtime-edited
// vars into the app's writable USER OVERLAY .conf file and the value
// survives the next overlay reload (build-architecture-standard S4;
// universal-app-config plan).
//
//   REGISTRATION — the consuming app registers ONE instance under
//            LxVariableFileWriterInt.MODULE_KEY ("variable-file-writer")
//            via ModuleManager.addAdditionalModule during bootstrap,
//            typically next to the DotConfOverlay.publishResolvedOverlay
//            call site (the lab binds its LabDotConf* spec here). Core's
//            "$ var-sync" consults the seam for every runtime-edited
//            key: an absent writer means spec-claimed keys cannot be
//            saved and the command says so honestly; a returned error
//            leaves the
//            file untouched or reports the failure — core never
//            retries or interprets file contents.
//
//   DELEGATION — every validation rule lives in DotConfWriter/DotConfSpec
//            (manifest prefix routing, exception-key denylist, key
//            grammar, CR/LF rejection, existing-file validation,
//            replace-in-place, atomic temp+move, auto-create header).
//            This adapter only maps the ProcessingResult<Path> write
//            outcome onto the ProcessingResult<Boolean> contract.
//
//   SECRETS — declared secret var keys (SecretVarKeys) are refused
//            BEFORE delegating: the interface contract requires the
//            implementation itself to reject them (core additionally
//            skips the writer for those keys — defense in depth, a
//            secret value must never reach a file through this seam).
//            Values and file contents are NEVER logged.
public final class DotConfVariableFileWriter implements LxVariableFileWriterInt {

    private final DotConfSpec spec;

    // CONSTRUCTORS — the spec is the same immutable app-injected
    // manifest the loader/writer already share; null is rejected
    // honestly at construction (a writer without a manifest could
    // never resolve a target file anyway)
    public DotConfVariableFileWriter(
        DotConfSpec spec
    ) {
        if (spec == null)
            throw new IllegalArgumentException(
                "DotConfVariableFileWriter requires a non-null DotConfSpec.");

        this.spec = spec;
    }

    // LxVariableFileWriterInt — persist one var into the active file
    // layer; never throws for expected validation/IO failures
    @Override
    public ProcessingResult<Boolean> setValue(
        String key,
        String value
    ) {
        try {
            if (key != null && SecretVarKeys.DECLARED_SECRET_VAR_KEYS.contains(key))
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot persist the declared secret variable [" + key
                        + "] to the .conf file layer.", false);

            ProcessingResult<Path> written = DotConfWriter.setValue(key, value, this.spec);

            if (written == null || !written.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR,
                    "Cannot persist the variable [" + key
                        + "] to the .conf file layer: "
                        + (written != null && written.getMessage() != null
                            ? written.getMessage() : "unknown write failure"),
                    false);

            return ProcessingResult.success(LogStatus.INFO,
                "The variable [" + key + "] was persisted to the .conf file layer.",
                Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while persisting the variable [" + key
                    + "] to the .conf file layer.", e, Boolean.FALSE);
        }
    }
}
