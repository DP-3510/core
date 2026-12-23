package io.github.dp3510.core.tools.security;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

// lifecycle-hardening c-07 — LxSecretHandleInt/SecretHandleModule coverage:
// defensive-copy semantics, copyTo contract (sizing, destroyed, null),
// idempotent destroy, and the copy-vs-destroy race linearization.
public class SecretHandleModuleTest {

    @Test
    public void testCopyToReturnsSecretMaterial() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "handle-value".toCharArray());

        assertEquals("test-secret", handle.getSecretId());
        assertEquals(12, handle.length());
        assertFalse(handle.isDestroyed());

        char[] target = new char[handle.length()];
        assertTrue(handle.copyTo(target).getSuccess());
        assertEquals("handle-value", new String(target));
    }

    @Test
    public void testConstructorCopiesDefensively() {
        char[] source = "original".toCharArray();
        SecretHandleModule handle = new SecretHandleModule("test-secret", source);

        // mutating the source after construction must not alter the handle
        Arrays.fill(source, 'X');

        char[] target = new char[handle.length()];
        assertTrue(handle.copyTo(target).getSuccess());
        assertEquals("original", new String(target));
    }

    @Test
    public void testCopyToDoesNotAliasHandleMaterial() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "value".toCharArray());

        char[] first = new char[handle.length()];
        char[] second = new char[handle.length()];
        assertTrue(handle.copyTo(first).getSuccess());
        assertTrue(handle.copyTo(second).getSuccess());

        // mutating one copied buffer must not corrupt the next copy
        Arrays.fill(first, 'X');
        assertTrue(handle.copyTo(second).getSuccess());
        assertEquals("value", new String(second));
    }

    @Test
    public void testCopyToAcceptsLargerTarget() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "abc".toCharArray());

        char[] target = new char[10];
        Arrays.fill(target, 'Z');
        assertTrue(handle.copyTo(target).getSuccess());

        // only the first length() chars are written; the tail is untouched
        assertEquals("abc", new String(target, 0, 3));
        assertEquals('Z', target[9]);
    }

    @Test
    public void testCopyToRejectsTooSmallTarget() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "abcdef".toCharArray());

        assertFalse(handle.copyTo(new char[5]).getSuccess());
        // the failed copy must not have written anything
        char[] target = new char[5];
        assertFalse(handle.copyTo(target).getSuccess());
        for (char c : target)
            assertEquals('\0', c);
    }

    @Test
    public void testCopyToRejectsNullTarget() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "value".toCharArray());

        assertFalse(handle.copyTo(null).getSuccess());
    }

    @Test
    public void testDestroyIsIdempotentAndInvalidates() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", "value".toCharArray());

        assertTrue(handle.destroy().getSuccess());
        assertTrue(handle.isDestroyed());
        assertEquals(0, handle.length());

        // second destroy is a quiet success — never re-wipes, never fails
        assertTrue(handle.destroy().getSuccess());
        assertTrue(handle.isDestroyed());

        // every material access fails closed after destroy
        assertFalse(handle.copyTo(new char[5]).getSuccess());
        // the non-secret id stays readable for diagnostics
        assertEquals("test-secret", handle.getSecretId());
    }

    @Test
    public void testNullSecretProducesDestroyedHandle() {
        SecretHandleModule handle = new SecretHandleModule("test-secret", null);

        assertTrue(handle.isDestroyed());
        assertEquals(0, handle.length());
        assertFalse(handle.copyTo(new char[1]).getSuccess());
        assertTrue(handle.destroy().getSuccess());
    }

    @Test
    public void testDestroyRacingCopyToNeverExposesPartialMaterial() throws Exception {
        // the instance monitor linearizes copyTo against destroy: a
        // racing copy either completes BEFORE the wipe (intact copy —
        // the caller owns it) or observes DESTROYED after it (rejected).
        // It must never observe a partially zeroed array.
        final SecretHandleModule handle = new SecretHandleModule("test-secret", "racing-secret".toCharArray());
        final String secretValue = "racing-secret";

        final CountDownLatch copyEntered = new CountDownLatch(1);
        final CountDownLatch copyMayFinish = new CountDownLatch(1);
        final AtomicBoolean sawPartial = new AtomicBoolean(false);
        final AtomicBoolean sawFullOrRejected = new AtomicBoolean(false);

        Thread copyThread = new Thread(new Runnable() {
            @Override
            public void run() {
                char[] target = new char[secretValue.length()];
                // block inside copyTo is not possible from outside, so
                // race at the call level: enter, wait, then evaluate the
                // result against the post-race state
                copyEntered.countDown();
                try {
                    copyMayFinish.await(5, TimeUnit.SECONDS);
                }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }

                boolean copied = handle.copyTo(target).getSuccess();
                if (!copied) {
                    sawFullOrRejected.set(true);
                    return;
                }

                boolean allZero = true;
                boolean allOriginal = true;
                for (int i = 0; i < target.length; i++) {
                    if (target[i] != '\0')
                        allZero = false;
                    if (target[i] != secretValue.charAt(i))
                        allOriginal = false;
                }

                if (allOriginal)
                    sawFullOrRejected.set(true);
                else if (!allZero)
                    sawPartial.set(true);
                // allZero cannot happen: copyTo copies exactly the live
                // length and a destroyed handle rejects instead
            }
        });
        copyThread.start();

        assertTrue(copyEntered.await(5, TimeUnit.SECONDS));

        Thread destroyThread = new Thread(new Runnable() {
            @Override
            public void run() {
                handle.destroy();
            }
        });
        destroyThread.start();
        copyMayFinish.countDown();

        copyThread.join(5000);
        destroyThread.join(5000);

        assertFalse(sawPartial.get(), "A racing copyTo must never observe partially wiped material.");
        assertTrue(sawFullOrRejected.get(), "The racing copyTo must observe either the intact copy or a rejection.");
        assertTrue(handle.isDestroyed(), "destroy() completes the race.");
    }

    @Test
    public void testHandleTypedContract() {
        LxSecretHandleInt handle = new SecretHandleModule("contract-id", "v".toCharArray());

        assertEquals("contract-id", handle.getSecretId());
        assertEquals(1, handle.length());
        char[] target = new char[1];
        assertTrue(handle.copyTo(target).getSuccess());
        assertEquals('v', target[0]);
        assertTrue(handle.destroy().getSuccess());
        assertTrue(handle.isDestroyed());
    }
}
