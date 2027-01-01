package io.github.dp3510.core.core;
// java
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.tools.VariablesModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// Untagged (default `mvn test`) unit coverage for CoreStarterModule —
// deliberately scoped to the paths that are deterministic and cheap:
// constructor/getter contracts, the seeded-module guard, the
// single-flight WARNING rejection and the failure/rollback funnel.
// The full successful bootstrap (basic + additional modules, file
// logging, HTTP clients, perf daemons, app-activity watchdog) mutates
// process-lifetime state and stays with the @Tag("integration")
// classes (CoreStarterSeededModulesTest, CoreStarterBootstrapErrorTest,
// CoreStarterBootstrapSingleFlightTest, CoreStarterModuleProgressTest).
// Isolation is the same reset pair those classes use: ModuleManager
// reseeds the post-construction defaults (clearing fixed roots,
// builders and consumer registrations alike) and
// BootstrapTransactionModule.resetForTests() releases a leaked claim.
public class CoreStarterModuleUnitTest {

    // the LxVariablesInt read accessors that a faulting variables
    // intercepts — mirrors CoreStarterBootstrapErrorTest.FaultingVariables,
    // which throws on exactly these methods and delegates with/withAll/
    // asMap/isOverridden/fetchOverriddenKeys verbatim
    private static final Set<String> READ_METHODS = Set.of(
        "get",
        "isSet",
        "parseString",
        "parseCharArray",
        "parseInt",
        "parsePort",
        "parseLong",
        "parseBytes",
        "parseBoolean"
    );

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

    // CONSTRUCTOR CONTRACT — all three constructors, the nullable
    // app-version side effect on ModuleManager.APP_VERSION, and the
    // explicit-variables fallback to the seeded module
    @Test
    public void testConstructorsExposeAppVersionAndVariables() {
        LxVariablesInt seededVariables = ModuleManager.getVariables();
        assertNotNull(seededVariables, "resetForTests must reseed the variables module");

        // no-arg constructor: null version, seeded variables
        CoreStarterModule plain = new CoreStarterModule();
        assertNull(plain.getAppVersion());
        assertSame(seededVariables, plain.getVariables());
        assertEquals("not-set", ModuleManager.getAppVersion(), "a null app version must not touch the static APP_VERSION");

        // version-only constructor: registers the version on ModuleManager
        CoreStarterModule versioned = new CoreStarterModule("unit-ctor-version");
        assertEquals("unit-ctor-version", versioned.getAppVersion());
        assertSame(seededVariables, versioned.getVariables());
        assertEquals("unit-ctor-version", ModuleManager.getAppVersion());

        // explicit variables wins over the seeded module; a null
        // explicit variables falls back to it
        LxVariablesInt explicitVariables = VariablesModule.of(Map.of("UNIT_KEY", "unit-value"));
        CoreStarterModule explicit = new CoreStarterModule(null, explicitVariables);
        assertNull(explicit.getAppVersion());
        assertSame(explicitVariables, explicit.getVariables());

        CoreStarterModule fallback = new CoreStarterModule("unit-ctor-fallback", null);
        assertSame(seededVariables, fallback.getVariables(), "a null explicit variables must fall back to the seeded module");
    }

