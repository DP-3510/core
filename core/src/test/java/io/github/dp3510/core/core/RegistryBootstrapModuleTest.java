package io.github.dp3510.core.core;
// java
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryInt;
import io.github.dp3510.core.interfaces.registry.LxRegistryManagerInt;
import io.github.dp3510.core.interfaces.registry.RegistryBootstrapPhase;
import io.github.dp3510.core.interfaces.registry.RegistryEntryState;
import io.github.dp3510.core.interfaces.registry.RegistryLockState;
import io.github.dp3510.core.interfaces.registry.RootProtectionMode;
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenManagerInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;
import io.github.dp3510.core.modules.RootProtectionModule;
import io.github.dp3510.core.registry.RegistryManagerModule;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.registry.RegistryMutationBatch;
import io.github.dp3510.core.secrets.SecretManagerModule;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.terminal.TerminalModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// ur-03: registry bootstrap phase wiring — the manager opens IN_PROGRESS
// with the root registry installed, bootstrap-time registry mutations are
// allowed, and CoreStarterModule closes the phase exactly once at the end
// of its registration window on both the basic and the full bootstrap path
@Tag("integration")
public class RegistryBootstrapModuleTest {

    @BeforeEach
    public void resetRegistryBefore() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void resetRegistryAfter() {
        ModuleManager.resetForTests();
    }

    private Map<String, String> baseValues(
        boolean autoStart
    ) {
        Map<String, String> values = new HashMap<>();
        values.put("MAIN_MODULE_CORE_AUTO_START", String.valueOf(autoStart));
        values.put("MAIN_MODULE_IS_APP_ACTIVE", "true");
        values.put("MAIN_MODULE_APP_NAME", "ur-03-registry-bootstrap-test");
        values.put("NETWORK_MODULE_SSL_ENABLED", "false");
        values.put("VAULT_MODULE_USE", "false");
        values.put("BUILD_DEFAULT_HTTP_CLIENT", "false");
        values.put("BUILD_CUSTOM_HTTP_CLIENT", "false");
        values.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", "false");
        return values;
    }

    @Test
    public void testOpenIsIdempotentAndInstallsRootRegistry() {
        assertNull(ModuleManager.getRegistryManager(), "The registry manager must not exist before the bootstrap phase is opened.");

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        ProcessingResult<LxRegistryManagerInt> openResult = registryBootstrap.processing();

        assertTrue(openResult.getSuccess(), "Opening the registry bootstrap phase failed: " + openResult.getMessage());
        LxRegistryManagerInt registryManager = openResult.getData();
        assertNotNull(registryManager);
        assertSame(registryManager, ModuleManager.getRegistryManager());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase());

        LxRegistryInt rootRegistry = registryManager.getRootRegistry();
        assertNotNull(rootRegistry, "The root registry must be installed while the phase is IN_PROGRESS.");
        assertTrue(rootRegistry.isRoot());
        assertEquals(RegistryBootstrapModule.ROOT_REGISTRY_ID, rootRegistry.getRegistryId());
        assertEquals(RegistryLockState.UNLOCKED, rootRegistry.getLockState(), "ur-03 does not lock the root; the LOCK transition is owned by ur-04.");

