package io.github.dp3510.core.tools.security;
// java
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.RuntimeResilienceConfigurationsModule;
import io.github.dp3510.core.tools.debugging.LogEvent;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

// lifecycle-hardening c-06 — unit coverage of the built-in first
// pipeline stage: every emitted LogEvent's message and stack trace pass
// through SecretScrubber before routing, clean events return the SAME
// instance (zero allocation on the hot path), the opaque data payload
// is untouched, and the
// RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED knob disables the stage
// cleanly
public class SecretRedactionInterceptorTest {

    private final SecretRedactionInterceptor interceptor = new SecretRedactionInterceptor();

    @AfterEach
    public void tearDown() {
        // the knob is resolved live per event through ModuleManager —
        // restore whatever module was registered before each test
        RuntimeResilienceConfigurationsModule current =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);
        if (current != null && !current.ARE_SET)
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
    }

    @Test
    public void testInterceptorIdIsStable() {
        assertEquals("secret-redaction", this.interceptor.getInterceptorId());
    }

    @Test
    public void testSecretInMessageIsRedacted() {
        LogEvent<String> event = new LogEvent<>(LogStatus.ERROR, false,
            "connect failed password=hunter2 retrying", "caller.ctx", null, null, false);

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

        assertTrue(result.getSuccess());
        LogEvent<?> scrubbed = result.getData();
        assertNotSame(event, scrubbed);
        assertTrue(scrubbed.getMessage().contains("<redacted>"));
        assertFalse(scrubbed.getMessage().contains("hunter2"));
        assertEquals("caller.ctx", scrubbed.getCallerContext());
        assertEquals(event.getCreatedAt(), scrubbed.getCreatedAt());
        assertEquals(event.getCategory(), scrubbed.getCategory());
    }

    @Test
    public void testCleanMessageReturnsSameInstance() {
        LogEvent<String> event = new LogEvent<>(LogStatus.INFO, true,
            "module started normally", null, "payload", null, true);

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

        assertTrue(result.getSuccess());
        // zero-allocation contract: a clean event is the SAME instance
        assertSame(event, result.getData());
    }

    @Test
    public void testKeyValueLookingButNonSensitiveMessageReturnsSameInstance() {
        // trigger characters present ('=', ':') but no sensitive key —
        // the scrubber runs yet changes nothing, so the original event
        // instance is still returned
        LogEvent<String> event = new LogEvent<>(LogStatus.INFO, true,
            "retries=3 host=db.internal:5432", null, null, null, false);

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

        assertTrue(result.getSuccess());
        assertSame(event, result.getData());
    }

    @Test
    public void testStackTraceIsScrubbed() {
        LogEvent<String> event = new LogEvent<>(LogStatus.EXCEPTION, false,
            "operation failed", null, null,
            "java.lang.RuntimeException: auth failed\n\tat x.y(token=abc123)", false);

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

        assertTrue(result.getSuccess());
        LogEvent<?> scrubbed = result.getData();
        assertNotSame(event, scrubbed);
        assertTrue(scrubbed.getStackTrace().contains("<redacted>"));
        assertFalse(scrubbed.getStackTrace().contains("abc123"));
        // the message was clean — it must survive byte-identical
        assertEquals("operation failed", scrubbed.getMessage());
    }

    @Test
    public void testDataPayloadIsNotTouched() {
        Object payload = new Object();
        LogEvent<Object> event = new LogEvent<>(LogStatus.INFO, true,
            "password=hunter2", null, payload, null, true);

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

        assertTrue(result.getSuccess());
        // the opaque data reference is producer responsibility — the
        // interceptor scrubs message/stackTrace strings only
        assertSame(payload, result.getData().getData());
        assertTrue(result.getData().isDataOutput());
    }

    @Test
    public void testNullAndEdgeMessagesPassThrough() {
        // null message is stored as "-" by the ctor; both edges are
        // clean and return the same instance
        LogEvent<String> nullMessage = new LogEvent<>(LogStatus.INFO, true, null, null, null, null, false);
        ProcessingResult<LogEvent<?>> nullResult = this.interceptor.intercept(nullMessage);
        assertTrue(nullResult.getSuccess());
        assertSame(nullMessage, nullResult.getData());

        LogEvent<String> emptyMessage = new LogEvent<>(LogStatus.INFO, true, "", null, null, null, false);
        ProcessingResult<LogEvent<?>> emptyResult = this.interceptor.intercept(emptyMessage);
        assertTrue(emptyResult.getSuccess());
        assertSame(emptyMessage, emptyResult.getData());
    }

    @Test
    public void testNullEventIsRejectedWithoutThrowing() {
        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(null);
        assertNotNull(result);
        assertFalse(result.getSuccess());
    }

    @Test
    public void testRedactionDisabledKnobPassesVerbatim() {
        RuntimeResilienceConfigurationsModule original =
            ModuleManager.getModule(RuntimeResilienceConfigurationsModule.class);

        ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
        ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, redactionConfig(false));

        try {
            LogEvent<String> event = new LogEvent<>(LogStatus.ERROR, false,
                "password=hunter2", null, null, null, false);

            ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(event);

            assertTrue(result.getSuccess());
            assertSame(event, result.getData());
            assertTrue(result.getData().getMessage().contains("hunter2"));
        }
        finally {
            ModuleManager.removeModule(RuntimeResilienceConfigurationsModule.class);
            if (original != null)
                ModuleManager.addModule(RuntimeResilienceConfigurationsModule.class, original);
        }
    }

    @Test
    public void testInterceptorLevelFailureReturnsOriginalEvent() {
        // an event whose accessor throws simulates an interceptor-level
        // bug: the contract is fail-OPEN with the original event, never
        // a drop and never an escape into the producing thread
        LogEvent<String> hostile = new LogEvent<String>(LogStatus.INFO, true, "clean", null, null, null, false) {
            @Override
            public String getMessage() {
                throw new RuntimeException("simulated interceptor bug");
            }
        };

        ProcessingResult<LogEvent<?>> result = this.interceptor.intercept(hostile);

        assertNotNull(result);
        assertTrue(result.getSuccess());
        assertSame(hostile, result.getData());
    }

    @Test
    public void testScrubIsIdempotentOnRedactedMarker() {
        // double-scrub safety: call-site scrubbing (ExceptionDiagnostics,
        // session capture, parser errors) becomes redundant-but-harmless
        // once the pipeline stage runs — "<redacted>" contains no
        // triggerable secret and must not be mangled further
        String once = SecretScrubber.scrub("password=hunter2");
        assertEquals(once, SecretScrubber.scrub(once));
        assertEquals("token=<redacted>", SecretScrubber.scrub("token=<redacted>"));
    }

    // c-06 support — configurations module with only the redaction knob
    // overridden; every other field keeps the documented default
    // (17-arg ctor, field order of RuntimeResilienceConfigurationsModule)
    private static RuntimeResilienceConfigurationsModule redactionConfig(
        boolean redactionEnabled
    ) {
        return new RuntimeResilienceConfigurationsModule(
            70, 3, 30000L, 85, 4194304L, 0L,
            true, "",
            250L, 60000L,
            true, true,
            32, 1024, 8192,
            redactionEnabled, 1024
        );
    }
}
