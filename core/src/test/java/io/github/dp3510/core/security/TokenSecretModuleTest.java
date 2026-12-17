package io.github.dp3510.core.security;
// java
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;

import static org.junit.jupiter.api.Assertions.*;

// AUD-002 TOK-01: the token secret holder must keep the proof material
// exclusively as char[] — defensive copy in, private zeroed copy out,
// terminal idempotent wipe — and the static helpers must generate and
// compare without ever creating a String representation
public class TokenSecretModuleTest {

    @Test
    public void testConstructorCopiesInputDefensively() {
        char[] source = new char[] { 's', 'e', 'c', 'r', 'e', 't' };
        TokenSecretModule secretModule = new TokenSecretModule(source);

        // mutating the caller's array after construction must not leak
        // into the stored secret
        Arrays.fill(source, 'x');

        final char[][] observed = new char[1][];
        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] secret) {
                observed[0] = Arrays.copyOf(secret, secret.length);
            }
        });

        assertArrayEquals(new char[] { 's', 'e', 'c', 'r', 'e', 't' }, observed[0]);
    }

    @Test
    public void testUseSecretCopyIsPrivateAndZeroed() {
        TokenSecretModule secretModule = new TokenSecretModule(new char[] { 'a', 'b', 'c' });
        final char[][] retained = new char[1][];

        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] secret) {
                // mutating the private copy must not corrupt the stored
                // secret — verified by the follow-up read below; the
                // array reference itself is retained ONLY to prove the
                // finally-wipe (test-side violation of the no-retain
                // contract, by design)
                retained[0] = secret;
                Arrays.fill(secret, 'z');
            }
        });

        assertNotNull(retained[0]);
        assertArrayEquals(new char[] { '\0', '\0', '\0' }, retained[0], "The useSecret copy must be zeroed after the action returns.");

        final char[] reread = new char[3];
        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] secret) {
                System.arraycopy(secret, 0, reread, 0, secret.length);
            }
        });

        assertArrayEquals(new char[] { 'a', 'b', 'c' }, reread, "Mutating the private copy must not affect the stored secret.");
    }

    @Test
    public void testUseSecretZeroesCopyEvenWhenActionThrows() {
        TokenSecretModule secretModule = new TokenSecretModule(new char[] { 'x', 'y', 'z' });
        final char[][] retained = new char[1][];

        // useSecret reports through ProcessingResult and never propagates
        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] secret) {
                retained[0] = secret;
                throw new RuntimeException("action failure");
            }
        });

        assertNotNull(retained[0]);
        assertArrayEquals(new char[] { '\0', '\0', '\0' }, retained[0], "The useSecret copy must be zeroed in finally even when the action throws.");
    }

    @Test
    public void testClearIsIdempotentAndBlocksFurtherUse() {
        TokenSecretModule secretModule = new TokenSecretModule(new char[] { '1', '2', '3' });
        assertFalse(secretModule.isCleared());

        secretModule.clear();
        assertTrue(secretModule.isCleared());

        // second clear is a no-op success
        secretModule.clear();
        assertTrue(secretModule.isCleared());

        final boolean[] actionRan = new boolean[1];
        secretModule.useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(char[] secret) {
                actionRan[0] = true;
            }
        });

        assertFalse(actionRan[0], "useSecret must be a no-op once the secret is cleared.");
    }

    @Test
    public void testNullSecretConstructsClearedHolder() {
        TokenSecretModule secretModule = new TokenSecretModule(null);
        assertTrue(secretModule.isCleared());
    }

    @Test
    public void testConstantTimeEquals() {
        assertTrue(TokenSecretModule.constantTimeEquals(new char[] { 'a', 'b' }, new char[] { 'a', 'b' }));
        assertFalse(TokenSecretModule.constantTimeEquals(new char[] { 'a', 'b' }, new char[] { 'a', 'c' }));
        assertFalse(TokenSecretModule.constantTimeEquals(new char[] { 'a', 'b' }, new char[] { 'a', 'b', 'c' }));
        assertFalse(TokenSecretModule.constantTimeEquals(new char[] { 'a', 'b', 'c' }, new char[] { 'a', 'b' }));
        assertTrue(TokenSecretModule.constantTimeEquals(null, null));
        assertFalse(TokenSecretModule.constantTimeEquals(new char[] { 'a' }, null));
        assertFalse(TokenSecretModule.constantTimeEquals(null, new char[] { 'a' }));
    }

    @Test
    public void testGenerateProducesRequestedLengthCharArray() {
        char[] secret = TokenSecretModule.generate(48);
        assertNotNull(secret);
        assertEquals(48, secret.length);

        char[] defaulted = TokenSecretModule.generate(0);
        assertEquals(32, defaulted.length, "A non-positive length must fall back to the 32-char default.");

        // alphabet membership: generated chars come from the declared
        // alphabet, never from a String-built secret
        for (int i = 0; i < secret.length; i++)
            assertTrue(Character.isLetterOrDigit(secret[i]), "Generated secret chars must be alphanumeric.");
    }

    @Test
    public void testNoStringFieldHoldsSecretMaterial() throws Exception {
        // reflection scan: TokenSecretModule must not declare any String
        // field that could retain secret material (the alphabet is a
        // static char[] constant, not secret data)
        for (Field field : TokenSecretModule.class.getDeclaredFields()) {
            assertNotEquals(String.class, field.getType(),
                "TokenSecretModule must not declare String field [" + field.getName() + "] — secrets are char[] only.");
            if (field.getType() == char[].class && !Modifier.isStatic(field.getModifiers()))
                assertEquals("SECRET", field.getName(), "The only instance char[] field must be the secret holder.");
        }
    }

    @Test
    public void testTokenModuleAndRecordHoldNoStringSecret() throws Exception {
        // TOK-05 preamble: across the value objects, no field whose name
        // marks it as secret material may be String-typed — ids, owners
        // and type ids are legitimately String, proof material is not
        for (Class<?> type : new Class<?>[] { TokenSecretModule.class, TokenModule.class, TokenRecordModule.class }) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().toUpperCase().contains("SECRET"))
                    assertNotEquals(String.class, field.getType(),
                        type.getSimpleName() + " must not declare String field [" + field.getName() + "] for secret material.");
            }
        }
    }
}
