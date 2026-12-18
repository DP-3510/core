package io.github.dp3510.core.security;
// java
import java.util.Collections;
// mvn
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.SecurityModule;
// own
import io.github.dp3510.core.interfaces.security.LxTokenInt;
import io.github.dp3510.core.interfaces.security.LxTokenScopeInt;
import io.github.dp3510.core.interfaces.security.LxTokenSecretInt;
import io.github.dp3510.core.interfaces.security.LxTokenTypeInt;
import io.github.dp3510.core.interfaces.security.SecurityOperationKind;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// security-module env wiring: the SECURITY_* knobs must reach the token
// infrastructure through the latched SecurityModule while an absent
// module reproduces the previous hardcoded defaults exactly
public class SecurityModuleWiringTest {

    @BeforeEach
    public void setUp() {
        ModuleManager.resetForTests();
    }

    @AfterEach
    public void tearDown() {
        ModuleManager.resetForTests();
    }

    @Test
    public void testAbsentModuleKeepsBuiltInDefaults() {
        assertNull(ModuleManager.getModule(SecurityModule.class));
        assertEquals(32, TokenSecretModule.resolveDefaultSecretLengthChars());
        assertEquals(16, TokenManagerModule.resolveTokenIdGenerationAttempts());
    }

    @Test
    public void testConfiguredModuleIsHonoredByResolvers() {
        assertTrue(ModuleManager.addModule(SecurityModule.class, new SecurityModule(48, 32)));

        assertEquals(48, TokenSecretModule.resolveDefaultSecretLengthChars());
        assertEquals(32, TokenManagerModule.resolveTokenIdGenerationAttempts());
    }

    @Test
    public void testIssuedTokenSecretHonorsConfiguredDefaultLength() {
        assertTrue(ModuleManager.addModule(SecurityModule.class, new SecurityModule(48, 16)));

        TokenManagerModule manager = new TokenManagerModule();
        // secretLengthChars = 0 delegates to the manager default, exactly
        // like the registry-unlock token type does
        manager.registerTokenType(new WiringTokenType("wiring-type", 0));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("wiring-type", "owner-a", scope);

        assertTrue(issueResult.getSuccess());
        assertNotNull(issueResult.getData());

        final int[] observedLength = new int[1];
        issueResult.getData().getSecret().useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(
                char[] secret
            ) {
                observedLength[0] = secret.length;
            }
        });

        assertEquals(48, observedLength[0], "The issued token secret must use SECURITY_TOKEN_SECRET_LENGTH_CHARS when the type delegates to the manager default.");
    }

    @Test
    public void testIssuedTokenSecretKeepsBuiltInDefaultWithoutModule() {
        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new WiringTokenType("wiring-type", 0));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("wiring-type", "owner-a", scope);

        assertTrue(issueResult.getSuccess());
        assertNotNull(issueResult.getData());

        final int[] observedLength = new int[1];
        issueResult.getData().getSecret().useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(
                char[] secret
            ) {
                observedLength[0] = secret.length;
            }
        });

        assertEquals(32, observedLength[0], "Without the security module the manager-default secret length must stay 32.");
    }

    @Test
    public void testTypeDeclaredSecretLengthStillWinsOverConfig() {
        assertTrue(ModuleManager.addModule(SecurityModule.class, new SecurityModule(48, 16)));

        TokenManagerModule manager = new TokenManagerModule();
        manager.registerTokenType(new WiringTokenType("wiring-type", 12));

        TokenScopeModule scope = new TokenScopeModule("target-a", Collections.singleton(SecurityOperationKind.READ));
        ProcessingResult<LxTokenInt> issueResult = manager.issueToken("wiring-type", "owner-a", scope);

        assertTrue(issueResult.getSuccess());

        final int[] observedLength = new int[1];
        issueResult.getData().getSecret().useSecret(new LxTokenSecretInt.TokenSecretAction() {
            @Override
            public void execute(
                char[] secret
            ) {
                observedLength[0] = secret.length;
            }
        });

        assertEquals(12, observedLength[0], "An explicit type-declared secret length must not be overridden by the module default.");
    }

    // INTERNAL TYPES
    // minimal issuable token type whose secret length is configurable so
    // the manager-default delegation path (0) and the explicit path can
    // both be exercised
    private static class WiringTokenType implements LxTokenTypeInt {

        private final String TYPE_ID;
        private final int SECRET_LENGTH_CHARS;

        public WiringTokenType(
            String typeId,
            int secretLengthChars
        ) {
            this.TYPE_ID = typeId;
            this.SECRET_LENGTH_CHARS = secretLengthChars;
        }

        @Override
        public String getTypeId() { return this.TYPE_ID; }

        @Override
        public int getMaxActiveTokens() { return 0; }

        @Override
        public int getSecretLengthChars() { return this.SECRET_LENGTH_CHARS; }

        @Override
        public Long getDefaultTtlMicros() { return null; }

        @Override
        public boolean isSingleUse() { return false; }

        @Override
        public ProcessingResult<Boolean> validateScope(
            LxTokenScopeInt scope
        ) {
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
