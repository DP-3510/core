package io.github.dp3510.core.security;
// java
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxModuleSecInt;
import io.github.dp3510.core.interfaces.security.LxSecurityPolicyInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// reg-2 sensitive-store security policy (audit F30): the fail-closed
// counterpart of OpenSecurityPolicyModule for stores whose raw
// LxRegistryInt surface must stay reachable ONLY by the owning module.
// It is plugged into the SECRET_STORE ("core-secret-registry") and
// TOKEN_STORE ("core-token-registry") RegistryModule instances at
// construction, so once RegistryModule gates its read and mutation
// entry points through checkPermission, EVERY reference to the store —
// the owner's own getRegistryStore() getter, a consumer-held
// RegistryModule, or the registry manager's getRegistry(id) lookup —
// is policy-gated identically.
//
// the single authorized credential is the owner-bound capability object
// the owning module minted privately at construction (an unforgeable
// identity — never a String, never serialized, never logged). The
// policy compares by IDENTITY (==), not equals(): a foreign object that
// merely equals the credential is still denied. EVERY
// SecurityOperationKind — READ, WRITE, LOCK, UNLOCK, PROTECT,
// UNPROTECT — requires the credential; a null or foreign credential is
// denied with LogStatus.SECURITY. The permit is quiet
// (successWithoutOutput) because the gated operation emits its own
// outcome — one logical action must not double-log.
//
// fail-closed details: a null OWNER_CREDENTIAL can never match (the
// identity check requires a non-null bound credential), so a
// misconstructed policy denies everything instead of accidentally
// permitting null-credential callers; a null operation or a target
// without a security id is an ERROR, never a permit
public class OwnerCredentialSecurityPolicyModule implements LxSecurityPolicyInt {

    // VARIABLES
    public static final String POLICY_ID = "owner-credential";

    private final Object OWNER_CREDENTIAL;

    // CONSTRUCTORS
    // the credential is caller-minted (typically a private final Object
    // field of the store owner); it is stored by reference and never
    // copied, logged or compared by value
    public OwnerCredentialSecurityPolicyModule(
        Object ownerCredential
    ) {
        this.OWNER_CREDENTIAL = ownerCredential;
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
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the owner-credential policy because variable [security operation] is null.");
            }

            if (target == null || target.getSecurityId() == null || target.getSecurityId().isEmpty()) {
                ProcessingResult.error(LogStatus.ERROR, "Variable [security target] is null or has no security id.");
                return ProcessingResult.error(LogStatus.ERROR, "Cannot authorize through the owner-credential policy because variable [security target] is null or has no security id.");
            }

            // identity match only — the bound credential is an
            // unforgeable object reference; the null-guard keeps a
            // misconstructed (null-credential) policy fail-closed
            if (this.OWNER_CREDENTIAL != null && authorization == this.OWNER_CREDENTIAL)
                return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The owner-credential security policy authorizes the operation [" + operation + "] on the target [" + target.getSecurityId() + "].", Boolean.TRUE);

            return ProcessingResult.error(LogStatus.SECURITY, "Access denied: the store [" + target.getSecurityId() + "] requires the owner credential for the operation [" + operation + "].");
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while authorizing through the owner-credential policy.", e);
        }
    }

}
