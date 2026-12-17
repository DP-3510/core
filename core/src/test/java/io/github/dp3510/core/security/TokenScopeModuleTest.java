package io.github.dp3510.core.security;
// java
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;

import static org.junit.jupiter.api.Assertions.*;

// AUD-002 TOK-01: the token scope value object binds a token to exactly
// one target security id and a fixed permitted-operation set; permits()
// authorizes only when BOTH match, and the operation set is exposed as
// an unmodifiable defensive copy
public class TokenScopeModuleTest {

    @Test
    public void testPermitsRequiresBoundTargetAndPermittedOperation() {
        Set<SecurityOperationKind> operations = new HashSet<>(Arrays.asList(
            SecurityOperationKind.UNLOCK,
            SecurityOperationKind.WRITE
        ));
        TokenScopeModule scope = new TokenScopeModule("core-root", operations);

        assertTrue(scope.permits(SecurityOperationKind.UNLOCK, "core-root"));
        assertTrue(scope.permits(SecurityOperationKind.WRITE, "core-root"));
        assertFalse(scope.permits(SecurityOperationKind.READ, "core-root"), "READ is not in the permitted set.");
        assertFalse(scope.permits(SecurityOperationKind.UNLOCK, "other-target"), "A foreign target must be denied.");
        assertFalse(scope.permits(null, "core-root"));
        assertFalse(scope.permits(SecurityOperationKind.UNLOCK, null));
    }

    @Test
    public void testGettersExposeBoundTargetAndUnmodifiableSet() {
        Set<SecurityOperationKind> operations = new HashSet<>(Arrays.asList(SecurityOperationKind.READ));
        TokenScopeModule scope = new TokenScopeModule("target-a", operations);

        assertEquals("target-a", scope.getTargetSecurityId());
        assertEquals(1, scope.getPermittedOperations().size());
        assertTrue(scope.getPermittedOperations().contains(SecurityOperationKind.READ));

        // mutating the caller's set after construction must not leak in
        operations.add(SecurityOperationKind.WRITE);
        assertFalse(scope.permits(SecurityOperationKind.WRITE, "target-a"));

        // the exposed set is unmodifiable
        assertThrows(UnsupportedOperationException.class, new org.junit.jupiter.api.function.Executable() {
            @Override
            public void execute() {
                scope.getPermittedOperations().add(SecurityOperationKind.LOCK);
            }
        });
    }

    @Test
    public void testNullArgumentsAreRejectedButObjectStaysSafe() {
        TokenScopeModule nullTarget = new TokenScopeModule(null, new HashSet<>(Arrays.asList(SecurityOperationKind.READ)));
        assertNull(nullTarget.getTargetSecurityId());
        assertFalse(nullTarget.permits(SecurityOperationKind.READ, null));
        assertFalse(nullTarget.permits(SecurityOperationKind.READ, "anything"));

        TokenScopeModule nullOps = new TokenScopeModule("target-b", null);
        assertEquals("target-b", nullOps.getTargetSecurityId());
        assertTrue(nullOps.getPermittedOperations().isEmpty());
        assertFalse(nullOps.permits(SecurityOperationKind.READ, "target-b"));
    }
}
