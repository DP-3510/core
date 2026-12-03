package io.github.dp3510.core.secrets;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class SecretManagerTest {

    @Test
    public void testMissingKeyReturnsNull() {
        SecretManager secretManager = new SecretManager();

        assertNull(secretManager.get("missing"));
    }

    @Test
    public void testNullKeyReturnsEmptyArray() {
        SecretManager secretManager = new SecretManager();

        assertEquals(0, secretManager.get(null).length);
    }

    @Test
    public void testPutStoresDefensiveCopy() {
        SecretManager secretManager = new SecretManager();
        char[] input = "secret".toCharArray();

        secretManager.put("key", input);
        input[0] = 'X';

        assertEquals('s', secretManager.get("key")[0]);
    }

    @Test
    public void testGetReturnsDefensiveCopy() {
        SecretManager secretManager = new SecretManager();
        secretManager.put("key", "secret".toCharArray());

        char[] firstCopy = secretManager.get("key");
        firstCopy[0] = 'X';

        assertEquals('s', secretManager.get("key")[0]);
    }

    @Test
    public void testUseDoesNotRemoveSecret() {
        SecretManager secretManager = new SecretManager();
        secretManager.put("key", "secret".toCharArray());
        final char[] firstCharacter = new char[1];

        secretManager.use("key", new SecretManager.SecretAction() {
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
        SecretManager secretManager = new SecretManager();
        secretManager.put("key", "secret".toCharArray());
        final char[] firstCharacter = new char[1];

        secretManager.useAndClear("key", new SecretManager.SecretAction() {
            @Override
            public void execute(char[] secret) {
                firstCharacter[0] = secret[0];
            }
        });

        assertEquals('s', firstCharacter[0]);
        assertFalse(secretManager.exist("key"));
        assertNull(secretManager.get("key"));
    }

    @Test
    public void testRemoveClearsSecret() {
        SecretManager secretManager = new SecretManager();
        secretManager.put("key", "secret".toCharArray());

        secretManager.remove("key");

        assertFalse(secretManager.exist("key"));
        assertNull(secretManager.get("key"));
    }
}
