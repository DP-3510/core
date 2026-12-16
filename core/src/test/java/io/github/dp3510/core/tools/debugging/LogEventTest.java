package io.github.dp3510.core.tools.debugging;
// java
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.time.ZonedDateTime;
// mvn
// core
// sdk
// own
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class LogEventTest {

    @Test
    public void testEventCarriesAllStructuredFieldsUnformatted() {
        ZonedDateTime createdAt = ZonedDateTime.now().minusMinutes(5);
        Object payload = new Object();
        LogEvent<Object> event = new LogEvent<>(
            createdAt,
            LogStatus.WARNING,
            false,
            "raw message [x]",
            "com.example.Foo.bar(Foo.java:42)",
            payload,
            "stack trace text",
            true
        );

        assertSame(createdAt, event.getCreatedAt());
        assertEquals(LogStatus.WARNING, event.getLogStatus());
        assertEquals(Boolean.FALSE, event.getSuccess());
        assertEquals("raw message [x]", event.getMessage());
        assertEquals("com.example.Foo.bar(Foo.java:42)", event.getCallerContext());
        assertSame(payload, event.getData());
        assertEquals("stack trace text", event.getStackTrace());
        assertTrue(event.isDataOutput());
    }

    @Test
    public void testNullMessageAndStatusDeriveDefaults() {
        LogEvent<Object> event = new LogEvent<>(
            null,
            null,
            null,
            null,
            null,
            null,
            false
        );

        assertEquals("-", event.getMessage());
        assertEquals(LogStatus.ERROR, event.getLogStatus());
        assertNotNull(event.getCreatedAt());
        assertNull(event.getCallerContext());
        assertNull(event.getData());
        assertNull(event.getStackTrace());
        assertFalse(event.isDataOutput());
    }

    @Test
    public void testSuccessDerivesInfoStatusWhenStatusMissing() {
        LogEvent<Object> event = new LogEvent<>(
            LogStatus.MESSAGE,
            true,
            "ok",
            null,
            null,
            null,
            false
        );

        assertEquals(LogStatus.MESSAGE, event.getLogStatus());
        assertEquals(Boolean.TRUE, event.getSuccess());

        LogEvent<Object> derived = new LogEvent<>(
            null,
            true,
            "ok",
            null,
            null,
            null,
            false
        );

        assertEquals(LogStatus.INFO, derived.getLogStatus());
    }

    @Test
    public void testNullCreatedAtFallsBackToNow() {
        LogEvent<Object> event = new LogEvent<>(
            null,
            LogStatus.INFO,
            true,
            "ok",
            null,
            null,
            null,
            false
        );

        assertNotNull(event.getCreatedAt());
        assertTrue(event.getCreatedAt().isBefore(ZonedDateTime.now().plusMinutes(1)));
        assertTrue(event.getCreatedAt().isAfter(ZonedDateTime.now().minusMinutes(1)));
    }
}