        // reopening returns the same manager instance
        ProcessingResult<LxRegistryManagerInt> reopenResult = registryBootstrap.processing();
        assertTrue(reopenResult.getSuccess());
        assertSame(registryManager, reopenResult.getData());
    }

    @Test
    public void testRegistryManagerKeyIsProtectedFixedRoot() {
        // consumer pre-registration of the reserved key is rejected with
        // WARNING, not silently adopted by the bootstrap wiring
        assertFalse(ModuleManager.addAdditionalModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, new RegistryManagerModule()));
        assertNull(ModuleManager.getRegistryManager(), "A consumer-registered foreign manager must not be adopted.");

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());
        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        // consumer replace/remove of the fixed-root key is rejected and the
        // stored manager instance is untouched
        assertFalse(ModuleManager.replaceAdditionalModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, new RegistryManagerModule()));
        assertFalse(ModuleManager.removeAdditionalModule(ModuleManagerModule.REGISTRY_MANAGER_KEY));
        assertSame(registryManager, ModuleManager.getRegistryManager());
    }

    @Test
    public void testModuleRegistryStoresAreRegisteredWithManager() {
        // ur-05: the module registry runs on the universal system — its
        // typed/keyed store plus the builder and module-factory stores are
        // NON-ROOT registries registered with the registry-of-registries
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        ModuleManagerModule moduleManagerModule = (ModuleManagerModule) ModuleManager.getModuleRegistry();

        assertNotNull(registryManager.getRegistry(moduleManagerModule.getRegistryStore().getRegistryId()), "The module store must be registered with the registry manager.");
        assertNotNull(registryManager.getRegistry(moduleManagerModule.getBuilderRegistry().getRegistryStore().getRegistryId()), "The builder store must be registered with the registry manager.");
        assertNotNull(registryManager.getRegistry(moduleManagerModule.getModuleFactoryRegistry().getRegistryStore().getRegistryId()), "The module-factory store must be registered with the registry manager.");

        // repeated opens stay idempotent — the stores are not re-registered;
        // the fresh manager holds exactly the root registry plus the three
        // module-registry stores
        assertTrue(registryBootstrap.processing().getSuccess());
        assertEquals(4, registryManager.getRegistryIds().size(), "Only the root registry plus the three module stores may be registered.");
    }

    @Test
    public void testConsumerStoresSelfRegisterWithManager() {
        // ur-07: the terminal command store and the secret store are
        // consumer-owned NON-ROOT registries that self-register with the
        // registry-of-registries lazily on first use — both inside and
        // after the bootstrap window
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertNotNull(registryManager);

        SecretManagerModule secretManager = new SecretManagerModule();
        assertTrue(secretManager.put("ur-07-secret", "value".toCharArray()).getSuccess());
        RegistryModule secretStore = secretManager.getRegistryStore();

        TerminalModule terminal = new TerminalModule();
        terminal.placeCommand("$ ur-07-command", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.success(LogStatus.INFO,
                    "Test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }
        });
        RegistryModule commandStore = terminal.getRegistryStore();

        assertFalse(secretStore.isRoot(), "The secret store must be a NON-ROOT registry.");
        assertFalse(commandStore.isRoot(), "The command store must be a NON-ROOT registry.");
        assertEquals(RegistryLockState.UNLOCKED, secretStore.getLockState(), "The consumer-owned secret store stays UNLOCKED.");
        assertEquals(RegistryLockState.UNLOCKED, commandStore.getLockState(), "The consumer-owned command store stays UNLOCKED.");

        assertNotNull(registryManager.getRegistry(secretStore.getRegistryId()), "The secret store must be registered with the registry manager.");
        assertNotNull(registryManager.getRegistry(commandStore.getRegistryId()), "The command store must be registered with the registry manager.");

        // entry metadata carries the owning module and the ACTIVE state.
        // reg-2 (F30): the secret store's raw reads are owner-credential
        // gated and this package cannot reach the credential, so the
        // secret store's metadata surface is asserted through the
        // SECURITY denial shape — the owner/state proof for store
        // entries lives on the open-policy command store below and in
        // SecretManagerModuleTest's credentialed store assertions
        assertFalse(secretStore.getEntry("ur-07-secret").getSuccess());
        assertEquals(LogStatus.SECURITY, secretStore.getEntry("ur-07-secret").getLogStatus());
        // canonical registry keys are bare kebab names — the "$" input
        // alias is stripped by normalizeCommandName at registration
        assertEquals("terminal-module", commandStore.getEntry("ur-07-command").getData().getOwner());
        assertEquals(RegistryEntryState.ACTIVE, commandStore.getEntry("ur-07-command").getData().getState());

        // self-registration is idempotent — repeated uses do not duplicate
        // or reject the already-registered store ids
        assertTrue(secretManager.put("ur-07-secret-2", "value".toCharArray()).getSuccess());
        terminal.placeCommand("$ ur-07-command-2", new LxCommandInt() {
            @Override
            public ProcessingResult<Boolean> processing(
                TerminalCommandInvocation invocation
            ) {
                return ProcessingResult.success(LogStatus.INFO,
                    "Test command finished.", true);
            }

            @Override
            public boolean fetchInteractiveInput() {
                return false;
            }
        });
        assertEquals(6, registryManager.getRegistryIds().size(), "Only the root, the three module stores and the two consumer stores may be registered.");
    }

    @Test
    public void testCompleteBootstrapRequiresOpenedManager() {
        ProcessingResult<RegistryBootstrapPhase> result = new RegistryBootstrapModule().completeBootstrap();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
    }

    @Test
    public void testBootstrapWindowAllowsRegistrationsAndPostBootstrapGatesActivate() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();

        // bootstrap-time registrations are allowed while IN_PROGRESS:
        // a non-root registry and a mutation on the still-UNLOCKED root.
        // rgp-4a: direct root entry mutation is rejected even while
        // UNLOCKED — the window mutation goes through the atomic
        // mutateUnlocked(token, batch) path instead
        assertTrue(registryManager.registerRegistry(new RegistryModule("during-bootstrap", false)).getSuccess());
        LxRegistryInt rootRegistry = registryManager.getRootRegistry();

        ProcessingResult<LxTokenInt> windowTokenResult = registryBootstrap.issueRootUnlockToken();
        assertTrue(windowTokenResult.getSuccess(), "Root unlock token issuance failed: " + windowTokenResult.getMessage());

        RegistryMutationBatch bootstrapBatch = new RegistryMutationBatch();
        bootstrapBatch.addKeyedRegister("ur-03-test", "bootstrap-entry", new Object());
        assertTrue(((RegistryModule) rootRegistry).mutateUnlocked(windowTokenResult.getData(), bootstrapBatch).getSuccess());

        ProcessingResult<RegistryBootstrapPhase> completed = registryBootstrap.completeBootstrap();
        assertTrue(completed.getSuccess());
        assertEquals(RegistryBootstrapPhase.COMPLETED, completed.getData());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());

        // double completion is rejected with WARNING
        ProcessingResult<RegistryBootstrapPhase> second = registryBootstrap.completeBootstrap();
        assertFalse(second.getSuccess());
        assertEquals(LogStatus.WARNING, second.getLogStatus());

        // post-bootstrap gates: non-root registry-set changes stay allowed,
        // a second root-flagged registry is rejected
        assertTrue(registryManager.registerRegistry(new RegistryModule("after-bootstrap", false)).getSuccess());
        ProcessingResult<Boolean> secondRoot = registryManager.registerRegistry(new RegistryModule("second-root", true));
        assertFalse(secondRoot.getSuccess());
        assertEquals(LogStatus.WARNING, secondRoot.getLogStatus());

        // entries registered during the window remain readable after completion;
        // reg-2 (F48): root reads are READ-gated — the assertion presents a
        // real READ-scoped token minted on the seeded token manager
        LxTokenInt readToken = issueRootReadToken();
        assertTrue(((RegistryModule) rootRegistry).exists("bootstrap-entry", readToken));
        assertNotNull(registryManager.getRegistry("during-bootstrap"));
    }

    @Test
    public void testCoreStarterClosesBootstrapPhaseOnBasicPath() {
        // a registration made while the window is open must survive the
        // starter run — bootstrap-time registrations are part of the window
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());
        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase());
        assertTrue(registryManager.registerRegistry(new RegistryModule("pre-starter", false)).getSuccess());

        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("ur-03-registry-bootstrap-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess(), "Core bootstrap failed: " + result.getMessage());
        assertEquals(RegistryBootstrapPhase.COMPLETED, ModuleManager.getRegistryManager().getBootstrapPhase(), "The registry bootstrap phase must be COMPLETED after the basic bootstrap path.");
        assertNotNull(ModuleManager.getRegistryManager().getRegistry("pre-starter"), "A registry registered during the bootstrap window must survive starter completion.");
        assertNotNull(ModuleManager.getRegistryManager().getRootRegistry());
    }

    @Test
    public void testCoreStarterClosesBootstrapPhaseOnFullPath() {
        ProcessingResult<Boolean> result = CoreBootstrapModule.builder()
            .appVersion("ur-03-registry-bootstrap-test")
            .environment(EnvironmentModule.of(baseValues(true)))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(result.getSuccess(), "Core bootstrap failed: " + result.getMessage());
        assertEquals(RegistryBootstrapPhase.COMPLETED, ModuleManager.getRegistryManager().getBootstrapPhase(), "The registry bootstrap phase must be COMPLETED after the full bootstrap path.");
        assertNotNull(ModuleManager.getRegistryManager().getRootRegistry());
    }

    @Test
    public void testBootstrapCompletionLocksRootRegistry() {
        // ur-04 (D-UR-2): completing the bootstrap window engages root
        // protection — the root registry is LOCKED and every mutation is
        // rejected until an explicit privileged UNLOCK
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());
        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        LxRegistryInt rootRegistry = registryManager.getRootRegistry();
        assertEquals(RegistryLockState.UNLOCKED, rootRegistry.getLockState(), "The bootstrap window keeps the root UNLOCKED while IN_PROGRESS.");

        // sec-05 (section 03 D2): under STRICT_PROTECTION — the absent
        // config default — root token issuance is permitted only while
        // the bootstrap phase is IN_PROGRESS, so the composition root
        // must mint the capability during the window, before
        // completeBootstrap latches the mode and closes issuance
        ProcessingResult<LxTokenInt> tokenResult = registryBootstrap.issueRootUnlockToken();
        assertTrue(tokenResult.getSuccess(), "Root unlock token issuance failed: " + tokenResult.getMessage());
        assertEquals(RegistryBootstrapModule.ROOT_REGISTRY_ID, tokenResult.getData().getScope().getTargetSecurityId());

        assertTrue(registryBootstrap.completeBootstrap().getSuccess());
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState(), "Root protection must be LOCKED once bootstrap completes.");

        // every root mutation is rejected with WARNING while LOCKED
        ProcessingResult<Boolean> mutation = rootRegistry.register("ur-04-test", "post-bootstrap", new Object());
        assertFalse(mutation.getSuccess());
        assertEquals(LogStatus.WARNING, mutation.getLogStatus());
        // reg-2 (F48): the absence check presents a READ-scoped token so the
        // assertion observes entry absence, not the READ denial shape
        LxTokenInt readToken = issueRootReadToken();
        assertFalse(((RegistryModule) rootRegistry).exists("post-bootstrap", readToken));

        // the no-arg contract UNLOCK is rejected — privilege is required
        assertFalse(rootRegistry.requestUnlock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState());

        // the composition root issued the capability token during the
        // window; consuming it still requires the concrete
        // RegistryModule implementation
        assertTrue(((RegistryModule) rootRegistry).requestUnlock(tokenResult.getData()).getSuccess());
        assertEquals(RegistryLockState.UNLOCKED, rootRegistry.getLockState());

        // rgp-4a: even while UNLOCKED the root authorizes entry mutation
        // only inside the atomic mutateUnlocked(token, batch) window
        RegistryMutationBatch postUnlockBatch = new RegistryMutationBatch();
        postUnlockBatch.addKeyedRegister("ur-04-test", "post-unlock", new Object());
        assertTrue(((RegistryModule) rootRegistry).mutateUnlocked(tokenResult.getData(), postUnlockBatch).getSuccess());
        // reg-2 (F48): root reads are READ-gated — present the READ token
        assertTrue(((RegistryModule) rootRegistry).exists("post-unlock", issueRootReadToken()));

        // and the root can be LOCKed again explicitly
        assertTrue(rootRegistry.requestLock().getSuccess());
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState());
        assertFalse(rootRegistry.register("ur-04-test", "relocked", new Object()).getSuccess());
    }

    @Test
    public void testCompleteBootstrapLocksRootBeforeFlippingPhase() {
        // review-ur-04 F1 ordering invariant: the root LOCK is re-asserted
        // BEFORE the phase flip, so a LOCK failure must leave the phase
        // IN_PROGRESS (retryable) — never COMPLETED-but-UNLOCKED. Proven
        // with a root whose requestLock fails once: under the old
        // phase-first order the phase assertion below would observe
        // COMPLETED and this test would fail
        RegistryManagerModule registryManager = new RegistryManagerModule();

        final boolean[] lockFails = { true };
        RegistryModule rootRegistry = new RegistryModule(RegistryBootstrapModule.ROOT_REGISTRY_ID, true) {
            @Override
            public ProcessingResult<RegistryLockState> requestLock() {
                if (lockFails[0])
                    return ProcessingResult.error(LogStatus.ERROR, "Injected requestLock failure.");

                return super.requestLock();
            }
        };

        assertTrue(registryManager.registerRegistry(rootRegistry).getSuccess());
        ((ModuleManagerModule) ModuleManager.getModuleRegistry()).storeFixedRootModule(ModuleManagerModule.REGISTRY_MANAGER_KEY, registryManager);
        assertSame(registryManager, ModuleManager.getRegistryManager());

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        ProcessingResult<RegistryBootstrapPhase> failed = registryBootstrap.completeBootstrap();

        assertFalse(failed.getSuccess());
        assertEquals(LogStatus.ERROR, failed.getLogStatus());
        assertEquals(RegistryBootstrapPhase.IN_PROGRESS, registryManager.getBootstrapPhase(), "A failed root LOCK must not flip the phase — completion stays retryable.");
        assertEquals(RegistryLockState.UNLOCKED, rootRegistry.getLockState());

        // retry succeeds once the LOCK can be engaged: the phase flips and
        // the root ends LOCKED — post-COMPLETED => LOCKED holds by
        // construction, there is no UNLOCKED window
        lockFails[0] = false;
        ProcessingResult<RegistryBootstrapPhase> completed = registryBootstrap.completeBootstrap();
        assertTrue(completed.getSuccess(), "Retry failed: " + completed.getMessage());
        assertEquals(RegistryBootstrapPhase.COMPLETED, registryManager.getBootstrapPhase());
        assertEquals(RegistryLockState.LOCKED, rootRegistry.getLockState());
    }

    @Test
    public void testIssueRootUnlockTokenRequiresOpenedManager() {
        ProcessingResult<LxTokenInt> result = new RegistryBootstrapModule().issueRootUnlockToken();

        assertFalse(result.getSuccess());
        assertEquals(LogStatus.ERROR, result.getLogStatus());
    }

    @Test
    public void testRootUnlockTokenScopeValidatesForRootAndDeniesForeignTargets() {
        // sec-05 acceptance: the issued token is ACTIVE and validates for
        // UNLOCK and WRITE on core-root, and is denied for other targets
        // and for operations outside its scope
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        ProcessingResult<LxTokenInt> tokenResult = registryBootstrap.issueRootUnlockToken();
        assertTrue(tokenResult.getSuccess(), "Root unlock token issuance failed: " + tokenResult.getMessage());

        LxTokenInt token = tokenResult.getData();
        assertEquals(SecurityTokenState.ACTIVE, token.getState(), "A freshly issued token must be ACTIVE.");
        assertEquals(RegistryBootstrapModule.ROOT_REGISTRY_ID, token.getScope().getTargetSecurityId());

        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager, "The token manager must be available after bootstrap open.");

        assertTrue(tokenManager.validateToken(token, SecurityOperationKind.UNLOCK, RegistryBootstrapModule.ROOT_REGISTRY_ID).getSuccess(),
            "The root unlock token must validate for UNLOCK on core-root.");
        assertTrue(tokenManager.validateToken(token, SecurityOperationKind.WRITE, RegistryBootstrapModule.ROOT_REGISTRY_ID).getSuccess(),
            "The root unlock token must validate for WRITE on core-root.");
        assertFalse(tokenManager.validateToken(token, SecurityOperationKind.UNLOCK, "foreign-target").getSuccess(),
            "The root unlock token must be denied for a foreign target.");
        assertFalse(tokenManager.validateToken(token, SecurityOperationKind.WRITE, "foreign-target").getSuccess(),
            "The root unlock token must be denied for WRITE on a foreign target.");
        assertFalse(tokenManager.validateToken(token, SecurityOperationKind.READ, RegistryBootstrapModule.ROOT_REGISTRY_ID).getSuccess(),
            "The root unlock token must be denied for operations outside its scope.");
    }

    @Test
    public void testRootUnlockTokenIssuanceDeniedAfterCompletionUnderStrictProtection() {
        // sec-05 gate (section 03 D2): STRICT_PROTECTION — the absent
        // config default — closes root token issuance once the bootstrap
        // phase is COMPLETED; issuance during IN_PROGRESS stays open
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        assertTrue(registryBootstrap.issueRootUnlockToken().getSuccess(), "Issuance must be permitted while the bootstrap phase is IN_PROGRESS.");

        assertTrue(registryBootstrap.completeBootstrap().getSuccess());
        assertEquals(RootProtectionMode.STRICT_PROTECTION, ModuleManager.getRegistryManager().getProtectionMode());

        ProcessingResult<LxTokenInt> denied = registryBootstrap.issueRootUnlockToken();
        assertFalse(denied.getSuccess(), "Post-COMPLETED issuance must be denied under STRICT_PROTECTION.");
        assertEquals(LogStatus.SECURITY, denied.getLogStatus());
    }

    @Test
    public void testRootUnlockTokenIssuancePermittedAfterCompletionUnderDynamicAccess() {
        // sec-05 gate (section 03 D2): DYNAMIC_ACCESS keeps the same
        // centralized issuance path available after COMPLETED
        ModuleManager.getModuleRegistry().storeModule(RootProtectionModule.class, new RootProtectionModule("DYNAMIC_ACCESS", 4));

        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());
        assertTrue(registryBootstrap.completeBootstrap().getSuccess());
        assertEquals(RootProtectionMode.DYNAMIC_ACCESS, ModuleManager.getRegistryManager().getProtectionMode());

        ProcessingResult<LxTokenInt> result = registryBootstrap.issueRootUnlockToken();
        assertTrue(result.getSuccess(), "Post-COMPLETED issuance must stay permitted under DYNAMIC_ACCESS: " + result.getMessage());
        assertEquals(SecurityTokenState.ACTIVE, result.getData().getState());
        assertEquals(RegistryBootstrapModule.ROOT_REGISTRY_ID, result.getData().getScope().getTargetSecurityId());
    }

    // lifecycle-hardening a-04 TERMINATED row: after the registry
    // management freeze the bootstrap completion can never run — the
    // protection-mode latch inside completeBootstrap is rejected first,
    // so phase, mode, root lock and registry set all stay untouched
    @Test
    public void testCompleteBootstrapRejectedAfterRegistryManagementTerminated() {
        RegistryBootstrapModule registryBootstrap = new RegistryBootstrapModule();
        assertTrue(registryBootstrap.processing().getSuccess());

        LxRegistryManagerInt registryManager = ModuleManager.getRegistryManager();
        assertTrue(registryManager instanceof RegistryManagerModule);
        assertTrue(((RegistryManagerModule) registryManager).terminateRegistryManagement().getSuccess());
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());

        ProcessingResult<RegistryBootstrapPhase> completed = registryBootstrap.completeBootstrap();
        assertFalse(completed.getSuccess(), "completeBootstrap must be rejected on a TERMINATED manager.");
        assertEquals(RegistryBootstrapPhase.TERMINATED, registryManager.getBootstrapPhase());
        assertNull(registryManager.getProtectionMode(), "A terminated manager must not latch a protection mode.");
        assertNotNull(registryManager.getRootRegistry(), "Reads stay open after termination.");
    }

    @Test
    public void testRepeatedStarterRunsKeepCompletedPhase() {
        ProcessingResult<Boolean> first = CoreBootstrapModule.builder()
            .appVersion("ur-03-registry-bootstrap-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .startTerminal(false)
            .build()
            .start();
        assertTrue(first.getSuccess(), "First core bootstrap failed: " + first.getMessage());

        // a second starter run re-encounters the already-COMPLETED phase;
        // the idempotent WARNING rejection inside completeBootstrap must not
        // abort an otherwise successful bootstrap
        ProcessingResult<Boolean> second = CoreBootstrapModule.builder()
            .appVersion("ur-03-registry-bootstrap-test")
            .environment(EnvironmentModule.of(baseValues(false)))
            .startTerminal(false)
            .build()
            .start();

        assertTrue(second.getSuccess(), "Repeated core bootstrap failed: " + second.getMessage());
        assertEquals(RegistryBootstrapPhase.COMPLETED, ModuleManager.getRegistryManager().getBootstrapPhase());
    }

    // reg-2 (F48) test support: mints a REAL READ-scoped token on the
    // SEEDED token manager so root-registry read assertions observe
    // entry state instead of the READ denial shape. The "registry-unlock"
    // type cannot carry READ (its scope validator restricts operations to
    // {UNLOCK, WRITE}), so the test registers a permissive publicly
    // issuable type on the concrete TokenManagerModule and issues through
    // the public issueToken path — the same record the lazy
    // TokenAuthorizationPolicyModule resolves via
    // ModuleManager.getTokenManager()
    private static LxTokenInt issueRootReadToken() {
        LxTokenManagerInt tokenManager = ModuleManager.getTokenManager();
        assertNotNull(tokenManager, "The seeded token manager must be available.");
        assertTrue(tokenManager instanceof TokenManagerModule, "The seeded token manager must be the concrete TokenManagerModule.");

        TokenManagerModule tokenManagerModule = (TokenManagerModule) tokenManager;
        if (!tokenManagerModule.requireTokenType(RootReadTokenType.TYPE_ID).getSuccess())
            assertTrue(tokenManagerModule.registerTokenType(new RootReadTokenType()).getSuccess(), "The root-read token type was not registered.");

        Set<SecurityOperationKind> permittedOperations = new LinkedHashSet<>();
        permittedOperations.add(SecurityOperationKind.READ);

        LxTokenScopeInt scope = new TokenScopeModule(RegistryBootstrapModule.ROOT_REGISTRY_ID, permittedOperations);
        ProcessingResult<LxTokenInt> issued = tokenManagerModule.issueToken(RootReadTokenType.TYPE_ID, "root-read-test", scope);

        assertTrue(issued.getSuccess(), "Root read token issuance failed: " + issued.getMessage());
        return issued.getData();
    }

    // reg-2 test double: accepts any scope and authorizes any use — the
    // scope binding to core-root + {READ} is what the assertions exercise
    private static class RootReadTokenType implements LxTokenTypeInt {

        private static final String TYPE_ID = "test-root-read";

        @Override
        public String getTypeId() { return TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return 0; }

        @Override
        public int getSecretLengthChars() { return 16; }

        @Override
        public Long getDefaultTtlMicros() { return null; }

        @Override
        public boolean isSingleUse() { return false; }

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
}
