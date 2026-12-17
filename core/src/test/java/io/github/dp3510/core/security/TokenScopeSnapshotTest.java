package io.github.dp3510.core.security;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
// mvn
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// AUD-SEC-001 / D-TSM-01: issuance must normalize the caller-supplied
// LxTokenScopeInt into the built-in immutable TokenScopeModule
// snapshot shared by the stored record and the issued handle, so a
// mutable foreign scope can never change effective privileges after
// issuance; a null/empty normalized target or operation set rejects
// issuance fail-closed with the "scope-rejected" detail
public class TokenScopeSnapshotTest {

    @Test
    public void testMutableForeignScopeCannotAlterIssuedToken() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("snap-type", 4, 16, null, false));
        MutableScope scope = new MutableScope("target-a", Collections.singleton(SecurityOperationKind.READ));
        OperationCapture capture = attachCapture();

        try {
            ProcessingResult<LxTokenInt> issueResult = manager.issueToken("snap-type", "owner-a", scope);
            assertTrue(issueResult.getSuccess());
            LxTokenInt token = issueResult.getData();
            assertNotNull(token);

            // post-issuance the foreign scope flips BOTH the bound
            // target and the permitted operations — the issued token
            // must keep honoring the issuance-time snapshot
            scope.setTargetSecurityId("target-b");
            scope.getPermittedOperations().add(SecurityOperationKind.WRITE);

            // the snapshot still binds target-a + READ: both validate
            assertTrue(manager.validateToken(token, SecurityOperationKind.READ, "target-a").getSuccess());

            // and neither the widened operation nor the retargeted id
            // is honored
            assertFalse(manager.validateToken(token, SecurityOperationKind.WRITE, "target-a").getSuccess());
            assertFalse(manager.validateToken(token, SecurityOperationKind.READ, "target-b").getSuccess());

            // bulk revocation honors the snapshot target too: the
            // mutated target-b matches nothing, target-a still does
            assertTrue(manager.revokeTokensForTarget("target-b", "owner-a").getSuccess());
            assertEquals(SecurityTokenState.ACTIVE, manager.getTokenState(token.getTokenId()).getData());

            assertTrue(manager.revokeTokensForTarget("target-a", "owner-a").getSuccess());
            assertEquals(SecurityTokenState.REVOKED, manager.getTokenState(token.getTokenId()).getData());
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testRecordAndHandleShareOneImmutableSnapshot() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("shared-type", 4, 16, null, false));
        MutableScope scope = new MutableScope("target-a", Collections.singleton(SecurityOperationKind.READ));

        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("shared-type", "owner-a", scope);
        assertTrue(issueResult.getSuccess());
        LxTokenInt token = issueResult.getData();

        TokenRecordModule record = manager.getRegistryStore().get(token.getTokenId(), TokenRecordModule.class);
        assertNotNull(record);

        // the stored record scope and the handle scope are the SAME
        // built-in immutable snapshot instance — never the foreign
        // caller-supplied object
        assertNotSame(scope, token.getScope());
        assertTrue(token.getScope() instanceof TokenScopeModule);
        assertSame(token.getScope(), record.getScope());
        assertEquals("target-a", record.getScope().getTargetSecurityId());
    }

    @Test
    public void testMalformedNormalizedScopeRejectsIssuance() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new TestTokenType("reject-type", 4, 16, null, false));
        OperationCapture capture = attachCapture();

        try {
            // a foreign scope whose normalization yields a null target
            ProcessingResult<LxTokenInt> nullTarget = manager.issueToken(
                "reject-type",
                "owner-a",
                new MutableScope(null, Collections.singleton(SecurityOperationKind.READ))
            );
            assertFalse(nullTarget.getSuccess());

            // empty-string target is equally malformed
            ProcessingResult<LxTokenInt> emptyTarget = manager.issueToken(
                "reject-type",
                "owner-a",
                new MutableScope("", Collections.singleton(SecurityOperationKind.READ))
            );
            assertFalse(emptyTarget.getSuccess());

            // an empty permitted-operation set can never validate
            ProcessingResult<LxTokenInt> emptyOps = manager.issueToken(
                "reject-type",
                "owner-a",
                new MutableScope("target-a", Collections.<SecurityOperationKind>emptySet())
            );
            assertFalse(emptyOps.getSuccess());

            // a null permitted-operation set normalizes to empty too
            ProcessingResult<LxTokenInt> nullOps = manager.issueToken(
                "reject-type",
                "owner-a",
                new MutableScope("target-a", null)
            );
            assertFalse(nullOps.getSuccess());

            // fail-closed: no active token, no ACTIVE id, no residue
            assertEquals(0, manager.getActiveTokenCount("reject-type"));
            assertTrue(manager.getTokenIds(SecurityTokenState.ACTIVE).isEmpty());
            assertTrue(manager.getRegistryStore().getRegisteredKeys().isEmpty());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(4, events.size(), "Every rejected issuance emits exactly one TOKEN_ISSUED outcome event.");
            for (int i = 0; i < events.size(); i++) {
                assertEquals(TokenOperationKind.TOKEN_ISSUED, events.get(i).getOperation());
                assertFalse(events.get(i).isSuccess());
                assertEquals("scope-rejected", events.get(i).getDetail());
            }
        }
        finally {
            detachCapture(capture);
        }
    }

    // INTERNAL TYPES
    // mutable foreign scope: every getter and permits() reads live
    // fields so tests can flip the effective scope AFTER issuance —
    // the regression vector AUD-SEC-001 closes
    private static class MutableScope implements LxTokenScopeInt {

        private String TARGET_SECURITY_ID;
        private final Set<SecurityOperationKind> PERMITTED_OPERATIONS;

        public MutableScope(
            String targetSecurityId,
            Set<SecurityOperationKind> permittedOperations
        ) {
            this.TARGET_SECURITY_ID = targetSecurityId;
            this.PERMITTED_OPERATIONS = permittedOperations != null
                ? new LinkedHashSet<>(permittedOperations)
                : new LinkedHashSet<SecurityOperationKind>();
        }

        public void setTargetSecurityId(
            String targetSecurityId
        ) {
            this.TARGET_SECURITY_ID = targetSecurityId;
        }

        @Override
        public String getTargetSecurityId() { return this.TARGET_SECURITY_ID; }

        @Override
        public Set<SecurityOperationKind> getPermittedOperations() { return this.PERMITTED_OPERATIONS; }

        @Override
        public boolean permits(
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            if (operation == null || targetSecurityId == null)
                return false;

            return targetSecurityId.equals(this.TARGET_SECURITY_ID)
                && this.PERMITTED_OPERATIONS.contains(operation);
        }

    }

    // test token type: permissive issuance/usage policy — the scope
    // snapshot semantics under test are manager-side, not type-side
    private static class TestTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;
        private final boolean SINGLE_USE;

        public TestTokenType(
            String typeId,
            int maxActiveTokens,
            int secretLengthChars,
            Long defaultTtlMicros,
            boolean singleUse
        ) {
            this.TYPE_ID = typeId;
            this.MAX_ACTIVE_TOKENS = maxActiveTokens;
            this.SECRET_LENGTH_CHARS = secretLengthChars;
            this.DEFAULT_TTL_MICROS = defaultTtlMicros;
            this.SINGLE_USE = singleUse;
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return this.MAX_ACTIVE_TOKENS; }

        @Override
        public int getSecretLengthChars() { return this.SECRET_LENGTH_CHARS; }

        @Override
        public Long getDefaultTtlMicros() { return this.DEFAULT_TTL_MICROS; }

        @Override
        public boolean isSingleUse() { return this.SINGLE_USE; }

        @Override
        public ProcessingResult<Boolean> validateScope(
            LxTokenScopeInt scope
        ) {
            if (scope == null)
                return ProcessingResult.error(LogStatus.ERROR, "Variable [scope] is null.");

            return ProcessingResult.success(LogStatus.INFO, "The scope was accepted.", true);
        }

        @Override
        public ProcessingResult<Boolean> authorizeUse(
            LxTokenInt token,
            SecurityOperationKind operation,
            String targetSecurityId
        ) {
            return ProcessingResult.success(LogStatus.INFO, "The token use was authorized.", true);
        }

    }

    private static OperationCapture attachCapture() {
        OperationCapture capture = new OperationCapture();
        LogOutputModule.getInstance().registerLogInterceptor(capture);
        return capture;
    }

    private static void detachCapture(
        OperationCapture capture
    ) {
        LogOutputModule.getInstance().unregisterLogInterceptor(capture);
    }

    private static List<TokenOperationEvent> fetchOperationEvents(
        OperationCapture capture
    ) {
        return new ArrayList<>(capture.EVENTS);
    }

    private static final class OperationCapture implements LxLogInterceptorInt {

        private final List<TokenOperationEvent> EVENTS;

        public OperationCapture() {
            this.EVENTS = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "tsm01-scope-snapshot-capture";
        }

        @Override
        public ProcessingResult<LogEvent<?>> intercept(
            LogEvent<?> event
        ) {
            if (event.getData() instanceof TokenOperationEvent)
                this.EVENTS.add((TokenOperationEvent) event.getData());

            return ProcessingResult.successWithoutOutput(LogStatus.INFO, "event intercepted.", event);
        }

    }
}
