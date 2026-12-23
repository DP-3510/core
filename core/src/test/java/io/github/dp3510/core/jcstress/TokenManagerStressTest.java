package io.github.dp3510.core.jcstress;
// java
import java.util.Collections;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.security.TokenManagerModule;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// AUD-002 TOK-05: JCStress coverage for TokenManagerModule's two
// highest-value race surfaces under TOKEN_LOCK — D-SEC-5/D-SEC-6:
//   1. issue-at-limit: the active-count check and the record insert
//      are one atomic section, so with limit 1 and two concurrent
//      issuances EXACTLY ONE may win — both succeeding is an
//      over-issue, both failing leaves a slot unclaimed
//   2. revoke-vs-validate: revocation and validation serialize on
//      the same monitor, so with a SINGLE-USE token exactly one of
//      {validate, revoke} may succeed — validate consumes
//      (ACTIVE->REVOKED + secret wipe) inside its lock hold, so a
//      validate success forces the revoke to observe REVOKED and a
//      revoke success forces the validate to observe REVOKED; both
//      succeeding or both failing is a linearization violation
// verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2.. = raw
// actor outcomes and diagnostics
public class TokenManagerStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Exactly one of the two concurrent issuances won the single active slot and the store reports one ACTIVE token.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Issue-at-limit violated: both or neither issuance succeeded, or the active count disagrees with the limit.")
    @State
    public static class IssueAtLimit {

        // the enclosing class's static block does NOT run for nested @State
        // classes — jcstress loads the state class directly — so the quiet
        // sink must be installed here as well or the fork floods stdout
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String TYPE_ID = "jcstress-limit-type";
        private static final String TARGET = "jcstress-target";

        private final TokenManagerModule manager = new TokenManagerModule();
        private final LxTokenScopeInt scope = new TokenScopeModule(TARGET, Collections.singleton(SecurityOperationKind.READ));

        public IssueAtLimit(

        ) {
            this.manager.registerTokenType(new StressTokenType(TYPE_ID, 1, 16, null, false));
        }

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            r.r2 = this.manager.issueToken(TYPE_ID, "owner-a", this.scope).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            r.r3 = this.manager.issueToken(TYPE_ID, "owner-b", this.scope).getSuccess() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            r.r4 = this.manager.getActiveTokenCount(TYPE_ID);

            // exactly one issuance may win the single active slot and
            // the store must agree — never an over-issue, never a
            // phantom slot
            r.r1 = r.r2 + r.r3 == 1 && r.r4 == 1 ? 0 : 1;
        }

    }

    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Revoke-vs-validate linearized: exactly one of the single-use validate and the revoke succeeded — the loser observed REVOKED.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Revoke-vs-validate violated: both or neither operation succeeded — the TOKEN_LOCK linearization point is broken.")
    @State
    public static class RevokeVersusValidate {

        // see IssueAtLimit — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String TYPE_ID = "jcstress-race-type";
        private static final String TARGET = "jcstress-target";

        private final TokenManagerModule manager = new TokenManagerModule();
        private final LxTokenScopeInt scope = new TokenScopeModule(TARGET, Collections.singleton(SecurityOperationKind.READ));
        private final LxTokenInt token;

        public RevokeVersusValidate(

        ) {
            this.manager.registerTokenType(new StressTokenType(TYPE_ID, 4, 16, null, true));

            ProcessingResult<LxTokenInt> issueResult = this.manager.issueToken(TYPE_ID, "owner-a", this.scope);

            if (!issueResult.getSuccess() || issueResult.getData() == null)
                throw new IllegalStateException("jcstress token pre-issue failed: " + issueResult.getMessage());

            this.token = issueResult.getData();
        }

        @Actor
        public void actor1(
            IIII_Result r
        ) {
            // single-use validate: a success consumes the token
            // (ACTIVE->REVOKED + secret wipe) inside the same
            // TOKEN_LOCK hold as the authorization check
            r.r2 = this.manager.validateToken(this.token, SecurityOperationKind.READ, TARGET).getSuccess() ? 1 : 0;
        }

        @Actor
        public void actor2(
            IIII_Result r
        ) {
            r.r3 = this.manager.revokeToken(this.token.getTokenId(), "owner-a").getSuccess() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // whichever operation linearizes first flips the record
            // to REVOKED, so the loser MUST observe REVOKED and fail:
            // exactly one success is the only consistent outcome
            r.r1 = r.r2 != r.r3 ? 0 : 1;
        }

    }

    // lifecycle-hardening b-07 — stop() (b-03 shutdown secret sweep)
    // vs issueToken/validateToken. TOKEN_LOCK serializes the sweep
    // and every locked token operation, so the race must linearize
    // into exactly one of two legal outcomes:
    //   fully-before: the issuance commits ACTIVE, then the sweep
    //     wipes the record master + issued-handle copy — post-stop
    //     validateToken MUST fail closed and the handle secret MUST
    //     report cleared (no partial wipe is observable)
    //   fully-after: the issuance observes STOPPED and fails fast
    //     with "manager-stopped" — nothing is minted into a wiped
    //     store
    // A third actor validates a PRE-ISSUED token concurrently: its
    // outcome is legitimately either success (linearized before the
    // wipe) or failure (linearized after) — both are covered by the
    // same TOKEN_LOCK linearization and neither is a verdict input.
    // The arbiter runs strictly after stop() returned, so every
    // committed record is wiped by then — a surviving validatable
    // token or an uncleared handle secret is a partial-wipe violation.
    // verdict scheme: r.r1 = 0 consistent / 1 violation; r.r2 = stop
    // success, r.r3 = issue success (diagnostic), r.r4 = pre-issued
    // validate success (diagnostic — both values legal)
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Stop-vs-issue linearized cleanly: committed tokens are fully wiped (validate fails closed, handle secret cleared) and post-stop issuance fails fast.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Partial wipe or resurrection: a committed token still validates post-stop, its handle secret is not cleared, or post-stop issuance succeeded.")
    @State
    public static class StopVsIssue {

        // see IssueAtLimit — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private static final String TYPE_ID = "jcstress-stop-type";
        private static final String TARGET = "jcstress-target";

        private final TokenManagerModule manager = new TokenManagerModule();
        private final LxTokenScopeInt scope = new TokenScopeModule(TARGET, Collections.singleton(SecurityOperationKind.READ));
        private final LxTokenInt preIssued;

        private volatile LxTokenInt racedHandle;
        private volatile boolean racedIssueSucceeded;

        public StopVsIssue(

        ) {
            this.manager.registerTokenType(new StressTokenType(TYPE_ID, 8, 16, null, false));

            // committed BEFORE the race: actor3's validate linearizes
            // either before the wipe (success) or after (fail closed)
            ProcessingResult<LxTokenInt> preIssue = this.manager.issueToken(TYPE_ID, "owner-pre", this.scope);

            if (!preIssue.getSuccess() || preIssue.getData() == null)
                throw new IllegalStateException("jcstress pre-issue failed: " + preIssue.getMessage());

            this.preIssued = preIssue.getData();
        }

        @Actor
        public void actorStop(
            IIII_Result r
        ) {
            r.r2 = this.manager.stop().getSuccess() ? 1 : 0;
        }

        @Actor
        public void actorIssue(
            IIII_Result r
        ) {
            ProcessingResult<LxTokenInt> issue = this.manager.issueToken(TYPE_ID, "owner-raced", this.scope);
            this.racedIssueSucceeded = issue != null && Boolean.TRUE.equals(issue.getSuccess());
            this.racedHandle = this.racedIssueSucceeded ? issue.getData() : null;
            r.r3 = this.racedIssueSucceeded ? 1 : 0;
        }

        @Actor
        public void actorValidate(
            IIII_Result r
        ) {
            // legal either way — recorded for diagnostics only
            r.r4 = this.manager.validateToken(this.preIssued, SecurityOperationKind.READ, TARGET).getSuccess() ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            boolean consistent = true;

            // the arbiter runs after actorStop returned, so the sweep
            // has completed: every committed record is wiped. A raced
            // issuance that succeeded must be fully wiped — validation
            // fails closed AND the issued handle's defensive copy is
            // cleared; a surviving validatable token or uncleared
            // secret is a partial-wipe violation
            if (this.racedIssueSucceeded && this.racedHandle != null) {
                boolean stillValidates = this.manager.validateToken(this.racedHandle, SecurityOperationKind.READ, TARGET).getSuccess();
                boolean secretCleared = this.racedHandle.getSecret() != null && this.racedHandle.getSecret().isCleared();

                if (stillValidates || !secretCleared)
                    consistent = false;
            }

            // the pre-issued token's record is wiped too — validation
            // must now fail closed regardless of actorValidate's
            // linearization point
            if (this.manager.validateToken(this.preIssued, SecurityOperationKind.READ, TARGET).getSuccess())
                consistent = false;

            // post-stop issuance must fail fast — nothing may be minted
            // into a wiped store
            ProcessingResult<LxTokenInt> lateIssue = this.manager.issueToken(TYPE_ID, "owner-late", this.scope);

            if (lateIssue != null && Boolean.TRUE.equals(lateIssue.getSuccess()))
                consistent = false;

            r.r1 = consistent ? 0 : 1;
        }

    }

    // stress token type: same shape as the surefire test doubles —
    // configurable issuance policy, permissive scope validation and
    // usage policy
    private static class StressTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int MAX_ACTIVE_TOKENS;
        private final int SECRET_LENGTH_CHARS;
        private final Long DEFAULT_TTL_MICROS;
        private final boolean SINGLE_USE;

        public StressTokenType(
            String typeId,
            int maxActiveTokens,
            int secretLengthChars,
            Long defaultTtlMicros,
            boolean singleUse
        ) {
            this.TYPE_ID = typeId;
            this.MAX_ACTIVE_TOKENS = maxActiveTokens;
            this.SECRET_LENGTH_CHARS = secretLengthChars;
            this.DEFAULT_TTL_MICROS = defaultTtlMicros;
            this.SINGLE_USE = singleUse;
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return this.MAX_ACTIVE_TOKENS; }

        @Override
        public int getSecretLengthChars() { return this.SECRET_LENGTH_CHARS; }

        @Override
        public Long getDefaultTtlMicros() { return this.DEFAULT_TTL_MICROS; }

        @Override
        public boolean isSingleUse() { return this.SINGLE_USE; }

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
