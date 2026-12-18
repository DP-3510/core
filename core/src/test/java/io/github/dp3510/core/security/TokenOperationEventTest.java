package io.github.dp3510.core.security;
// java
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
// mvn
import io.github.dp3510.core.interfaces.logging.LxLogInterceptorInt;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// AUD-002 TOK-02: the token audit event triple must mirror the
// RegistryOperationEvent discipline — one structured
// TokenOperationEvent per token lifecycle outcome through the log
// event pipeline, a lean payload that provably carries no secret
// material, and quiet *WithoutOutput result fabrics
public class TokenOperationEventTest {

    @Test
    public void testAllOperationKindsAreDeclared() {
        TokenOperationKind[] kinds = TokenOperationKind.values();

        assertEquals(7, kinds.length, "TokenOperationKind must declare exactly the seven AUD-002 lifecycle kinds.");
        assertEquals(TokenOperationKind.TOKEN_ISSUED, kinds[0]);
        assertEquals(TokenOperationKind.TOKEN_TYPE_REGISTERED, kinds[1]);
        assertEquals(TokenOperationKind.TOKEN_VALIDATED, kinds[2]);
        assertEquals(TokenOperationKind.TOKEN_VALIDATION_DENIED, kinds[3]);
        assertEquals(TokenOperationKind.TOKEN_REVOKED, kinds[4]);
        assertEquals(TokenOperationKind.TOKEN_EXPIRED, kinds[5]);
        assertEquals(TokenOperationKind.TOKEN_CONSUMED, kinds[6]);
    }

    @Test
    public void testPayloadCarriesIdentifiersAndOutcome() {
        TokenOperationEvent event = new TokenOperationEvent(
            "tok-1",
            "registry-unlock",
            "owner-a",
            "core-root",
            SecurityTokenState.ACTIVE,
            TokenOperationKind.TOKEN_VALIDATED,
            "detail-text",
            true,
            LogStatus.INFO
        );

        assertEquals("tok-1", event.getTokenId());
        assertEquals("registry-unlock", event.getTokenTypeId());
        assertEquals("owner-a", event.getOwner());
        assertEquals("core-root", event.getTargetSecurityId());
        assertEquals(SecurityTokenState.ACTIVE, event.getTokenState());
        assertEquals(TokenOperationKind.TOKEN_VALIDATED, event.getOperation());
        assertEquals("detail-text", event.getDetail());
        assertTrue(event.isSuccess());
        assertEquals(LogStatus.INFO, event.getLogStatus());
    }

    @Test
    public void testPayloadFieldSetIsExactlyTheAuditContract() {
        List<String> names = new ArrayList<>();
        Field[] fields = TokenOperationEvent.class.getDeclaredFields();

        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            if (Modifier.isStatic(field.getModifiers()))
                continue;

            names.add(field.getName());
        }

