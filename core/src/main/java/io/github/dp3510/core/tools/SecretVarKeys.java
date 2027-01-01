package io.github.dp3510.core.tools;
// java
import java.util.Set;

/**
 * Single source of truth for the DECLARED secret variables —
 * the var keys whose values core treats as secret-grade material
 * (secret-zero s4).
 *
 * <p>Members of {@link #DECLARED_SECRET_VAR_KEYS} are excluded from the
 * {@link VariablesModule#system()} snapshot, masked unconditionally by
 * the `$ var`/`$ var-get` terminal surface, and read through
 * {@link SecretVarProbe} (a one-shot live {@code char[]} probe) instead of
 * the retained {@code String} snapshot. The set is deliberately small and
 * verified: these are the ONLY variable keys consumed through the
 * secret {@code char[]} seams ({@code parseCharArray}/
 * {@code getSecretCharArray}/{@code readSecretCharArray}) in
 * {@code core/src/main}.
 *
 * <p>See {@code docs/core/secret-lifecycle.md} for the residual policy —
 * including the JVM floor ({@code ProcessEnvironment} still holds
 * {@code String} copies; core retains none) and the documented
 * runtime-override residual ({@code with}/{@code withAll} values are
 * {@code String}-typed by contract).
 *
 * @since 2.0.0
 */
public final class SecretVarKeys {

    /**
     * The complete set of declared secret variable names.
     * Unmodifiable; order is unspecified — sort before display.
     */
    public static final Set<String> DECLARED_SECRET_VAR_KEYS = Set.of(
        "VAULT_MODULE_SECRET_PATH",
        "VAULT_MODULE_SECRET_TOKEN",
        "NETWORK_MODULE_KEY_STORE_PWD",
        "NETWORK_MODULE_TRUST_STORE_PWD"
    );

    private SecretVarKeys(

    ) {

    }
}
