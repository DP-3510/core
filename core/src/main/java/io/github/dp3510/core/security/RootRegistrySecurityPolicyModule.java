package io.github.dp3510.core.security;
// java
// mvn
// core
// own
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// rgp-4b root-registry security policy (section 03 D3, review-sec-03
// findings O-1/O-2): the credential-aware variant plugged into the
// production root registry by
// RegistryManagerModule.createWithRootRegistry. It is the selective
// counterpart of OpenSecurityPolicyModule composed over
// TokenAuthorizationPolicyModule:
//
// - an LxTokenInt credential is delegated to the token-authorization
//   policy unwrapped, so the full LxTokenManagerInt.validateToken
//   pipeline decides — record exists, ACTIVE/not-expired, scope
//   permits (operation, target security id), type authorizeUse,
//   constant-time secret match — with exactly one TOKEN_VALIDATED /
//   TOKEN_VALIDATION_DENIED audit outcome per decision;
// - a NULL credential is permitted ONLY for LOCK, the single
//   unprivileged transition of D-SEC-3 ("requestLock stays
//   unprivileged" — locking only ever restricts, and
//   RegistryBootstrapModule.completeBootstrap's
//   rootRegistry.requestLock() must keep working without a token);
//   every other operation without a credential is denied here rather
//   than downstream, because checkPermission must not authorize a
//   transition the root protection rules reserve for token holders —
//   the registry's structural isUnlockTokenApplicable gate stays as
//   the second layer for open-policy roots;
// - a non-null non-token credential is denied outright.
//
// the policy fails closed, never open. Both protection modes share it:
// section 03 D2 fixes the STRICT_PROTECTION / DYNAMIC_ACCESS difference
// to token ISSUANCE availability only (isRootTokenIssuancePermitted),
// never to validation — a valid token authorizes identically in both
public class RootRegistrySecurityPolicyModule implements LxSecurityPolicyInt {

    // VARIABLES
    public static final String POLICY_ID = "root-registry-security";

    private final TokenAuthorizationPolicyModule TOKEN_POLICY;

    // CONSTRUCTORS
    // lazy variant: the delegated token policy resolves
    // ModuleManager.getTokenManager() per decision
    public RootRegistrySecurityPolicyModule(

    ) {
        this(null);
    }

    // pinned variant: binds one token manager instance through the
    // delegated policy (tests, composition roots that already hold the
    // concrete manager); a null manager keeps the lazy resolution
    public RootRegistrySecurityPolicyModule(
        LxTokenManagerInt tokenManager
    ) {
        this.TOKEN_POLICY = new TokenAuthorizationPolicyModule(tokenManager);
    }

    // GETTERS & SETTERS
    @Override
    public String getPolicyId() { return POLICY_ID; }

    // POLICY DECISION
    @Override
    public ProcessingResult<Boolean> authorize(
        SecurityOperationKind operation,
        LxModuleSecInt target,
        Object authorization
    ) {
        try {
            if (operation == null) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security operation] is null.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the root registry security policy because variable [security operation] is null.");
            }

            if (target == null || target.getSecurityId() == null || target.getSecurityId().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security target] is null or has no security id.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the root registry security policy because variable [security target] is null or has no security id.");
            }

            // a token credential takes the full validation pipeline;
            // the delegated policy returns the manager's result
            // unwrapped so exactly one audit outcome is emitted per
            // decision — the gated operation emits its own on top
            if (authorization instanceof LxTokenInt)
                return this.TOKEN_POLICY.authorize(operation, target, authorization);

            if (authorization == null) {
                // LOCK is the only unprivileged transition (D-SEC-3):
                // it only ever restricts the registry, so the bootstrap
                // requestLock path needs no credential; the permit is
                // quiet because the gated operation emits its own
                // outcome — one logical action must not double-log
                if (operation == SecurityOperationKind.LOCK)
                    return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The root registry security policy authorizes the unprivileged LOCK transition without a credential.", Boolean.TRUE);

                ProcessingResult.error(LogStatus.SECURITY, "Access denied: the root registry requires a token credential for the operation [" + operation + "].");
                return ProcessingResult.error(LogStatus.SECURITY, "Access denied: the root registry requires a token credential for the operation [" + operation + "].");
            }

            ProcessingResult.error(LogStatus.SECURITY, "Access denied: the authorization credential is not a token.");
            return ProcessingResult.error(LogStatus.SECURITY, "Access denied: the authorization credential is not a token.");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing through the root registry security policy.", e);
        }
    }

}
