package io.github.dp3510.core.registry;
// java
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// final-sec-002: the mutateUnlocked WRITE applicability check is a pure
// function of (operation, token, REGISTRY_ID) resolved BEFORE
// MUTATION_LOCK — foreign LxTokenInt/LxTokenScopeInt implementations
// must fail closed without ever running inside the registry monitor.
// These tests pin the fail-closed denial shape (WARNING rejection, no
// entries, lock state untouched) for hostile getScope()/permits()
// implementations and prove the legitimate paths are unchanged: a real
// scoped token still authorizes a ROOT batch and non-root registries
// still enforce scope binding
public class RegistryMutateUnlockedTokenApplicabilityTest {

    @Test
    public void testRootBatchFailsClosedWhenScopePermitsThrows() {
        RegistryModule root = new RegistryModule("fsr02-throw-scope", true, RegistryLockState.LOCKED);
        LxTokenInt hostile = new ForeignToken(new ThrowingScope(), false);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "throw-scope-key", "value");

        ProcessingResult<Boolean> denied = root.mutateUnlocked(hostile, batch);

        assertFalse(denied.getSuccess(), "A throwing foreign scope must fail closed.");
        assertEquals(LogStatus.WARNING, denied.getLogStatus());
        assertNull(root.get("throw-scope-key"), "A denied batch must leave no entries.");
        assertTrue(root.getEntries().isEmpty());
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testRootBatchFailsClosedWhenGetScopeThrows() {
        RegistryModule root = new RegistryModule("fsr02-throw-getscope", true, RegistryLockState.LOCKED);
        LxTokenInt hostile = new ForeignToken(null, true);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "throw-getscope-key", "value");

        ProcessingResult<Boolean> denied = root.mutateUnlocked(hostile, batch);

        assertFalse(denied.getSuccess(), "A throwing getScope() must fail closed.");
        assertEquals(LogStatus.WARNING, denied.getLogStatus());
        assertNull(root.get("throw-getscope-key"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testNonRootBatchFailsClosedOnHostileTokenAndKeepsNullPath() {
        RegistryModule registry = new RegistryModule("fsr02-nonroot-hostile", false, RegistryLockState.LOCKED);
        LxTokenInt hostile = new ForeignToken(new ThrowingScope(), false);

        RegistryMutationBatch hostileBatch = new RegistryMutationBatch();
        hostileBatch.addKeyedRegister("owner", "hostile-key", "value");

        // a non-null foreign credential that cannot prove applicability
        // is rejected exactly like a foreign-scoped real token
        ProcessingResult<Boolean> denied = registry.mutateUnlocked(hostile, hostileBatch);
        assertFalse(denied.getSuccess());
        assertEquals(LogStatus.WARNING, denied.getLogStatus());
        assertNull(registry.get("hostile-key"));
        assertEquals(RegistryLockState.LOCKED, registry.getLockState());

        // the unprivileged null-token path is untouched: no token SPI
        // runs at all and the batch applies through the same window
        RegistryMutationBatch openBatch = new RegistryMutationBatch();
        openBatch.addKeyedRegister("owner", "open-key", "open-value");
        assertTrue(registry.mutateUnlocked(null, openBatch).getSuccess());
        assertEquals("open-value", registry.get("open-key"));
        assertEquals(RegistryLockState.LOCKED, registry.getLockState());
    }

    @Test
    public void testRootBatchStillAuthorizesWithValidScopedToken() {
        RegistryModule root = new RegistryModule("fsr02-valid-root", true, RegistryLockState.LOCKED);

        LxTokenInt token = RegistryTokenAuthorizationTest.issueRegistryToken("fsr02-valid-root");
        assertNotNull(token);

        RegistryMutationBatch batch = new RegistryMutationBatch();
        batch.addKeyedRegister("owner", "valid-key", "valid-value");

        ProcessingResult<Boolean> applied = root.mutateUnlocked(token, batch);
        assertTrue(applied.getSuccess(), "A real WRITE-scoped token must still authorize the batch: " + applied.getMessage());
        assertEquals("valid-value", root.get("valid-key"));
        assertEquals(RegistryLockState.LOCKED, root.getLockState());
    }

    @Test
    public void testNonRootBatchStillEnforcesScopeBinding() {
        RegistryModule registry = new RegistryModule("fsr02-bound-nonroot", false, RegistryLockState.LOCKED);

        // a real credential bound to ANOTHER registry id is foreign —
        // rejected even though the token itself is genuine
        LxTokenInt foreign = RegistryTokenAuthorizationTest.issueRegistryToken("fsr02-other-target");
        assertNotNull(foreign);

        RegistryMutationBatch foreignBatch = new RegistryMutationBatch();
        foreignBatch.addKeyedRegister("owner", "foreign-key", "value");
        ProcessingResult<Boolean> foreignDenied = registry.mutateUnlocked(foreign, foreignBatch);
        assertFalse(foreignDenied.getSuccess());
        assertEquals(LogStatus.WARNING, foreignDenied.getLogStatus());
        assertNull(registry.get("foreign-key"));

        // a credential bound to THIS registry id and permitting WRITE
        // is applicable and authorizes the batch
        LxTokenInt own = RegistryTokenAuthorizationTest.issueRegistryToken("fsr02-bound-nonroot");
        assertNotNull(own);

        RegistryMutationBatch ownBatch = new RegistryMutationBatch();
        ownBatch.addKeyedRegister("owner", "own-key", "own-value");
        assertTrue(registry.mutateUnlocked(own, ownBatch).getSuccess());
        assertEquals("own-value", registry.get("own-key"));
        assertEquals(RegistryLockState.LOCKED, registry.getLockState());
    }

    // INTERNAL TYPES
    // hostile token handle: every accessor returns inert values; the
    // scope is caller-supplied so a test can park or fail the SPI
    // exactly where the applicability check reads it. getSecret() is
    // never reached — the open policy authorizes without touching the
    // credential
    private static final class ForeignToken implements LxTokenInt {

        private final LxTokenScopeInt SCOPE;
        private final boolean THROW_ON_GET_SCOPE;

        public ForeignToken(
            LxTokenScopeInt scope,
            boolean throwOnGetScope
        ) {
            this.SCOPE = scope;
            this.THROW_ON_GET_SCOPE = throwOnGetScope;
        }

        @Override
        public String getTokenId() { return "fsr02-foreign-token"; }

        @Override
        public String getTokenTypeId() { return "fsr02-foreign-type"; }

        @Override
        public String getOwner() { return "fsr02-foreign-owner"; }

        @Override
        public SecurityTokenState getState() { return SecurityTokenState.ACTIVE; }

        @Override
        public long getIssuedAtMicros() { return 0L; }

        @Override
        public Long getExpiresAtMicros() { return null; }

        @Override
        public LxTokenScopeInt getScope() {
            if (this.THROW_ON_GET_SCOPE)
                throw new RuntimeException("Foreign getScope() failure.");

            return this.SCOPE;
        }

        @Override
        public LxTokenSecretInt getSecret() { return null; }

    }

    // hostile scope: permits() always throws — the applicability check
    // must translate that into a fail-closed denial, never an escape
    private static final class ThrowingScope implements LxTokenScopeInt {

        @Override
        public String getTargetSecurityId() { return "fsr02-throw-scope"; }

        @Override
        public Set<SecurityOperationKind> getPermittedOperations() {
            return new LinkedHashSet<>();
        }

        @Override
        public boolean permits(
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            throw new RuntimeException("Foreign permits() failure.");
        }

    }

}
