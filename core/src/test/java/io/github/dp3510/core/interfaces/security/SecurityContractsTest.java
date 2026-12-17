package io.github.dp3510.core.interfaces.security;
// java
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
// mvn
import org.junit.jupiter.api.Test;
// core
// sdk
// own
import static org.junit.jupiter.api.Assertions.*;

/**
 * Contract-shape tests for the security/token SPI: pins the enum
 * values, the {@link LxTokenSecretInt.TokenSecretAction} signature, and
 * the method sets of the {@code Lx*Int} contracts so later
 * implementation steps cannot silently drift from the approved design.
 */
public class SecurityContractsTest {

    @Test
    public void testModuleProtectionStateValues() {
        assertArrayEquals(
            new ModuleProtectionState[] { ModuleProtectionState.UNPROTECTED, ModuleProtectionState.LOCKED, ModuleProtectionState.UNLOCKED },
            ModuleProtectionState.values()
        );
    }

    @Test
    public void testSecurityOperationKindValues() {
        assertArrayEquals(
            new SecurityOperationKind[] { SecurityOperationKind.READ, SecurityOperationKind.WRITE, SecurityOperationKind.LOCK, SecurityOperationKind.UNLOCK, SecurityOperationKind.PROTECT, SecurityOperationKind.UNPROTECT },
            SecurityOperationKind.values()
        );
    }

    @Test
    public void testSecurityTokenStateValues() {
        assertArrayEquals(
            new SecurityTokenState[] { SecurityTokenState.ACTIVE, SecurityTokenState.REVOKED, SecurityTokenState.EXPIRED },
            SecurityTokenState.values()
        );
    }

    @Test
    public void testTokenSecretActionSignature() throws NoSuchMethodException {
        Method execute = LxTokenSecretInt.TokenSecretAction.class.getMethod("execute", char[].class);
        assertEquals(void.class, execute.getReturnType());
        assertEquals(1, execute.getParameterCount());
        assertEquals(char[].class, execute.getParameterTypes()[0]);
    }

    @Test
    public void testLxModuleSecIntMethodSet() {
        assertEquals(
            new HashSet<>(Arrays.asList(
                "getSecurityId",
                "getProtectionState",
                "getSecurityPolicy",
                "requestLock",
                "requestUnlock",
                "requestProtect",
                "requestUnprotect",
                "checkPermission"
            )),
            methodNames(LxModuleSecInt.class)
        );
    }

    @Test
    public void testLxTokenIntHasNoStringSecret() {
        Set<String> names = methodNames(LxTokenInt.class);
        for (String name : names) {
            assertFalse(name.toLowerCase().contains("secret") && name.startsWith("get") && !name.equals("getSecret"),
                "LxTokenInt must not expose a String secret accessor: " + name);
        }
        assertTrue(names.contains("getSecret"));
    }

    @Test
    public void testContractsAreInterfaces() {
        assertTrue(LxSecurityPolicyInt.class.isInterface());
        assertTrue(LxModuleSecInt.class.isInterface());
        assertTrue(LxTokenScopeInt.class.isInterface());
        assertTrue(LxTokenSecretInt.class.isInterface());
        assertTrue(LxTokenInt.class.isInterface());
        assertTrue(LxTokenTypeInt.class.isInterface());
        assertTrue(LxTokenManagerInt.class.isInterface());
    }

    private Set<String> methodNames(Class<?> type) {
        Set<String> names = new HashSet<>();
        for (Method method : type.getDeclaredMethods()) {
            names.add(method.getName());
        }
        return names;
    }
}
