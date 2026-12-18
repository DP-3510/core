package io.github.dp3510.core.builders.env.modules;
// java
import java.util.HashMap;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class FileLoggingModuleBuilderTest {

    @Test
    public void testFileLoggingModuleUsesDefaults() {
        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_ENABLED);
        assertTrue(result.getData().FILE_LOGGING_CORE_EVENT_OUT_PUT);
        assertEquals("core-events.log", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testFileLoggingModuleUsesExplicitCoreEventSettings() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ENABLED", "true");
        values.put("FILE_LOGGING_BASE_DIRECTORY", "/tmp/core-1-test-logs");
        values.put("FILE_LOGGING_CORE_EVENT_OUT_PUT", "false");
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "audit-events.log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_CORE_EVENT_OUT_PUT);
        assertEquals("audit-events.log", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testInvalidCoreEventFileNameFailsBuild() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "dir/core-events.log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCoreEventFileNameRejectsPathSeparators() {
        HashMap<String, String> backslashValues = new HashMap<>();
        backslashValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "dir\\core-events.log");

        ProcessingResult<FileLoggingModule> backslashResult = new FileLoggingModuleBuilder(EnvironmentModule.of(backslashValues)).build();

        assertFalse(backslashResult.getSuccess());

        HashMap<String, String> dotValues = new HashMap<>();
        dotValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "..");

        ProcessingResult<FileLoggingModule> dotResult = new FileLoggingModuleBuilder(EnvironmentModule.of(dotValues)).build();

        assertFalse(dotResult.getSuccess());
    }

    @Test
    public void testCoreEventFileNameMustDifferFromOtherFileNames() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core.log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());

        HashMap<String, String> sessionValues = new HashMap<>();
        sessionValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "terminal-session.log");

        ProcessingResult<FileLoggingModule> sessionResult = new FileLoggingModuleBuilder(EnvironmentModule.of(sessionValues)).build();

        assertFalse(sessionResult.getSuccess());
    }

    @Test
    public void testCoreEventSettingsParticipateInModuleComparison() {
        HashMap<String, String> baseValues = new HashMap<>();
        baseValues.put("FILE_LOGGING_ENABLED", "true");
        baseValues.put("FILE_LOGGING_BASE_DIRECTORY", "/tmp/core-1-test-logs");

        FileLoggingModule baseModule = new FileLoggingModuleBuilder(EnvironmentModule.of(baseValues)).build().getData();

        HashMap<String, String> toggleValues = new HashMap<>(baseValues);
        toggleValues.put("FILE_LOGGING_CORE_EVENT_OUT_PUT", "false");
        FileLoggingModule toggleModule = new FileLoggingModuleBuilder(EnvironmentModule.of(toggleValues)).build().getData();

        assertTrue(baseModule.hasSameLifecycleSettings(toggleModule), "The CORE-event toggle is not a lifecycle setting.");
        assertFalse(baseModule.hasSameSettings(toggleModule), "The CORE-event toggle must participate in hasSameSettings.");

        HashMap<String, String> fileNameValues = new HashMap<>(baseValues);
        fileNameValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "audit-events.log");
        FileLoggingModule fileNameModule = new FileLoggingModuleBuilder(EnvironmentModule.of(fileNameValues)).build().getData();

        assertFalse(baseModule.hasSameLifecycleSettings(fileNameModule), "The CORE-event file name is a lifecycle setting.");
        assertFalse(baseModule.hasSameSettings(fileNameModule));
    }

    @Test
    public void testExtensionlessFileNamesGainLogSuffix() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "summary-logs");
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core-events-logs");
        values.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "io-logs");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("summary-logs.log", result.getData().FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
        assertEquals("core-events-logs.log", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertEquals("io-logs.log", result.getData().FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
    }

    @Test
    public void testLogSuffixIsNotDuplicated() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "summary-logs.log");
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "CORE-EVENTS.LOG");
        values.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "io-logs.Log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("summary-logs.log", result.getData().FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
        assertEquals("CORE-EVENTS.LOG", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertEquals("io-logs.Log", result.getData().FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
    }

    @Test
    public void testNormalizedFileNameCollisionsFailBuild() {
        // "core" normalizes to "core.log" — identical to the default
        // all-in-one name — so the differ-check must reject it
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());

        HashMap<String, String> sessionValues = new HashMap<>();
        sessionValues.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "core");

        ProcessingResult<FileLoggingModule> sessionResult = new FileLoggingModuleBuilder(EnvironmentModule.of(sessionValues)).build();

        assertFalse(sessionResult.getSuccess());
    }
}
