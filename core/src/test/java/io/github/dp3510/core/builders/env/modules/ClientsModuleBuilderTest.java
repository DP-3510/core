package io.github.dp3510.core.builders.env.modules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

public class ClientsModuleBuilderTest {

    // shared OkHttp transport knobs (HTTP_CLIENT_*)
    @Test
    public void testClientsModuleUsesTransportDefaults() {

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(new HashMap<String, String>())).build();

        assertTrue(result.getSuccess());
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS, result.getData().HTTP_CLIENT_PROTOCOLS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS, result.getData().HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS, result.getData().HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS, result.getData().HTTP_CLIENT_MAX_REQUESTS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS_PER_HOST, result.getData().HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_ASYNC_POOL_SIZE, result.getData().HTTP_CLIENT_ASYNC_POOL_SIZE);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_READ_TIMEOUT_MS, result.getData().HTTP_CLIENT_READ_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_WRITE_TIMEOUT_MS, result.getData().HTTP_CLIENT_WRITE_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_CALL_TIMEOUT_MS, result.getData().HTTP_CLIENT_CALL_TIMEOUT_MS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE, result.getData().HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REDIRECT_POLICY, result.getData().HTTP_CLIENT_REDIRECT_POLICY);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES, result.getData().HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);
    }

    @Test
    public void testClientsModuleParsesAllTransportKnobs() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_PROTOCOLS", "HTTP/1.1, h2");
        values.put("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS", "0");
        values.put("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS", "60000");
        values.put("HTTP_CLIENT_MAX_REQUESTS", "128");
        values.put("HTTP_CLIENT_MAX_REQUESTS_PER_HOST", "8");
        values.put("HTTP_CLIENT_ASYNC_POOL_SIZE", "32");
        values.put("HTTP_CLIENT_READ_TIMEOUT_MS", "15000");
        values.put("HTTP_CLIENT_WRITE_TIMEOUT_MS", "10000");
        values.put("HTTP_CLIENT_CALL_TIMEOUT_MS", "45000");
        values.put("HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE", "true");
        values.put("HTTP_CLIENT_REDIRECT_POLICY", "always");
        values.put("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", "1048576");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        // protocols are normalized to lowercase canonical tokens; order
        // follows the env value, duplicates would be removed keeping
        // first-seen order
        assertEquals("http/1.1,h2", result.getData().HTTP_CLIENT_PROTOCOLS);
        assertEquals(0, result.getData().HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
        assertEquals(60000, result.getData().HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);
        assertEquals(128, result.getData().HTTP_CLIENT_MAX_REQUESTS);
        assertEquals(8, result.getData().HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
        assertEquals(32, result.getData().HTTP_CLIENT_ASYNC_POOL_SIZE);
        assertEquals(15000, result.getData().HTTP_CLIENT_READ_TIMEOUT_MS);
        assertEquals(10000, result.getData().HTTP_CLIENT_WRITE_TIMEOUT_MS);
        assertEquals(45000, result.getData().HTTP_CLIENT_CALL_TIMEOUT_MS);
        assertTrue(result.getData().HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);
        assertEquals("ALWAYS", result.getData().HTTP_CLIENT_REDIRECT_POLICY);
        assertEquals(1048576, result.getData().HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);
    }

    // duplicate protocol tokens are removed keeping first-seen order
    @Test
    public void testClientsModuleProtocolsDedupKeepsFirstSeenOrder() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_PROTOCOLS", "http/1.1,h2,H2,http/1.1");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals("http/1.1,h2", result.getData().HTTP_CLIENT_PROTOCOLS);
    }

    @Test
    public void testClientsModuleRejectsEmptyProtocols() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_PROTOCOLS", " , ");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsUnsupportedProtocol() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_PROTOCOLS", "h2,http3");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsInvalidRedirectPolicy() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_REDIRECT_POLICY", "SOMETIMES");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsNegativeConnectionPoolMaxIdleConnections() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS", "-1");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // OkHttp's ConnectionPool rejects keepAliveDuration <= 0 (verified on
    // okhttp-jvm 5.5.1): the knob is positive-only and 0 must fail
    @Test
    public void testClientsModuleRejectsZeroKeepAliveDuration() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsZeroMaxRequests() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_MAX_REQUESTS", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsMaxRequestsAboveIntMax() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_MAX_REQUESTS", "2147483648");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsZeroMaxRequestsPerHost() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_MAX_REQUESTS_PER_HOST", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsAsyncPoolSizeAboveBound() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_ASYNC_POOL_SIZE", "1025");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsNegativeReadTimeout() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_READ_TIMEOUT_MS", "-1");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // OkHttp timeout millis are int-bounded internally
    @Test
    public void testClientsModuleRejectsCallTimeoutAboveIntMax() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_CALL_TIMEOUT_MS", "2147483648");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleAcceptsZeroTimeouts() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_READ_TIMEOUT_MS", "0");
        values.put("HTTP_CLIENT_WRITE_TIMEOUT_MS", "0");
        values.put("HTTP_CLIENT_CALL_TIMEOUT_MS", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(0, result.getData().HTTP_CLIENT_READ_TIMEOUT_MS);
        assertEquals(0, result.getData().HTTP_CLIENT_WRITE_TIMEOUT_MS);
        assertEquals(0, result.getData().HTTP_CLIENT_CALL_TIMEOUT_MS);
    }

    @Test
    public void testClientsModuleRejectsNonPositiveRequestMaxBodyBytes() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", "0");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    @Test
    public void testClientsModuleRejectsRequestMaxBodyBytesAboveIntMax() {
        HashMap<String, String> values = new HashMap<>();
        values.put("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", "2147483648");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertFalse(result.getSuccess());
    }

    // CLIENTS_MODULE_IS_CUSTOM=false path still yields transport defaults
    @Test
    public void testClientsModuleIsCustomFalseYieldsTransportDefaults() {
        HashMap<String, String> values = new HashMap<>();
        values.put("CLIENTS_MODULE_IS_CUSTOM", "false");
        values.put("HTTP_CLIENT_MAX_REQUESTS", "999");
        values.put("HTTP_CLIENT_PROTOCOLS", "h2");

        ProcessingResult<ClientsModule> result = new ClientsModuleBuilder(EnvironmentModule.of(values)).build();

        assertTrue(result.getSuccess());
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS, result.getData().HTTP_CLIENT_MAX_REQUESTS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS, result.getData().HTTP_CLIENT_PROTOCOLS);
    }

    // BC: the no-arg ctor exposes the transport defaults with ARE_SET=false
    @Test
    public void testNoArgConstructorExposesTransportDefaults() {

        ClientsModule module = new ClientsModule();

        assertFalse(module.ARE_SET);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_PROTOCOLS, module.HTTP_CLIENT_PROTOCOLS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_MAX_REQUESTS, module.HTTP_CLIENT_MAX_REQUESTS);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REDIRECT_POLICY, module.HTTP_CLIENT_REDIRECT_POLICY);
        assertEquals(ClientsModule.DEFAULT_HTTP_CLIENT_REQUEST_MAX_BODY_BYTES, module.HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);
    }
}
