package io.github.dp3510.core.core;
// java
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.interfaces.environment.LxEnvironmentInt;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 7 — Error-path probe at the CoreStarterModule.processing
// seam, UPDATED for lifecycle-hardening a-03: the outer catch is now
// `catch (Throwable)` so an Error thrown anywhere inside the bootstrap
// sequence — environment reads in the basic-modules build or the
// additional-modules build — is CONTAINED: the bootstrap transaction
// rolls back, the lifecycle is marked FAILED and an honest failure
// ProcessingResult is returned instead of the Error escaping with the
// registry window left open and no FAILED mark (the mat-09d defect this
// step fixes). Two legs pin the contract at two different bootstrap
// depths.
@Tag("integration")
public class CoreStarterBootstrapErrorTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
        BootstrapTransactionModule.resetForTests();
    }

    // EARLY LEG — the environment throws Error while the basic modules
    // builder reads MAIN_MODULE_APP_NAME; the Error must be caught by
    // the Throwable boundary, rolled back and reported as a failure
    // result with the lifecycle FAILED
    @Test
    public void testEnvironmentErrorDuringBasicModulesIsContainedAndReported() {
        FaultingEnvironment environment = new FaultingEnvironment(baseValues(true), "MAIN_MODULE_APP_NAME");

        ProcessingResult<Boolean> result = null;
        try {
            result = new CoreStarterModule("mat09d-bootstrap-error-early", environment).processingWithResult();
        }
        catch (Throwable t) {
            fail("an Error inside the bootstrap must be contained by the a-03 Throwable boundary, got escaped [" + t + "]");
        }

        assertNotNull(result, "the contained Error path must still return a ProcessingResult");
        assertFalse(result.getSuccess(), "the contained Error must surface as a failed bootstrap result");
        assertLifecycleFailed("the a-03 failure path must mark the lifecycle FAILED after rollback");
    }

    // LATE LEG — the same Error raised on NETWORK_MODULE_TLS_VERSION, which is only read
    // while building the additional modules (mat-07 pins that step deep
    // into the sequence); the Error is still contained and reported
    @Test
    public void testEnvironmentErrorDuringAdditionalModulesIsContainedAndReported() {
        FaultingEnvironment environment = new FaultingEnvironment(baseValues(true), "NETWORK_MODULE_TLS_VERSION");

        ProcessingResult<Boolean> result = null;
        try {
            result = new CoreStarterModule("mat09d-bootstrap-error-late", environment).processingWithResult();
        }
        catch (Throwable t) {
            fail("an Error deep in the bootstrap must be contained by the a-03 Throwable boundary, got escaped [" + t + "]");
        }

        assertNotNull(result, "the contained Error path must still return a ProcessingResult");
        assertFalse(result.getSuccess(), "the contained Error must surface as a failed bootstrap result");
        assertLifecycleFailed("the a-03 failure path must mark the lifecycle FAILED after rollback");
    }

    // CONTROL — the identical environment with no fault key returns a
    // normal failed ProcessingResult, proving the harness itself reaches
    // the builders (an invalid NETWORK_MODULE_TLS_VERSION fails inside "building
    // additional modules" per the mat-07 characterization)
    @Test
    public void testSameEnvironmentWithoutFaultReturnsErrorResult() {
        Map<String, String> values = baseValues(true);
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.0");

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "mat09d-bootstrap-control",
            EnvironmentModule.of(values)
        ).processingWithResult();

        assertFalse(result.getSuccess());
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("building additional modules"), "the control must fail at the same step the fault leg probes, got [" + result.getMessage() + "]");
    }

    // HELPERS
    private static Map<String, String> baseValues(
        boolean autoStart
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", String.valueOf(autoStart));
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "mat09d-bootstrap-error-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.3");
        return values;
    }

    private static void assertLifecycleFailed(
        String message
    ) {
        CoreLifecycleStatus status = ModuleManager.getCoreLifecycleStatus();

        assertNotNull(status, message);
        assertEquals(CoreLifecycleState.FAILED, status.getState(), message);
    }

    // LxEnvironmentInt decorator: delegates every read to a wrapped
    // EnvironmentModule except reads of the single fault key, which throw
    // the Error under test — mirrors a hostile/broken env provider
    private static class FaultingEnvironment implements LxEnvironmentInt {

        private final EnvironmentModule DELEGATE;
        private final String FAULT_KEY;
        private final StackOverflowError FAILURE = new StackOverflowError("bootstrap-env-error");

        private FaultingEnvironment(
            Map<String, String> values,
            String faultKey
        ) {
            this.DELEGATE = EnvironmentModule.of(values);
            this.FAULT_KEY = faultKey;
        }

        private boolean isFaultKey(
            String key
        ) {
            return this.FAULT_KEY.equals(key);
        }

        @Override
        public String get(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.get(key);
        }

        @Override
        public boolean isSet(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.isSet(key);
        }

        @Override
        public ProcessingResult<String> parseString(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseString(key);
        }

        @Override
        public ProcessingResult<String> parseString(
            String key,
            String defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseString(key, defaultValue);
        }

        @Override
        public ProcessingResult<char[]> parseCharArray(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseCharArray(key);
        }

        @Override
        public ProcessingResult<Integer> parseInt(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseInt(key);
        }

        @Override
        public ProcessingResult<Integer> parseInt(
            String key,
            int defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseInt(key, defaultValue);
        }

        @Override
        public ProcessingResult<Integer> parsePort(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parsePort(key);
        }

        @Override
        public ProcessingResult<Integer> parsePort(
            String key,
            int defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parsePort(key, defaultValue);
        }

        @Override
        public ProcessingResult<Long> parseLong(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseLong(key);
        }

        @Override
        public ProcessingResult<Long> parseLong(
            String key,
            long defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseLong(key, defaultValue);
        }

        @Override
        public ProcessingResult<Long> parseBytes(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseBytes(key);
        }

        @Override
        public ProcessingResult<Long> parseBytes(
            String key,
            long defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseBytes(key, defaultValue);
        }

        @Override
        public ProcessingResult<Boolean> parseBoolean(
            String key
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseBoolean(key);
        }

        @Override
        public ProcessingResult<Boolean> parseBoolean(
            String key,
            boolean defaultValue
        ) {
            if (isFaultKey(key))
                throw this.FAILURE;

            return this.DELEGATE.parseBoolean(key, defaultValue);
        }

        @Override
        public LxEnvironmentInt with(
            String key,
            String value
        ) {
            return this.DELEGATE.with(key, value);
        }

        @Override
        public LxEnvironmentInt withAll(
            Map<String, String> values
        ) {
            return this.DELEGATE.withAll(values);
        }

        @Override
        public Map<String, String> asMap() {
            return this.DELEGATE.asMap();
        }

        @Override
        public boolean isOverridden(
            String key
        ) {
            return this.DELEGATE.isOverridden(key);
        }

        @Override
        public Set<String> fetchOverriddenKeys() {
            return this.DELEGATE.fetchOverriddenKeys();
        }
    }
}
