package io.github.dp3510.core.secrets;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.LxSecretStoreInt;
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
}
