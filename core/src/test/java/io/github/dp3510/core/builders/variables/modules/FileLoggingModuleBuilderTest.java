package io.github.dp3510.core.builders.variables.modules;
// java
import java.util.HashMap;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import io.github.dp3510.core.modules.FileLoggingModule;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

public class FileLoggingModuleBuilderTest {

    @Test
    public void testFileLoggingModuleUsesDefaults() {
        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(new HashMap<String, String>())).build();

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

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_CORE_EVENT_OUT_PUT);
        assertEquals("audit-events.log", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testInvalidCoreEventFileNameFailsBuild() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "dir/core-events.log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testCoreEventFileNameRejectsPathSeparators() {
        HashMap<String, String> backslashValues = new HashMap<>();
        backslashValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "dir\\core-events.log");

        ProcessingResult<FileLoggingModule> backslashResult = new FileLoggingModuleBuilder(VariablesModule.of(backslashValues)).build();

        assertFalse(backslashResult.getSuccess());

        HashMap<String, String> dotValues = new HashMap<>();
        dotValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "..");

        ProcessingResult<FileLoggingModule> dotResult = new FileLoggingModuleBuilder(VariablesModule.of(dotValues)).build();

        assertFalse(dotResult.getSuccess());
    }

    @Test
    public void testCoreEventFileNameMustDifferFromOtherFileNames() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core.log");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertFalse(result.getSuccess());

        HashMap<String, String> sessionValues = new HashMap<>();
        sessionValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "terminal-session.log");

        ProcessingResult<FileLoggingModule> sessionResult = new FileLoggingModuleBuilder(VariablesModule.of(sessionValues)).build();

        assertFalse(sessionResult.getSuccess());
    }

    @Test
    public void testCoreEventSettingsParticipateInModuleComparison() {
        HashMap<String, String> baseValues = new HashMap<>();
        baseValues.put("FILE_LOGGING_ENABLED", "true");
        baseValues.put("FILE_LOGGING_BASE_DIRECTORY", "/tmp/core-1-test-logs");

        FileLoggingModule baseModule = new FileLoggingModuleBuilder(VariablesModule.of(baseValues)).build().getData();

        HashMap<String, String> toggleValues = new HashMap<>(baseValues);
        toggleValues.put("FILE_LOGGING_CORE_EVENT_OUT_PUT", "false");
        FileLoggingModule toggleModule = new FileLoggingModuleBuilder(VariablesModule.of(toggleValues)).build().getData();

        assertTrue(baseModule.hasSameLifecycleSettings(toggleModule), "The CORE-event toggle is not a lifecycle setting.");
        assertFalse(baseModule.hasSameSettings(toggleModule), "The CORE-event toggle must participate in hasSameSettings.");

        HashMap<String, String> fileNameValues = new HashMap<>(baseValues);
        fileNameValues.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "audit-events.log");
        FileLoggingModule fileNameModule = new FileLoggingModuleBuilder(VariablesModule.of(fileNameValues)).build().getData();

        assertFalse(baseModule.hasSameLifecycleSettings(fileNameModule), "The CORE-event file name is a lifecycle setting.");
        assertFalse(baseModule.hasSameSettings(fileNameModule));
    }

    @Test
    public void testExtensionlessFileNamesGainLogSuffix() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_ALL_IN_ONE_FILE_NAME", "summary-logs");
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core-events-logs");
        values.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "io-logs");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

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

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("summary-logs.log", result.getData().FILE_LOGGING_ALL_IN_ONE_FILE_NAME);
        assertEquals("CORE-EVENTS.LOG", result.getData().FILE_LOGGING_CORE_EVENT_FILE_NAME);
        assertEquals("io-logs.Log", result.getData().FILE_LOGGING_TERMINAL_SESSION_FILE_NAME);
    }

    // core-log-retention S2/S3: retention knobs default to disabled /
    // unlimited (delete nothing), parse through the same all-or-nothing
    // path, and reject out-of-range values
    @Test
    public void testRetentionKnobsDefaultToDisabledUnlimited() {
        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertFalse(result.getData().FILE_LOGGING_RETENTION_ENABLED);
        assertEquals(0, result.getData().FILE_LOGGING_RETENTION_KEEP_RUNS);
        assertEquals(0, result.getData().FILE_LOGGING_RETENTION_KEEP_DAYS);
        assertEquals(FileLoggingModule.DEFAULT_RETENTION_MAX_DELETE_PER_PASS, result.getData().FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS);
        assertEquals(FileLoggingModule.DEFAULT_RETENTION_SCAN_LIMIT, result.getData().FILE_LOGGING_RETENTION_SCAN_LIMIT);
    }

    @Test
    public void testRetentionKnobsParseExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_RETENTION_ENABLED", "true");
        values.put("FILE_LOGGING_RETENTION_KEEP_RUNS", "5");
        values.put("FILE_LOGGING_RETENTION_KEEP_DAYS", "30");
        values.put("FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS", "50");
        values.put("FILE_LOGGING_RETENTION_SCAN_LIMIT", "500");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertTrue(result.getData().FILE_LOGGING_RETENTION_ENABLED);
        assertEquals(5, result.getData().FILE_LOGGING_RETENTION_KEEP_RUNS);
        assertEquals(30, result.getData().FILE_LOGGING_RETENTION_KEEP_DAYS);
        assertEquals(50, result.getData().FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS);
        assertEquals(500, result.getData().FILE_LOGGING_RETENTION_SCAN_LIMIT);
    }

    @Test
    public void testUnparsableRetentionKnobFailsWholeBuild() {
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_RETENTION_KEEP_RUNS", "not-a-number");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertFalse(result.getSuccess(), "A set-but-unparsable retention value must fail the whole build.");
    }

    @Test
    public void testOutOfRangeRetentionKnobsFailBuild() {
        String[][] cases = {
            {"FILE_LOGGING_RETENTION_KEEP_RUNS", "-1"},
            {"FILE_LOGGING_RETENTION_KEEP_DAYS", "-1"},
            {"FILE_LOGGING_RETENTION_MAX_DELETE_PER_PASS", "0"},
            {"FILE_LOGGING_RETENTION_SCAN_LIMIT", "0"}
        };

        for (String[] knob : cases) {
            HashMap<String, String> values = new HashMap<>();
            values.put(knob[0], knob[1]);

            ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

            assertFalse(result.getSuccess(), knob[0] + "=" + knob[1] + " must fail the build.");
        }
    }

    @Test
    public void testRetentionDeltaIsSettingsOnlyNotLifecycle() {
        HashMap<String, String> baseValues = new HashMap<>();
        baseValues.put("FILE_LOGGING_ENABLED", "true");
        baseValues.put("FILE_LOGGING_BASE_DIRECTORY", "/tmp/core-1-test-logs");

        FileLoggingModule baseModule = new FileLoggingModuleBuilder(VariablesModule.of(baseValues)).build().getData();

        HashMap<String, String> retentionValues = new HashMap<>(baseValues);
        retentionValues.put("FILE_LOGGING_RETENTION_ENABLED", "true");
        retentionValues.put("FILE_LOGGING_RETENTION_KEEP_RUNS", "5");
        FileLoggingModule retentionModule = new FileLoggingModuleBuilder(VariablesModule.of(retentionValues)).build().getData();

        // a retention-only delta must NOT restart the controller but
        // MUST trigger the rebuild path so the new policy applies
        assertTrue(baseModule.hasSameLifecycleSettings(retentionModule),
            "Retention knobs are lifecycle-neutral: hasSameLifecycleSettings must stay true.");
        assertFalse(baseModule.hasSameSettings(retentionModule),
            "Retention knobs must participate in hasSameSettings.");
    }

    @Test
    public void testNormalizedFileNameCollisionsFailBuild() {
        // "core" normalizes to "core.log" — identical to the default
        // all-in-one name — so the differ-check must reject it
        HashMap<String, String> values = new HashMap<>();
        values.put("FILE_LOGGING_CORE_EVENT_FILE_NAME", "core");

        ProcessingResult<FileLoggingModule> result = new FileLoggingModuleBuilder(VariablesModule.of(values)).build();

        assertFalse(result.getSuccess());

        HashMap<String, String> sessionValues = new HashMap<>();
        sessionValues.put("FILE_LOGGING_TERMINAL_SESSION_FILE_NAME", "core");

        ProcessingResult<FileLoggingModule> sessionResult = new FileLoggingModuleBuilder(VariablesModule.of(sessionValues)).build();

        assertFalse(sessionResult.getSuccess());
    }
}
