package io.github.dp3510.core.secrets;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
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
    public void testPutZeroesReplacedSecret() throws Exception {
        SecretManagerModule secretManager = new SecretManagerModule();
        secretManager.put("key", "secret".toCharArray());

        Field secretsField = SecretManagerModule.class.getDeclaredField("SECRETS");
        secretsField.setAccessible(true);
        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, char[]> secrets =
            (ConcurrentHashMap<String, char[]>) secretsField.get(secretManager);

        char[] replacedSecret = secrets.get("key");
        assertNotNull(replacedSecret);

        assertTrue(secretManager.put("key", "rotated".toCharArray()).getSuccess());

        for (int i = 0; i < replacedSecret.length; i++)
            assertEquals('\0', replacedSecret[i]);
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
}