    // SEEDED-MODULE GUARD — with the seeded LxVariablesInt removed and
    // no explicit variables, validateSeededModules fails BEFORE any
    // module building: the transaction is rolled back, the lifecycle is
    // marked FAILED and an honest ERROR result naming the missing module
    // is returned. Cheap path: no progress session, no registry window,
    // no builders run.
    @Test
    public void testMissingSeededVariablesFailsBootstrapAndMarksLifecycleFailed() {
        ModuleManager.removeModule(LxVariablesInt.class);

        CoreStarterModule starter = new CoreStarterModule("unit-missing-var");
        assertNull(starter.getVariables(), "the constructor must capture the absent seeded variables as null");

        ProcessingResult<Boolean> result = starter.processingWithResult();

        assertNotNull(result, "the seeded-module guard must still return a ProcessingResult");
        assertFalse(result.getSuccess(), "a missing seeded variables must fail the bootstrap");
        assertEquals(LogStatus.ERROR, result.getLogStatus());
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("LxVariablesInt"),
            "the failure must name the missing seeded module, got [" + result.getMessage() + "]");
        assertTrue(result.getMessage().contains("validating seeded modules"),
            "the failure must name the seeded-modules step, got [" + result.getMessage() + "]");

        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState(),
            "the seeded-module failure must mark the lifecycle FAILED");

        // the single-flight claim must have been released by the rollback:
        // an immediate retry reaches the SAME seeded-modules failure
        // instead of the single-flight WARNING rejection
        ProcessingResult<Boolean> retry = starter.processingWithResult();
        assertNotNull(retry);
        assertFalse(retry.getSuccess());
        assertNotEquals(LogStatus.WARNING, retry.getLogStatus(),
            "the released claim must allow a sequential retry, got [" + retry.getLogStatus() + "]");
    }

    // SINGLE-FLIGHT REJECTION — a held BootstrapTransactionModule claim
    // makes processing() lose the check-and-set deterministically (no
    // threads, no sleeps): the result is a WARNING rejection and the
    // lifecycle is NOT marked FAILED because the in-flight bootstrap
    // owns the lifecycle trajectory
    @Test
    public void testHeldBootstrapClaimRejectsProcessingWithoutMarkingFailed() {
        ProcessingResult<BootstrapTransactionModule> held = BootstrapTransactionModule.begin();
        assertTrue(held.getSuccess(), "the test must hold a real bootstrap claim");
        BootstrapTransactionModule transaction = held.getData();
        assertNotNull(transaction);

        try {
            ProcessingResult<Boolean> result = new CoreStarterModule(
                "unit-held-claim",
                VariablesModule.of(baseValues())
            ).processingWithResult();

            assertNotNull(result);
            assertFalse(result.getSuccess(), "the rejected bootstrap must not report success");
            assertEquals(LogStatus.WARNING, result.getLogStatus(),
                "the single-flight rejection must be a WARNING, got [" + result.getLogStatus() + "]");
            assertNotNull(result.getMessage());
            assertTrue(result.getMessage().contains("already in progress"),
                "the rejection must name the contention, got [" + result.getMessage() + "]");

            assertEquals(CoreLifecycleState.NOT_STARTED, ModuleManager.getCoreLifecycleStatus().getState(),
                "the rejected bootstrap must not touch the lifecycle owned by the in-flight run");
        }
        finally {
            // always release the held claim so a failed assertion cannot
            // wedge later bootstraps in this JVM
            transaction.abort();
        }

        ProcessingResult<BootstrapTransactionModule> after = BootstrapTransactionModule.begin();
        assertTrue(after.getSuccess(), "the held claim must be released for a later sequential begin()");
        if (after.getData() != null)
            after.getData().abort();
    }

    // DEEP FAILURE PATH — an Error thrown by the variables while the
    // basic-modules builder reads MAIN_MODULE_APP_NAME propagates past
    // the builders' Exception-only catches into processing()'s
    // catch (Throwable) boundary: the bootstrap transaction rolls back
    // (including the already-opened registry window), the lifecycle is
    // marked FAILED and an honest failure result is returned instead of
    // the Error escaping. Same probe as the integration-tagged
    // CoreStarterBootstrapErrorTest early leg, kept untagged because it
    // fails before file logging, the memory reserve, the app-activity
    // watchdog and every daemon starts.
    @Test
    public void testVariablesErrorDuringBootstrapIsContainedAndMarksFailed() {
        LxVariablesInt faultingVariables = faultingVariables(
            VariablesModule.of(baseValues()),
            "MAIN_MODULE_APP_NAME"
        );

        ProcessingResult<Boolean> result = null;
        try {
            result = new CoreStarterModule("unit-bootstrap-error", faultingVariables).processingWithResult();
        }
        catch (Throwable t) {
            fail("an Error inside the bootstrap must be contained by the Throwable boundary, got escaped [" + t + "]");
        }

        assertNotNull(result, "the contained Error path must still return a ProcessingResult");
        assertFalse(result.getSuccess(), "the contained Error must surface as a failed bootstrap result");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState(),
            "the failure path must mark the lifecycle FAILED after rollback");
    }

    // STEP-FAILURE BRANCH — a bad DEBUGGING_MODULE_TOGGLE_TIME_HOURS makes the
    // basic modules/tools build return a failure ProcessingResult (not an
    // exception), exercising the !basicModuleResult/!basicToolsResult
    // branch with its first-failure/secondary-failure message composition
    // and the full rollback funnel. Same var probe as
    // CoreStarterModuleProgressTest.testBasicModuleFailureFinalizesFailedAtAttemptedPercentage.
    @Test
    public void testBasicModulesFailureReturnsFailedBootstrapResult() {
        Map<String, String> values = baseValues();
        values.put("DEBUGGING_MODULE_TOGGLE_TIME_HOURS", "not-a-number");

        ProcessingResult<Boolean> result = new CoreStarterModule(
            "unit-basic-modules-failure",
            VariablesModule.of(values)
        ).processingWithResult();

        assertNotNull(result);
        assertFalse(result.getSuccess(), "the invalid toggle-hours value must fail the bootstrap");
        assertNotNull(result.getMessage());
        assertTrue(result.getMessage().contains("basic modules"),
            "the failure must name the basic-modules step, got [" + result.getMessage() + "]");
        assertEquals(CoreLifecycleState.FAILED, ModuleManager.getCoreLifecycleStatus().getState());
    }

    // HELPERS
    private static Map<String, String> baseValues() {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", "false");
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "core-starter-unit-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        values.put("NETWORK_MODULE_TLS_VERSION", "TLSv1.3");
        return values;
    }

    // a delegating LxVariablesInt proxy that throws the Error under
    // test on reads of the single fault key — the same fault contract as
    // CoreStarterBootstrapErrorTest.FaultingVariables but without ~200
    // lines of hand-written delegation
    private static LxVariablesInt faultingVariables(
        LxVariablesInt delegate,
        String faultKey
    ) {
        return (LxVariablesInt) Proxy.newProxyInstance(
            LxVariablesInt.class.getClassLoader(),
            new Class<?>[] { LxVariablesInt.class },
            (proxy, method, args) -> {
                if (args != null && args.length > 0 && faultKey.equals(args[0]) && READ_METHODS.contains(method.getName()))
                    throw new StackOverflowError("core-starter-unit-fault");

                try {
                    return method.invoke(delegate, args);
                }
                catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        );
    }
}