        // the D-SEC-7 payload contract: identifiers and outcomes only —
        // no registry id, no entry object, no scope, no timestamps
        assertEquals(9, names.size(), "TokenOperationEvent must declare exactly the nine audit payload fields.");
        assertTrue(names.contains("TOKEN_ID"));
        assertTrue(names.contains("TOKEN_TYPE_ID"));
        assertTrue(names.contains("OWNER"));
        assertTrue(names.contains("TARGET_SECURITY_ID"));
        assertTrue(names.contains("TOKEN_STATE"));
        assertTrue(names.contains("OPERATION"));
        assertTrue(names.contains("DETAIL"));
        assertTrue(names.contains("SUCCESS"));
        assertTrue(names.contains("LOG_STATUS"));
    }

    @Test
    public void testPayloadHasNoSecretMaterialFields() {
        Field[] fields = TokenOperationEvent.class.getDeclaredFields();

        for (int i = 0; i < fields.length; i++) {
            Field field = fields[i];
            // skip synthetic members: bytecode instrumentation (e.g. PIT)
            // may add probe fields that are not part of the event payload
            if (field.isSynthetic()) {
                continue;
            }
            Class<?> type = field.getType();
            String typeName = type.getName();

            // no char[]/byte[] (or array-of-primitive) secret material
            assertFalse(type == char[].class, "TokenOperationEvent must not carry char[] secret material: [" + field.getName() + "].");
            assertFalse(type == byte[].class, "TokenOperationEvent must not carry byte[] secret material: [" + field.getName() + "].");
            assertFalse(type.isArray() && type.getComponentType().isPrimitive(), "TokenOperationEvent must not carry primitive-array secret material: [" + field.getName() + "].");

            // no token handle/secret/record references — the event must
            // never embed LxTokenInt, LxTokenSecretInt or any impl object
            assertFalse(typeName.contains("LxToken"), "TokenOperationEvent must not reference token contracts: [" + field.getName() + "] of type [" + typeName + "].");
            assertFalse(typeName.contains("TokenSecret"), "TokenOperationEvent must not reference token secret types: [" + field.getName() + "] of type [" + typeName + "].");
            assertFalse(typeName.contains("TokenRecord"), "TokenOperationEvent must not reference the stored token record: [" + field.getName() + "] of type [" + typeName + "].");
            assertFalse(typeName.contains("TokenModule"), "TokenOperationEvent must not reference the issued token handle: [" + field.getName() + "] of type [" + typeName + "].");
        }
    }

    @Test
    public void testStateOnSuccessMapping() {
        assertEquals(SecurityTokenState.ACTIVE, TokenOperationKind.TOKEN_ISSUED.stateOnSuccess(true));
        assertEquals(SecurityTokenState.ACTIVE, TokenOperationKind.TOKEN_VALIDATED.stateOnSuccess(true));
        assertEquals(SecurityTokenState.REVOKED, TokenOperationKind.TOKEN_REVOKED.stateOnSuccess(true));
        assertEquals(SecurityTokenState.REVOKED, TokenOperationKind.TOKEN_CONSUMED.stateOnSuccess(true));
        assertEquals(SecurityTokenState.EXPIRED, TokenOperationKind.TOKEN_EXPIRED.stateOnSuccess(true));
        assertNull(TokenOperationKind.TOKEN_TYPE_REGISTERED.stateOnSuccess(true));
        assertNull(TokenOperationKind.TOKEN_VALIDATION_DENIED.stateOnSuccess(true));

        // failed outcomes never carry a resulting state
        assertNull(TokenOperationKind.TOKEN_ISSUED.stateOnSuccess(false));
        assertNull(TokenOperationKind.TOKEN_REVOKED.stateOnSuccess(false));
        assertNull(TokenOperationKind.TOKEN_EXPIRED.stateOnSuccess(false));
    }

    @Test
    public void testEmitProducesSingleStructuredEventAndQuietResult() {
        OperationCapture capture = attachCapture();

        try {
            TokenOperationEvent operationEvent = new TokenOperationEvent(
                "tok-emit",
                "registry-unlock",
                "owner-a",
                "core-root",
                SecurityTokenState.ACTIVE,
                TokenOperationKind.TOKEN_ISSUED,
                null,
                true,
                LogStatus.INFO
            );

            ProcessingResult<String> result = TokenOperationEventEmitter.emit(
                true,
                LogStatus.INFO,
                "token issued.",
                "tok-emit",
                null,
                operationEvent
            );

            assertTrue(result.getSuccess());
            assertEquals(LogStatus.INFO, result.getLogStatus());
            assertEquals("tok-emit", result.getData());

            // exactly ONE pipeline event carries the structured payload
            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(1, events.size(), "One token lifecycle outcome must produce exactly one pipeline event.");
            assertSame(operationEvent, events.get(0));
        }
        finally {
            detachCapture(capture);
        }
    }

    @Test
    public void testEmitFailureOutcomeProducesErrorResultAndEvent() {
        OperationCapture capture = attachCapture();

        try {
            TokenOperationEvent operationEvent = new TokenOperationEvent(
                "tok-denied",
                "registry-unlock",
                "owner-a",
                "core-root",
                null,
                TokenOperationKind.TOKEN_VALIDATION_DENIED,
                "scope-denied",
                false,
                LogStatus.WARNING
            );

            ProcessingResult<Boolean> result = TokenOperationEventEmitter.emit(
                false,
                LogStatus.WARNING,
                "token validation denied.",
                null,
                null,
                operationEvent
            );

            assertFalse(result.getSuccess());
            assertEquals(LogStatus.WARNING, result.getLogStatus());

            List<TokenOperationEvent> events = fetchOperationEvents(capture);
            assertEquals(1, events.size());
            assertSame(operationEvent, events.get(0));
            assertFalse(events.get(0).isSuccess());
            assertEquals(LogStatus.WARNING, events.get(0).getLogStatus());
            assertEquals("scope-denied", events.get(0).getDetail());
        }
        finally {
            detachCapture(capture);
        }
    }

    // INTERNAL TYPES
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
        List<TokenOperationEvent> matched = new ArrayList<>();
        for (int i = 0; i < capture.EVENTS.size(); i++) {
            TokenOperationEvent event = capture.EVENTS.get(i);
            matched.add(event);
        }

        return matched;
    }

    private static final class OperationCapture implements LxLogInterceptorInt {

        private final List<TokenOperationEvent> EVENTS;

        public OperationCapture() {
            this.EVENTS = new ArrayList<>();
        }

        @Override
        public String getInterceptorId() {
            return "tok02-operation-capture";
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
