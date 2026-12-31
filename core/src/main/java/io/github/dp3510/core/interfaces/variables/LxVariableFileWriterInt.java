package io.github.dp3510.core.interfaces.variables;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;

/**
 * File-layer write seam for the runtime variable store: the contract an
 * application registers as an additional module when it owns a writable
 * file configuration layer (the app-owned {@code .conf} /
 * {@code application.properties} overlay set — see {@link
 * LxVariablesInt#withFileLayer}). {@code $ var-sync} consults this seam
 * for every runtime-edited key: a registered writer persists the
 * key/value pair into the active file layer so the value survives a
 * reload; an absent writer means spec-claimed keys cannot be saved and
 * the command reports that honestly.
 *
 * <p>Registration: {@code ModuleManager.addAdditionalModule(
 * LxVariableFileWriterInt.MODULE_KEY, writer)} during app bootstrap,
 * typically backed by the app's conf/properties overlay writer.
 * Implementations own their own key validation, manifest/denylist
 * rules and atomic-write discipline; core treats a returned error
 * {@link ProcessingResult} as "not persisted" and never retries or
 * interprets file contents.
 *
 * <p>Secret discipline: implementations MUST refuse to persist
 * declared secret var keys ({@code tools.SecretVarKeys}); core
 * additionally skips the writer entirely for those keys so a secret
 * value can never reach a file through this seam.
 *
 * @since 2.1.0
 */
public interface LxVariableFileWriterInt {

    /**
     * Additional-module registry key under which the active file-layer
     * writer is registered.
     */
    public static final String MODULE_KEY = "variable-file-writer";

    /**
     * Persists one variable value into the active file configuration
     * layer.
     *
     * @param key the variable key (never {@code null}/empty on the core
     *        call path)
     * @param value the value to persist; may be {@code null}-free by
     *        contract — core rejects null values before invoking
     * @return a {@link ProcessingResult} reporting whether the value
     *         was written; an error result leaves the file untouched
     *         or reports the failure honestly — it must never throw
     *         for expected validation/IO failures
     */
    public ProcessingResult<Boolean> setValue(
        String key,
        String value
    );
}
