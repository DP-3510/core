package io.github.dp3510.core.secrets;
// java
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
// mvn
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.lifecycle.LxTeardownInt;
import io.github.dp3510.core.interfaces.lifecycle.TeardownOwnership;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

// lifecycle-hardening b-03 — SecretManagerModule.stop() coverage:
// in-place char[] wipe for EVERY stored entry, idempotent re-entry,
// never-registered store no-op, post-stop fail-closed entry points,
// and the SECRET_LOCK serialization guarantee against a racing use().
public class SecretManagerModuleStopTest {

    @Test
    public void testStopWipesEveryStoredSecretInPlace() {
        SecretManagerModule secretManager = new SecretManagerModule();
        assertTrue(secretManager.put("alpha", "first-secret".toCharArray()).getSuccess());
        assertTrue(secretManager.put("beta", "second-secret".toCharArray()).getSuccess());

        ProcessingResult<Boolean> stopResult = secretManager.stop();
        assertTrue(stopResult.getSuccess());

        // every stored array is zeroed IN PLACE — verified through the
        // credential-carrying store read which returns the LIVE array
        for (String key : new String[] {"alpha", "beta"}) {
            char[] stored = (char[]) secretManager.getRegistryStore().get(key, secretManager.storeAccessCredential());
            assertNotNull(stored, "Wiped entries remain as tombstones, never removed.");
            for (int i = 0; i < stored.length; i++)
                assertEquals('\0', stored[i], "Stored secret [" + key + "] must be fully zeroed at index [" + i + "].");
        }
    }

    @Test
    public void testStopIsIdempotent() {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        assertTrue(secretManager.stop().getSuccess());
        assertTrue(secretManager.stop().getSuccess());
        assertTrue(secretManager.stop().getSuccess());
    }

    @Test
    public void testStopOnNeverUsedStoreIsSuccessNoOp() {
        SecretManagerModule secretManager = new SecretManagerModule();

        // never registered, never populated — stop() must not attempt
        // the registerConsumerRegistryStore mutation and must succeed
        ProcessingResult<Boolean> stopResult = secretManager.stop();
        assertTrue(stopResult.getSuccess());
    }

    @Test
    public void testPostStopEntryPointsFailClosed() {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());
        secretManager.stop();

        // mutating/accessing methods return error results
        assertFalse(secretManager.put("other", "x".toCharArray()).getSuccess());
        assertFalse(secretManager.get("key").getSuccess());
        // remove() is a no-op SUCCESS post-stop — never throws, never mutates
        assertTrue(secretManager.remove("key").getSuccess());
        assertFalse(secretManager.exist("key"));
        assertTrue(secretManager.keySet().isEmpty());

        // clear() is a no-op success — never throws, never mutates
        secretManager.clear();

        // the void use-family no-ops quietly: the action must NEVER
        // observe the zeroed array
        final AtomicBoolean actionRan = new AtomicBoolean(false);
        secretManager.use("key", new LxSecretStoreInt.SecretAction() {
            @Override
            public void execute(char[] secret) {
                actionRan.set(true);
            }
        });
        secretManager.useAndClear("key", new LxSecretStoreInt.SecretAction() {
            @Override
            public void execute(char[] secret) {
                actionRan.set(true);
            }
        });
        assertFalse(actionRan.get(), "Post-stop use()/useAndClear() must not invoke the action.");
    }

    @Test
    public void testStopRacingUseNeverEscapesPartialWipe() throws Exception {
        // SECRET_LOCK serializes use()'s copy-then-zero against stop()'s
        // in-place wipe: a racing use either completes its copy BEFORE
        // the wipe (legitimately in-flight) or observes the zeroed array
        // AFTER (fail-closed). The action must never see a PARTIALLY
        // zeroed copy — the copy is atomic under the same monitor.
        final SecretManagerModule secretManager = new SecretManagerModule();
        final String secretValue = "racing-secret-value";
        secretManager.put("key", secretValue.toCharArray());

        final CountDownLatch useEntered = new CountDownLatch(1);
        final CountDownLatch useMayFinish = new CountDownLatch(1);
        final AtomicBoolean sawPartial = new AtomicBoolean(false);
        final AtomicBoolean sawFullOrZeroed = new AtomicBoolean(false);

        Thread useThread = new Thread(new Runnable() {
            @Override
            public void run() {
                secretManager.use("key", new LxSecretStoreInt.SecretAction() {
                    @Override
                    public void execute(char[] secret) {
                        useEntered.countDown();
                        try {
                            useMayFinish.await(5, TimeUnit.SECONDS);
                        }
                        catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }

                        // the copy is taken under SECRET_LOCK before the
                        // action runs — it is either fully intact or
                        // fully zeroed, never a mix
                        boolean allZero = true;
                        boolean allOriginal = secret.length == secretValue.length();
                        for (int i = 0; i < secret.length; i++) {
                            if (secret[i] != '\0')
                                allZero = false;
                            if (secret[i] != secretValue.charAt(i))
                                allOriginal = false;
                        }

                        if (allZero || allOriginal)
                            sawFullOrZeroed.set(true);
                        else
                            sawPartial.set(true);
                    }
                });
            }
        });
        useThread.start();

        assertTrue(useEntered.await(5, TimeUnit.SECONDS), "The racing use() must reach its action.");

        // stop() now races the in-flight use: whichever side wins
        // SECRET_LOCK first decides the outcome — both are legal
        Thread stopThread = new Thread(new Runnable() {
            @Override
            public void run() {
                secretManager.stop();
            }
        });
        stopThread.start();
        useMayFinish.countDown();

        useThread.join(5000);
        stopThread.join(5000);

        assertFalse(sawPartial.get(), "A racing use() must never observe a partially zeroed secret copy.");
        assertTrue(sawFullOrZeroed.get(), "The racing use() must observe either the intact or the fully zeroed copy.");
        assertTrue(secretManager.stop().getSuccess(), "stop() stays idempotent after the race.");
    }

    @Test
    public void testTeardownContractSurface() {
        SecretManagerModule secretManager = new SecretManagerModule();

        assertTrue(secretManager instanceof LxTeardownInt);
        assertEquals(TeardownOwnership.CORE_INFRA, ((LxTeardownInt) secretManager).teardownOwnership());
        // adjacent to TokenManagerModule (-10): both secret authorities
        // stop together early in CORE_INFRA
        assertEquals(-10, ((LxTeardownInt) secretManager).teardownOrder());
    }
}
