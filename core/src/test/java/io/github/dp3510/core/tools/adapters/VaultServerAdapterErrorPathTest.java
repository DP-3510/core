package io.github.dp3510.core.tools.adapters;
// java
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
// own
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.fault.http.ScriptedHttpClient;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.modules.VaultModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

import static org.junit.jupiter.api.Assertions.*;

// mat-09d leg 6 — Error-path probes at the Vault secrets-fetch seam.
// VaultServerAdapterModule.fetchSecrets wraps its body in
// catch (Exception) only, and the NetworkRequestSenderModule inside it
// catches RuntimeException only — an Error from either the secret
// store or the scripted transport escapes fetchSecrets entirely instead
// of becoming a ProcessingResult (ki-16 theme). The finally block still
// wipes the secret char arrays on the Error path — including partial state:
// each local is assigned right after its own get() returns, so an Error on
// the second get leaves the first secret's array covered by Arrays.fill.
public class VaultServerAdapterErrorPathTest {

    private static final String PATH_KEY = "NTW_VAULT_SECRET_PATH";
    private static final String TOKEN_KEY = "NTW_VAULT_SECRET_TOKEN";

    @BeforeEach
    public void installVaultPrerequisites() {
        ModuleManager.resetForTests();

        ModuleManager.setVaultModule(new VaultModule(true, "http", "vault.test", 8200));
        ModuleManager.setObjectMapper(new ObjectMapper());
        ModuleManager.setClientsModule(new ClientsModule(
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000, "TLSv1.3", false,
            5000));

        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        secretManager.put(PATH_KEY, "secret/data/test".toCharArray());
        secretManager.put(TOKEN_KEY, "token-value".toCharArray());
    }

    @AfterEach
    public void restoreState() {
        ModuleManager.resetForTests();
    }

    // SECRET STORE — an Error thrown by LxSecretStoreInt.get escapes
    // fetchSecrets: the adapter's catch (Exception) does not cover it.
    // The adapter assigns each secret local right after its own get()
    // returns, so an Error on the second get still leaves the already-fetched
    // path array visible to the finally-block wipe — the wipe runs on the
    // Error path and zeroes the partial state (B-VAULT-SECRET-WIPE-GAP fixed)
    @Test
    public void testSecretStoreErrorEscapesFetchSecrets() {
        ErrorThrowingSecretStore errorStore = new ErrorThrowingSecretStore();
        ModuleManager.replaceModule(LxSecretStoreInt.class, errorStore);

        StackOverflowError thrown = null;
        try {
            new VaultServerAdapterModule().fetchSecrets(
                new ScriptedHttpClient(), errorStore, PATH_KEY, TOKEN_KEY);
        }
        catch (StackOverflowError e) {
            thrown = e;
        }

        assertNotNull(thrown, "an Error from the secret store must escape fetchSecrets — catch (Exception) cannot see it");
        assertEquals("secret-store-error", thrown.getMessage());
        assertTrue(errorStore.pathFetched.get(), "the path secret must have been fetched before the token get failed");
        assertWiped(errorStore.pathChars, "the fetched path secret must be wiped by the finally block even when the second get() throws an Error");
    }

    // TRANSPORT — an Error thrown synchronously by HttpClient.sendAsync
    // escapes trySend (RuntimeException-only catch) and then escapes
    // fetchSecrets (Exception-only catch); no ProcessingResult is ever
    // produced for the Error leg
    @Test
    public void testTransportErrorEscapesFetchSecrets() {
        ScriptedHttpClient errorClient = ScriptedHttpClient.alwaysThrowing(new StackOverflowError("vault-transport-error"));

        StackOverflowError thrown = null;
        try {
            new VaultServerAdapterModule().fetchSecrets(
                errorClient, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);
        }
        catch (StackOverflowError e) {
            thrown = e;
        }

        assertNotNull(thrown, "an Error from the transport must escape fetchSecrets through both Exception-only catch layers");
        assertEquals("vault-transport-error", thrown.getMessage());
        assertEquals(1, errorClient.sendCount(), "the scripted client must have been invoked exactly once (no retry on Error)");
    }

    // CONTROL — the same transport seam with a RuntimeException still
    // produces a ProcessingResult error (the Exception-only contract is
    // intact for non-Error throwables)
    @Test
    public void testTransportRuntimeExceptionStillReturnsErrorResult() {
        ScriptedHttpClient failingClient = ScriptedHttpClient.alwaysThrowing(new IllegalStateException("vault-transport-boom"));

        ProcessingResult<JsonNode> result = new VaultServerAdapterModule().fetchSecrets(
            failingClient, ModuleManager.getSecretManager(), PATH_KEY, TOKEN_KEY);

        assertFalse(result.getSuccess(), "a RuntimeException must still surface as a failed ProcessingResult");
        assertEquals(LogStatus.SECURITY, result.getLogStatus(), "the adapter maps any send failure to the SECURITY vault-request leg");
        assertTrue(result.getMessage().contains("The request to Vault could not be sent."), result.getMessage());
    }

    // HELPERS
    private static void assertWiped(
        char[] array,
        String message
    ) {
        assertNotNull(array, message);
        for (int i = 0; i < array.length; i++)
            assertEquals('\0', array[i], message + " — every char must be wiped, index [" + i + "] still holds secret material.");
    }

    // minimal LxSecretStoreInt whose get() hands out tracked live arrays
    // for the path key and throws Error on the token key — the mat-09d
    // probe for the adapter's Exception-only catch
    private static class ErrorThrowingSecretStore implements LxSecretStoreInt {

        private final java.util.concurrent.atomic.AtomicBoolean pathFetched = new java.util.concurrent.atomic.AtomicBoolean(false);
        private final java.util.concurrent.atomic.AtomicInteger getCalls = new java.util.concurrent.atomic.AtomicInteger(0);
        private char[] pathChars = "secret/data/test".toCharArray();

        @Override
        public ProcessingResult<Boolean> put(
            String key,
            char[] secret
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public boolean exist(
            String key
        ) {
            return true;
        }

        @Override
        public ProcessingResult<char[]> get(
            String key
        ) {
            // first call (the path key) returns the tracked array; the
            // second call (the token key) throws the Error under test
            if (this.getCalls.incrementAndGet() > 1)
                throw new StackOverflowError("secret-store-error");

            this.pathFetched.set(true);
            return ProcessingResult.success(this.pathChars);
        }

        @Override
        public ProcessingResult<Boolean> remove(
            String key
        ) {
            return ProcessingResult.success(true);
        }

        @Override
        public Set<String> keySet() {
            return new LinkedHashSet<>();
        }

        @Override
        public void clear() {
        }

        @Override
        public void use(
            String key,
            SecretAction action
        ) {
        }

        @Override
        public void useAndClear(
            String key,
            SecretAction action
        ) {
        }
    }
}
