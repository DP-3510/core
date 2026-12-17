package io.github.dp3510.core.security;
// java
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
// mvn
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.interfaces.security.SecurityTokenState;

import static org.junit.jupiter.api.Assertions.*;

// AUD-SEC-003 / D-TSM-04: the record VERSION epoch starts at 0, stays
// stable across plain reads, and increments inside setState on EVERY
// stored-record lifecycle transition (revoke / expire / single-use
// consume) so the two-phase validator can detect interleaved mutations
// with a cheap recheck. setState is the sole writer of STATE.
public class TokenRecordVersionTest {

    private TokenRecordModule newActiveRecord() {
        Set<SecurityOperationKind> operations = new HashSet<>(Arrays.asList(SecurityOperationKind.UNLOCK));
        TokenScopeModule scope = new TokenScopeModule("target-a", operations);
        return new TokenRecordModule(
            "token-1",
            "type-a",
            "owner-a",
            SecurityTokenState.ACTIVE,
            1000L,
            null,
            scope,
            new char[] { 's', 'e', 'c', 'r', 'e', 't' }
        );
    }

    @Test
    public void testVersionStartsAtZeroAndStaysStableAcrossReads() {
        TokenRecordModule record = newActiveRecord();

        assertEquals(0, record.getVersion());
        for (int i = 0; i < 10; i++) {
            assertEquals(SecurityTokenState.ACTIVE, record.getState());
            assertEquals(0, record.getVersion());
        }
    }

    @Test
    public void testVersionIncrementsOnEveryLifecycleTransition() {
        TokenRecordModule record = newActiveRecord();

        // revoke transition: ACTIVE -> REVOKED
        record.setState(SecurityTokenState.REVOKED);
        record.wipeSecret();
        assertEquals(SecurityTokenState.REVOKED, record.getState());
        assertEquals(1, record.getVersion());

        // expire transition on a fresh record: ACTIVE -> EXPIRED
        TokenRecordModule expiring = newActiveRecord();
        expiring.setState(SecurityTokenState.EXPIRED);
        expiring.wipeSecret();
        assertEquals(SecurityTokenState.EXPIRED, expiring.getState());
        assertEquals(1, expiring.getVersion());

        // consume transition: single-use consume is ACTIVE -> REVOKED
        TokenRecordModule consuming = newActiveRecord();
        consuming.setState(SecurityTokenState.REVOKED);
        consuming.wipeSecret();
        assertEquals(SecurityTokenState.REVOKED, consuming.getState());
        assertEquals(1, consuming.getVersion());
    }

    @Test
    public void testVersionIsMonotonicAcrossSequentialTransitions() {
        TokenRecordModule record = newActiveRecord();

        record.setState(SecurityTokenState.EXPIRED);
        record.wipeSecret();
        assertEquals(1, record.getVersion());

        record.setState(SecurityTokenState.REVOKED);
        record.wipeSecret();
        assertEquals(2, record.getVersion());

        // state and version stay coherent after every transition
        assertEquals(SecurityTokenState.REVOKED, record.getState());
        assertEquals(2, record.getVersion());
    }

    @Test
    public void testSecretWipeAndPlainAccessorsDoNotBumpVersion() {
        TokenRecordModule record = newActiveRecord();

        // wipeSecret is terminal secret hygiene, not a state transition:
        // the epoch only moves inside setState
        record.wipeSecret();
        assertEquals(0, record.getVersion());
        assertEquals(SecurityTokenState.ACTIVE, record.getState());

        // getter-like accessors never mutate the epoch
        record.getTokenId();
        record.getTokenTypeId();
        record.getOwner();
        record.getScope();
        record.getIssuedAtMicros();
        record.getExpiresAtMicros();
        record.copySecret();
        assertEquals(0, record.getVersion());
    }
}
