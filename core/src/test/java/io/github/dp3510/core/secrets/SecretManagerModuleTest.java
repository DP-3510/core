package io.github.dp3510.core.secrets;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.registry.RegistryModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

public class SecretManagerModuleTest {

    @Test
    public void testMissingKeyFails() {
        LxSecretStoreInt secretManager = new SecretManagerModule();

        assertFalse(secretManager.get("missing").getSuccess());
        assertNull(secretManager.get("missing").getData());
    }

    @Test
    public void testNullKeyFails() {
        LxSecretStoreInt secretManager = new SecretManagerModule();

        assertFalse(secretManager.get(null).getSuccess());
    }

    @Test
    public void testPutStoresDefensiveCopy() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        char[] input = "secret".toCharArray();

        assertTrue(secretManager.put("key", input).getSuccess());
        input[0] = 'X';

        assertEquals('s', secretManager.get("key").getData()[0]);
    }

    @Test
    public void testGetReturnsDefensiveCopy() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        char[] firstCopy = secretManager.get("key").getData();
        firstCopy[0] = 'X';

        assertEquals('s', secretManager.get("key").getData()[0]);
    }

    @Test
    public void testUseDoesNotRemoveSecret() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());
        final char[] firstCharacter = new char[1];

        secretManager.use("key", new LxSecretStoreInt.SecretAction() {
            @Override
            public void execute(char[] secret) {
                firstCharacter[0] = secret[0];
            }
        });

        assertEquals('s', firstCharacter[0]);
        assertTrue(secretManager.exist("key"));
    }

    @Test
    public void testUseAndClearRemovesSecret() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());
        final char[] firstCharacter = new char[1];

        secretManager.useAndClear("key", new LxSecretStoreInt.SecretAction() {
            @Override
            public void execute(char[] secret) {
                firstCharacter[0] = secret[0];
            }
        });

        assertEquals('s', firstCharacter[0]);
        assertFalse(secretManager.exist("key"));
        assertFalse(secretManager.get("key").getSuccess());
    }

    @Test
    public void testRemoveClearsSecret() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        secretManager.remove("key");

        assertFalse(secretManager.exist("key"));
        assertFalse(secretManager.get("key").getSuccess());
    }

    @Test
    public void testPutZeroesReplacedSecret() {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        // ur-07: the live stored array is reachable through the
        // universal-registry store backing the secret manager
        char[] replacedSecret = (char[]) secretManager.getRegistryStore().get("key", secretManager.storeAccessCredential());
        assertNotNull(replacedSecret);

        assertTrue(secretManager.put("key", "rotated".toCharArray()).getSuccess());

        for (int i = 0; i < replacedSecret.length; i++)
            assertEquals('\0', replacedSecret[i]);
    }

    @Test
    public void testLockedStorePutKeepsActiveSecretAndFails() {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        // ur-07 F1: the live stored array is reachable through the
        // universal-registry store; requestLock() is unprivileged on this
        // NON-ROOT consumer store
        char[] storedSecret = (char[]) secretManager.getRegistryStore().get("key", secretManager.storeAccessCredential());
        assertNotNull(storedSecret);
        assertTrue(secretManager.getRegistryStore().requestLock(secretManager.storeAccessCredential()).getSuccess());

        ProcessingResult<Boolean> putResult = secretManager.put("key", "rotated".toCharArray());

        // a rejected replace must report failure and must NOT zero the
        // still-ACTIVE stored array in place
        assertFalse(putResult.getSuccess());
        for (int i = 0; i < storedSecret.length; i++)
            assertEquals("secret".charAt(i), storedSecret[i]);

        // the old secret is still intact and the new one was never stored
        assertEquals('s', secretManager.get("key").getData()[0]);
        assertFalse(secretManager.put("other", "other".toCharArray()).getSuccess());
        assertFalse(secretManager.exist("other"));
    }

    @Test
    public void testLockedStoreRemoveUseAndClearKeepActiveSecret() {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        char[] storedSecret = (char[]) secretManager.getRegistryStore().get("key", secretManager.storeAccessCredential());
        assertNotNull(storedSecret);
        assertTrue(secretManager.getRegistryStore().requestLock(secretManager.storeAccessCredential()).getSuccess());

        // remove: rejected removal must not zero the still-ACTIVE array
        assertFalse(secretManager.remove("key").getSuccess());
        for (int i = 0; i < storedSecret.length; i++)
            assertEquals("secret".charAt(i), storedSecret[i]);
        assertTrue(secretManager.exist("key"));

        // useAndClear: rejected removal must not zero the array and must
        // not execute the action (the secret was not cleared)
        final boolean[] actionExecuted = new boolean[1];
        secretManager.useAndClear("key", new LxSecretStoreInt.SecretAction() {
            @Override
            public void execute(char[] secret) {
                actionExecuted[0] = true;
            }
        });
        assertFalse(actionExecuted[0]);
        for (int i = 0; i < storedSecret.length; i++)
            assertEquals("secret".charAt(i), storedSecret[i]);
        assertTrue(secretManager.exist("key"));

        // clear: rejected removals must leave every stored array intact
        secretManager.clear();
        for (int i = 0; i < storedSecret.length; i++)
            assertEquals("secret".charAt(i), storedSecret[i]);
        assertTrue(secretManager.exist("key"));
    }

    @Test
    public void testEmptyKeyIsRejected() {
        SecretManagerModule secretManager = new SecretManagerModule();

        // the former ConcurrentHashMap stored secrets under the empty key;
        // the universal keyed store rejects empty keys, so put("", ...)
        // must fail honestly instead of reporting success while storing
        // nothing
        assertFalse(secretManager.put("", "secret".toCharArray()).getSuccess());
        assertFalse(secretManager.exist(""));
        assertTrue(secretManager.keySet().isEmpty());
    }

    @Test
    public void testConcurrentRemoveDuringGetNeverReturnsPartiallyClearedCopy() throws Exception {
        final int threadCount = 4;
        final int iterations = 2000;
        final String secretText = "secret-value";
        final SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", secretText.toCharArray());

        final AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread[] threads = new Thread[threadCount];
        for (int t = 0; t < threadCount; t++) {
            final int mode = t % 3;
            threads[t] = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        for (int i = 0; i < iterations && failure.get() == null; i++) {
                            if (mode == 0) {
                                // reader: every successful get must return a fully populated copy
                                ProcessingResult<char[]> result = secretManager.get("key");
                                if (result.getSuccess() && result.getData() != null) {
                                    char[] copy = result.getData();
                                    for (int j = 0; j < copy.length; j++) {
                                        if (copy[j] != secretText.charAt(j)) {
                                            failure.compareAndSet(null,
                                                new AssertionError("Partially cleared secret copy returned."));
                                            break;
                                        }
                                    }
                                    Arrays.fill(copy, '\0');
                                }
                            }
                            else if (mode == 1) {
                                // remover/re-putter
                                secretManager.remove("key");
                                secretManager.put("key", secretText.toCharArray());
                            }
                            else {
                                // use/useAndClear paths also copy stored arrays
                                secretManager.use("key", new LxSecretStoreInt.SecretAction() {
                                    @Override
                                    public void execute(char[] secret) {
                                        // no-op consumer
                                    }
                                });
                                secretManager.useAndClear("key", new LxSecretStoreInt.SecretAction() {
                                    @Override
                                    public void execute(char[] secret) {
                                        // no-op consumer
                                    }
                                });
                                secretManager.put("key", secretText.toCharArray());
                            }
                        }
                    }
                    catch (Throwable e) {
                        failure.compareAndSet(null, e);
                    }
                }
            });
            threads[t].start();
        }

        for (int t = 0; t < threadCount; t++)
            threads[t].join(60000);

        for (int t = 0; t < threadCount; t++)
            assertFalse(threads[t].isAlive(), "Stress thread did not finish in time.");

        if (failure.get() != null)
            throw new AssertionError("Concurrent secret access failed.", failure.get());
    }

    @Test
    public void testRegistryStoreDeniesAccessWithoutOwnerCredential() {
        // reg-2 (audit F30): the SECRET_STORE carries an
        // OwnerCredentialSecurityPolicyModule — every entry point on the
        // store reference obtained through getRegistryStore() (the same
        // instance the registry manager hands out under
        // "core-secret-registry") is policy-gated, so a caller WITHOUT
        // the owner credential observes only denial shapes even though
        // the store holds live char[] secret material
        SecretManagerModule secretManager = new SecretManagerModule();
        assertTrue(secretManager.put("key", "secret".toCharArray()).getSuccess());

        RegistryModule store = secretManager.getRegistryStore();

        // null credential: reads return the absent-entry shapes
        assertNull(store.get("key"));
        assertFalse(store.exists("key"));
        assertTrue(store.getRegisteredKeys().isEmpty());
        assertTrue(store.getEntries().isEmpty());

        // mutations, lock transitions and the batch/wipe escapes are
        // denied with SECURITY (reg-2 review B1)
        assertFalse(store.register("intruder", "other", "x".toCharArray()).getSuccess());
        assertFalse(store.remove("key").getSuccess());
        assertFalse(store.requestLock().getSuccess());
        assertFalse(store.requestUnlock().getSuccess());

        io.github.dp3510.core.registry.RegistryMutationBatch wipe = new io.github.dp3510.core.registry.RegistryMutationBatch();
        wipe.addKeyedRemove("key");
        store.applySeedBatch(wipe);
        store.applySeedBatch(wipe, new Object());
        store.clearForTests();
        store.clearForTests(new Object());
        assertNotNull(store.get("key", secretManager.storeAccessCredential()), "Denied seed/clear calls must leave the store untouched.");

        // the owner credential keeps the same escapes working for the
        // module's own discipline — exercised here, then the store is
        // re-seeded through the module surface
        store.clearForTests(secretManager.storeAccessCredential());
        assertTrue(store.getRegisteredKeys(secretManager.storeAccessCredential()).isEmpty());
        assertTrue(secretManager.put("key", "secret".toCharArray()).getSuccess());

        // a foreign credential is denied identically — identity match only
        assertNull(store.get("key", new Object()));
        assertFalse(store.exists("key", new Object()));

        // the owner credential keeps every store flow working — this is
        // the same reference the module itself uses internally
        assertNotNull(store.get("key", secretManager.storeAccessCredential()));
        assertTrue(store.exists("key", secretManager.storeAccessCredential()));
        assertFalse(store.getRegisteredKeys(secretManager.storeAccessCredential()).isEmpty());
        assertTrue(store.requestLock(secretManager.storeAccessCredential()).getSuccess());
        assertTrue(store.requestUnlock(secretManager.storeAccessCredential()).getSuccess());

        // and the module surface is unaffected by the store gate
        assertEquals('s', secretManager.get("key").getData()[0]);
    }

    // lifecycle-hardening c-07 — LxSecretStoreInt.openHandle: the handle is
    // an independent copy (never aliases the stored array), carries the
    // key as its non-secret id, and destroy() invalidates it without
    // touching the store
    @Test
    public void testOpenHandleReturnsIndependentDestroyableCopy() {
        LxSecretStoreInt secretManager = new SecretManagerModule();
        assertTrue(secretManager.put("key", "handle-secret".toCharArray()).getSuccess());

        ProcessingResult<LxSecretHandleInt> handleResult = secretManager.openHandle("key");
        assertTrue(handleResult.getSuccess());

        LxSecretHandleInt handle = handleResult.getData();
        assertEquals("key", handle.getSecretId());
        assertEquals("handle-secret".length(), handle.length());
        assertFalse(handle.isDestroyed());

        char[] buffer = new char[handle.length()];
        assertTrue(handle.copyTo(buffer).getSuccess());
        assertEquals("handle-secret", new String(buffer));
        Arrays.fill(buffer, '\0');

        assertTrue(handle.destroy().getSuccess());
        assertTrue(handle.isDestroyed());
        assertFalse(handle.copyTo(new char[4]).getSuccess());

        // the stored secret is untouched — the handle was a copy
        assertEquals("handle-secret", new String(secretManager.get("key").getData()));
        assertTrue(secretManager.exist("key"));
    }

    @Test
    public void testOpenHandleFailsForMissingKey() {
        LxSecretStoreInt secretManager = new SecretManagerModule();

        assertFalse(secretManager.openHandle("missing").getSuccess());
    }

    // audit P2 wipe-gap regression: put() stages a defensive copy for
    // the store replace(); when the store REJECTS the mutation the
    // staged copy must be zeroed on the failure path — a store double
    // captures the exact array reference handed to replace() so the
    // test can prove the wipe. On success the store owns the array and
    // it must NOT be wiped by put() (covered by the live-array tests
    // above).
    @Test
    public void testRejectedPutWipesStagedSecretCopy() throws Exception {
        SecretManagerModule secretManager = new SecretManagerModule();
        FailingReplaceRegistryModule failingStore = new FailingReplaceRegistryModule();

        // the store is a private final field with no injection seam;
        // swap in the double reflectively (same-package test support)
        java.lang.reflect.Field storeField = SecretManagerModule.class.getDeclaredField("SECRET_STORE");
        storeField.setAccessible(true);
        storeField.set(secretManager, failingStore);

        assertFalse(secretManager.put("key", "secret".toCharArray()).getSuccess());

        char[] stagedCopy = failingStore.capturedEntry;
        assertNotNull(stagedCopy, "The store double must observe the staged secret copy.");
        assertEquals("secret".length(), stagedCopy.length);
        for (int i = 0; i < stagedCopy.length; i++)
            assertEquals('\0', stagedCopy[i]);
    }

    // store double: captures the exact char[] handed to the keyed
    // replace() overload SecretManagerModule.put() uses, then rejects
    // the mutation so the put() failure path runs. The open default
    // security policy (null at construction) permits the module's
    // get()/exists() reads the put() flow performs first.
    private static final class FailingReplaceRegistryModule extends RegistryModule {
        volatile char[] capturedEntry;

        FailingReplaceRegistryModule() {
            super("secret-manager-failing-store", false);
        }

        @Override
        public ProcessingResult<Boolean> replace(
            String owner,
            String key,
            Object entry,
            Object authorization
        ) {
            this.capturedEntry = (char[]) entry;
            return ProcessingResult.error(LogStatus.ERROR, "Test store rejected the replace.");
        }
    }
}
