package io.github.dp3510.core.security;
// java
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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

    // the permit decision is a pure function of (operation, target
    // security id): authorize() runs on EVERY gated registry read, so
    // the quiet result is cached per key — the uncached path allocated
    // a fresh ProcessingResult plus its interpolated message string on
    // every call (the log pipeline's per-event module lookups alone
    // produced ~700MB of sampled allocation in a 96s UI session)
    private final Map<SecurityOperationKind, Map<String, ProcessingResult<Boolean>>> AUTHORIZE_RESULTS = new ConcurrentHashMap<>();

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
            String securityId = target != null ? target.getSecurityId() : null;
            String targetId = securityId != null ? securityId : "null";
            if (operation == null)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The open security policy authorizes the operation [null] on the target [" + targetId + "].", Boolean.TRUE);

            return this.AUTHORIZE_RESULTS
                .computeIfAbsent(operation, op -> new ConcurrentHashMap<>())
                .computeIfAbsent(targetId, id -> ProcessingResult.successWithoutOutput(LogStatus.INFO, "The open security policy authorizes the operation [" + operation + "] on the target [" + id + "].", Boolean.TRUE));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing through the open security policy.", e);
        }
    }

}
