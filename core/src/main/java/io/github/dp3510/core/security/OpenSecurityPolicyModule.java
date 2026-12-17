package io.github.dp3510.core.security;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// sec-02 open security policy (D-SEC-3): authorizes EVERY
// SecurityOperationKind for ANY LxModuleSecInt target and ANY
// credential — the default policy of non-root registries and of
// objects whose protection is a pure coordination domain, so adopting
// the security contract changes no observable behavior. Selective
// policies (TokenAuthorizationPolicyModule, sec-03) are the
// counterparts plugged in by composition through the protected
// object's policy injection point
public class OpenSecurityPolicyModule implements LxSecurityPolicyInt {

    // VARIABLES
    public static final String POLICY_ID = "open";

    // CONSTRUCTORS
    public OpenSecurityPolicyModule(

    ) {

    }

    // GETTERS & SETTERS
    @Override
    public String getPolicyId() { return POLICY_ID; }

    // POLICY DECISION
    // a pure permit: the decision is quiet because the gated operation
    // emits its own outcome — one logical action must not double-log
    @Override
    public ProcessingResult<Boolean> authorize(
        SecurityOperationKind operation,
        LxModuleSecInt target,
        Object authorization
    ) {
        try {
            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The open security policy authorizes the operation [" + operation + "] on the target [" + (target != null ? target.getSecurityId() : "null") + "].", Boolean.TRUE);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing through the open security policy.", e);
        }
    }

}
