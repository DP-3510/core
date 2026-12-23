package io.github.dp3510.core.core;
// java
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// failsafe mode (MAIN_MODULE_FAILSAFE_MODE): on a core bootstrap failure
// the default behavior is unchanged — no TERMINAL module is initialized
// and the failure ProcessingResult is returned. With the flag set, the
// bootstrap keeps the process alive through a NON-DAEMON terminal started
// regardless of the startTerminal flag, while still returning the
// original failure result. The bootstrap failure is forced the same way
// CoreStarterBootstrapErrorTest's control leg does: an unsupported
// NETWORK_MODULE_TLS_VERSION fails inside "building additional modules".
@Tag("integration")
public class CoreBootstrapFailsafeModeTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        TerminalModule terminal = ModuleManager.getTerminal();

        if (terminal != null)
            terminal.stopAndWait(5000);

        ModuleManager.resetForTests();
    }

    // FAILSAFE OFF (default) — the flag is absent: a bootstrap failure
    // must not initialize the terminal, exactly like before the feature
    @Test
    public void testBootstrapFailureWithoutFailsafeLeavesTerminalUninitialized() {
        ProcessingResult<Boolean> result = bootstrap(failingBootstrapValues());

        assertFalse(result.getSuccess());
        assertNull(ModuleManager.getTerminal(), "failsafe off must not initialize the TERMINAL module on bootstrap failure");
    }

    // FAILSAFE OFF (explicit) — an explicit false behaves identically
    @Test
    public void testBootstrapFailureWithFailsafeFalseLeavesTerminalUninitialized() {
        Map<String, String> values = failingBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "false");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertFalse(result.getSuccess());
        assertNull(ModuleManager.getTerminal());
    }

    // FAILSAFE ON — a bootstrap failure still returns the failure result,
    // but the TERMINAL module is initialized NON-DAEMON and started so the
    // operator keeps a workable console; System.in is replaced by an
    // immediate-EOF stream so the input loop cannot hang the test JVM
    @Test
    public void testBootstrapFailureWithFailsafeKeepsTerminalAlive() {
        Map<String, String> values = failingBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        InputStream originalInput = System.in;
        System.setIn(new ByteArrayInputStream(new byte[0]));

        try {
            ProcessingResult<Boolean> result = bootstrap(values);

            assertFalse(result.getSuccess(), "failsafe mode must not convert the bootstrap failure into a success");
            assertNotNull(result.getMessage());

            TerminalModule terminal = ModuleManager.getTerminal();
            assertNotNull(terminal, "failsafe mode must initialize the TERMINAL module on bootstrap failure");
            assertTrue(terminal.fetchTerminalEnabled(), "failsafe mode must start the terminal regardless of the startTerminal flag");
        }
        finally {
            TerminalModule terminal = ModuleManager.getTerminal();

            if (terminal != null)
                terminal.stopAndWait(5000);

            System.setIn(originalInput);
        }
    }

    // FAILSAFE PARSE FAILURE — an unparsable flag is treated as the
    // default (off): no terminal keep-alive, honest failure result
    @Test
    public void testBootstrapFailureWithUnparsableFailsafeFallsBackToDisabled() {
        Map<String, String> values = failingBootstrapValues();
        values.put("MAIN_MODULE_FAILSAFE_MODE", "not-a-boolean");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertFalse(result.getSuccess());
        assertNull(ModuleManager.getTerminal(), "an unparsable failsafe flag must fall back to the default (off)");
    }

    // FAILSAFE ON + SUCCESSFUL BOOTSTRAP — the flag only affects the
    // failure path: a successful bootstrap with startTerminal(false)
    // still leaves the terminal uninitialized
    @Test
    public void testSuccessfulBootstrapWithFailsafeDoesNotStartTerminal() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "failsafe-bootstrap-test");
        values.put("MAIN_MODULE_FAILSAFE_MODE", "true");

        ProcessingResult<Boolean> result = bootstrap(values);

        assertTrue(result.getSuccess());
        assertNull(ModuleManager.getTerminal(), "failsafe mode must not start the terminal on a successful bootstrap");
    }

    // HELPERS
    private static ProcessingResult<Boolean> bootstrap(
        Map<String, String> values
    ) {
        return CoreBootstrapModule.builder()
            .appVersion("failsafe-mode-test")
            .environment(EnvironmentModule.of(values))
            .startTerminal(false)
            .build()
            .start();
    }

    // same environment shape as CoreStarterBootstrapErrorTest.baseValues;
    // CORE_AUTO_START must be true so the bootstrap proceeds past the
    // basic-modules stage into the additional-modules build, where
    // NETWORK_MODULE_TLS_VERSION=TLSv1.0 makes NetworkModuleBuilder fail and
    // processingWithResult() returns a failure ProcessingResult
    private static Map<String, String> failingBootstrapValues() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "true");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "failsafe-bootstrap-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.0");
        return values;
    }
}
