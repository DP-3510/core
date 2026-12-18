package io.github.dp3510.core.security;
// java
import java.util.Set;
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RootProtectionModule;
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// sec-03 registry-unlock token type (D-SEC-8): the registered
// LxTokenTypeInt that subsumes the retired specialized unlock-token
// class. A token
// of this type carries the UNLOCK privilege for exactly ONE registry —
// the scope binds (targetSecurityId = registry id,
// permittedOperations subset of {UNLOCK, WRITE}); the composition root
// issues it scoped to the core root registry ("core-root"). The type
// itself is target-agnostic: validateScope accepts any non-empty target
// so the same type can back unlock credentials for other protected
// registries, while the ops set is fixed to the registry protection
// domain.
//
// limits: the active-token cap is resolved lazily from the latched
// RootProtectionModule.ROOT_PROTECTION_MAX_ACTIVE_TOKENS (section 03
// mode config, open question Q-3) with DEFAULT_MAX_ACTIVE_TOKENS as the
// fail-safe when the module is absent — the same 8 the env builder
// defaults to. No TTL (null) and the manager-default secret length,
// matching the unlimited-lifetime capability the retired token had;
// revocation through LxTokenManagerInt is the kill switch. Tokens of
// this type are NOT single-use: one issued credential authorizes every
// UNLOCK/WRITE validation until revoked or expired, exactly like the
// reusable unlock token it replaces
public class RegistryUnlockTokenTypeModule implements LxTokenTypeInt {

    // VARIABLES
    public static final String TYPE_ID = "registry-unlock";

    private static final int DEFAULT_MAX_ACTIVE_TOKENS = 8;
    private static final int MANAGER_DEFAULT_SECRET_LENGTH = 0;

    // CONSTRUCTORS
    public RegistryUnlockTokenTypeModule(

    ) {

    }

    // GETTERS & SETTERS
    @Override
    public String getTypeId() { return TYPE_ID; }

    @Override
    public int getMaxActiveTokens() {
        try {
            RootProtectionModule rootProtection = ModuleManager.getModule(RootProtectionModule.class);

            if (rootProtection == null || rootProtection.ROOT_PROTECTION_MAX_ACTIVE_TOKENS < 1)
                return DEFAULT_MAX_ACTIVE_TOKENS;

            return rootProtection.ROOT_PROTECTION_MAX_ACTIVE_TOKENS;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while resolving the registry-unlock token limit.", e);
            return DEFAULT_MAX_ACTIVE_TOKENS;
        }
    }

    @Override
    public int getSecretLengthChars() { return MANAGER_DEFAULT_SECRET_LENGTH; }

    @Override
    public Long getDefaultTtlMicros() { return null; }

    @Override
    public boolean isSingleUse() { return false; }

    // FSR-03 / SEC-004: the registry-unlock credential is the root
    // UNLOCK privilege — minting it through the generic public
    // LxTokenManagerInt.issueToken path would let any in-process caller
    // forge a root credential, so issuance is restricted to the
    // composition-root privileged channel
    // (TokenManagerModule.issuePrivilegedToken, reached through
    // RegistryBootstrapModule.issueRootUnlockToken)
    @Override
    public boolean isPubliclyIssuable() { return false; }

    // VALIDATORS
    // issuance-time scope validation: the target must be a concrete
    // registry security id and the permitted operations must stay inside
    // the registry protection domain {UNLOCK, WRITE} — a scope carrying
    // READ or any foreign operation kind is rejected
    @Override
    public ProcessingResult<Boolean> validateScope(
        LxTokenScopeInt scope
    ) {
        try {
            if (scope == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [scope] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot validate the registry-unlock token scope because variable [scope] is null.");
            }

            String targetSecurityId = scope.getTargetSecurityId();
            if (targetSecurityId == null || targetSecurityId.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [target security id] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot validate the registry-unlock token scope because variable [target security id] is null or empty.");
            }

            Set<SecurityOperationKind> permittedOperations = scope.getPermittedOperations();
            if (permittedOperations == null || permittedOperations.isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [permitted operations] is null or empty.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot validate the registry-unlock token scope because variable [permitted operations] is null or empty.");
            }

            SecurityOperationKind[] operations = permittedOperations.toArray(new SecurityOperationKind[0]);
            for (int i = 0; i < operations.length; i++) {
                SecurityOperationKind operation = operations[i];
                if (operation != SecurityOperationKind.UNLOCK && operation != SecurityOperationKind.WRITE) {
                    ProcessingResult.error(LogStatus.WARNING, "The registry-unlock token scope permits the foreign operation [" + operation + "].");
                    return ProcessingResult.error(LogStatus.WARNING, "Cannot validate the registry-unlock token scope because it permits the foreign operation [" + operation + "].");
                }
            }

            return ProcessingResult.success(LogStatus.INFO, "The registry-unlock token scope was validated for target [" + targetSecurityId + "].", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while validating the registry-unlock token scope.", e);
        }
    }

    // usage-time policy hook: the scope check inside
    // LxTokenManagerInt.validateToken already enforces the bound target
    // and the {UNLOCK, WRITE} operation set, so the type adds no further
    // restriction — the default scope-only decision
    @Override
    public ProcessingResult<Boolean> authorizeUse(
        LxTokenInt token,
        SecurityOperationKind operation,
        String targetSecurityId
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The registry-unlock token type authorizes the operation [" + operation + "] on target [" + targetSecurityId + "].", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing the registry-unlock token use.", e);
        }
    }

}
