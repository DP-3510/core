package io.github.dp3510.core.security;
// java
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// AUD-002 TOK-01 / D-SEC-4: the per-token permitted-operation value
// object. A scope binds a token to exactly ONE target security id and a
// fixed set of SecurityOperationKind values; permits() is the only
// decision surface and requires BOTH the bound target and a permitted
// operation. The operation set is copied defensively on construction and
// exposed only as an unmodifiable view.
public class TokenScopeModule implements LxTokenScopeInt {

    // VARIABLES
    private final String TARGET_SECURITY_ID;
    private final Set<SecurityOperationKind> PERMITTED_OPERATIONS;

    // CONSTRUCTORS
    public TokenScopeModule(
        String targetSecurityId,
        Set<SecurityOperationKind> permittedOperations
    ) {
        Set<SecurityOperationKind> operationsCopy = Collections.emptySet();
        try {
            if (targetSecurityId == null)
                ProcessingResult.error(LogStatus.ERROR, "Variable [targetSecurityId] is null.");

            if (permittedOperations == null || permittedOperations.isEmpty())
                ProcessingResult.error(LogStatus.ERROR, "Variable [permittedOperations] is null or empty.");

            if (permittedOperations != null)
                operationsCopy = Collections.unmodifiableSet(new LinkedHashSet<>(permittedOperations));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating the token scope.", e);
        }

        this.TARGET_SECURITY_ID = targetSecurityId;
        this.PERMITTED_OPERATIONS = operationsCopy;
    }

    // GETTERS & SETTERS
    @Override
    public String getTargetSecurityId() { return this.TARGET_SECURITY_ID; }

    @Override
    public Set<SecurityOperationKind> getPermittedOperations() { return this.PERMITTED_OPERATIONS; }

    // VALIDATORS

    // OTHER
    @Override
    public boolean permits(
        SecurityOperationKind operation,
        String targetSecurityId
    ) {
        try {
            if (operation == null || targetSecurityId == null)
                return false;

            if (this.TARGET_SECURITY_ID == null)
                return false;

            return targetSecurityId.equals(this.TARGET_SECURITY_ID)
                && this.PERMITTED_OPERATIONS.contains(operation);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while checking the token scope.", e);
            return false;
        }
    }
}
