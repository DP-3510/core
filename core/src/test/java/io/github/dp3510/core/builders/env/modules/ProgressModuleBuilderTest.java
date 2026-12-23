package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ProgressModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ProgressModuleBuilderTest {

    @Test
    public void testProgressModuleUsesDefaults() {

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals(240, result.getData().TERMINAL_PROGRESS_DEFAULT_WIDTH);
        assertEquals(13, result.getData().TERMINAL_PROGRESS_MIN_WIDTH);
        assertEquals(71, result.getData().TERMINAL_PROGRESS_MIN_LINE_WIDTH);
        assertEquals(360, result.getData().TERMINAL_PROGRESS_MAX_LINE_WIDTH);
        assertEquals(24, result.getData().TERMINAL_PROGRESS_NAME_MAX_LENGTH);
        assertEquals(48, result.getData().TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH);
        assertEquals(500, result.getData().TERMINAL_PROGRESS_BLINK_PERIOD_MS);
        assertEquals(8, result.getData().TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testProgressModuleUsesExplicitValues() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_DEFAULT_WIDTH", "100");
        values.put("TERMINAL_PROGRESS_MIN_WIDTH", "20");
        values.put("TERMINAL_PROGRESS_MIN_LINE_WIDTH", "80");
        values.put("TERMINAL_PROGRESS_MAX_LINE_WIDTH", "160");
        values.put("TERMINAL_PROGRESS_NAME_MAX_LENGTH", "30");
        values.put("TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH", "60");
        values.put("TERMINAL_PROGRESS_BLINK_PERIOD_MS", "250");
        values.put("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", "12");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(100, result.getData().TERMINAL_PROGRESS_DEFAULT_WIDTH);
        assertEquals(20, result.getData().TERMINAL_PROGRESS_MIN_WIDTH);
        assertEquals(80, result.getData().TERMINAL_PROGRESS_MIN_LINE_WIDTH);
        assertEquals(160, result.getData().TERMINAL_PROGRESS_MAX_LINE_WIDTH);
        assertEquals(30, result.getData().TERMINAL_PROGRESS_NAME_MAX_LENGTH);
        assertEquals(60, result.getData().TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH);
        assertEquals(250, result.getData().TERMINAL_PROGRESS_BLINK_PERIOD_MS);
        assertEquals(12, result.getData().TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);
        assertTrue(result.getData().ARE_SET);
    }

    @Test
    public void testMaxLineWidthBelowMinLineWidthFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_MIN_LINE_WIDTH", "100");
        values.put("TERMINAL_PROGRESS_MAX_LINE_WIDTH", "90");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testMinLineWidthBelowLayoutFloorFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_MIN_LINE_WIDTH", "50");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroDefaultWidthFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_DEFAULT_WIDTH", "0");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroBlinkPeriodFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_BLINK_PERIOD_MS", "0");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroMaxVisibleRowsFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_MAX_VISIBLE_ROWS", "0");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testZeroNameMaxLengthFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_NAME_MAX_LENGTH", "0");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testUnparsableValueFails() {
        HashMap<String, String> values = new HashMap<>();
        values.put("TERMINAL_PROGRESS_MAX_LINE_WIDTH", "wide");

        ProcessingResult<ProgressModule> result = new ProgressModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testNoArgConstructorExposesSafeDefaults() {

        ProgressModule module = new ProgressModule();

        assertFalse(module.ARE_SET);
        assertEquals(240, module.TERMINAL_PROGRESS_DEFAULT_WIDTH);
        assertEquals(13, module.TERMINAL_PROGRESS_MIN_WIDTH);
        assertEquals(71, module.TERMINAL_PROGRESS_MIN_LINE_WIDTH);
        assertEquals(360, module.TERMINAL_PROGRESS_MAX_LINE_WIDTH);
        assertEquals(24, module.TERMINAL_PROGRESS_NAME_MAX_LENGTH);
        assertEquals(48, module.TERMINAL_PROGRESS_DESCRIPTION_MAX_LENGTH);
        assertEquals(500, module.TERMINAL_PROGRESS_BLINK_PERIOD_MS);
        assertEquals(8, module.TERMINAL_PROGRESS_MAX_VISIBLE_ROWS);
    }
}
