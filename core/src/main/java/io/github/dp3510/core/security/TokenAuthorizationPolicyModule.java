package io.github.dp3510.core.security;
// java
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
// own
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// sec-03 token-authorization security policy (section 02, interface
// point 1): the selective counterpart of OpenSecurityPolicyModule. The
// protected object plugs this policy in through its policy injection
// point (RegistryModule's LxSecurityPolicyInt constructor overload);
// every checkPermission decision is delegated to
// LxTokenManagerInt.validateToken, so the full token pipeline — record
// exists, ACTIVE/not-expired, scope permits (operation, target), type
// authorizeUse, constant-time secret match, single-use consume — runs
// inside the token manager's TOKEN_LOCK with post-lock audit events.
//
// the token manager is resolved lazily through
// ModuleManager.getTokenManager() on every decision so a replaced or
// late-seeded manager is always the live one; a constructor-injected
// manager pins a specific instance for tests. A null manager or a
// non-LxTokenInt credential is denied with LogStatus.SECURITY — the
// policy fails closed, never open
public class TokenAuthorizationPolicyModule implements LxSecurityPolicyInt {

    // VARIABLES
    public static final String POLICY_ID = "token-authorization";

    private final LxTokenManagerInt TOKEN_MANAGER;

    // CONSTRUCTORS
    // lazy variant: resolves ModuleManager.getTokenManager() per decision
    public TokenAuthorizationPolicyModule(

    ) {
        this(null);
    }

    // pinned variant: binds one manager instance (tests, composition
    // roots that already hold the concrete manager)
    public TokenAuthorizationPolicyModule(
        LxTokenManagerInt tokenManager
    ) {
        this.TOKEN_MANAGER = tokenManager;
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
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the token policy because variable [security operation] is null.");
            }

            if (target == null || target.getSecurityId() == null || target.getSecurityId().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security target] is null or has no security id.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the token policy because variable [security target] is null or has no security id.");
            }

            if (!(authorization instanceof LxTokenInt)) {
                ProcessingResult.error(LogStatus.SECURITY, "Access denied: the authorization credential is not a token.");
                return ProcessingResult.error(LogStatus.SECURITY, "Access denied: the authorization credential is not a token.");
            }

            LxTokenManagerInt tokenManager = this.TOKEN_MANAGER != null ? this.TOKEN_MANAGER : ModuleManager.getTokenManager();
            if (tokenManager == null) {
                ProcessingResult.error(LogStatus.SECURITY, "Access denied: the token manager is not available.");
                return ProcessingResult.error(LogStatus.SECURITY, "Access denied: the token manager is not available.");
            }

            // the manager emits its own TOKEN_VALIDATED /
            // TOKEN_VALIDATION_DENIED audit event post-lock; returning
            // its result unwrapped keeps exactly one outcome per
            // decision — the gated operation emits its own event on top
            return tokenManager.validateToken((LxTokenInt) authorization, operation, target.getSecurityId());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing through the token policy.", e);
        }
    }

}
