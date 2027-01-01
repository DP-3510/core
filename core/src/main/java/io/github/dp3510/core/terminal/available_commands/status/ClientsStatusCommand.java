package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.net.http.HttpClient;
import java.util.LinkedHashMap;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.modules.ClientsModule;
import io.github.dp3510.core.terminal.invocation.TerminalCommandDocs;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.LayerOutput;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.tools.network.OkHttpAdmissionStats;
import io.github.dp3510.core.tools.network.OkHttpHttpClientImpl;
import io.github.dp3510.core.tools.network.TrustEveryOneHttpClientImpl;

// "$ cli-stats" — prints the "Clients modules" section. Pure arg-map
// stats dump: no declared args, never reads stdin, so it explicitly
// overrides fetchInteractiveInput() to false (the LxCommandInt default is
// false since 2.0.0).
public class ClientsStatusCommand implements LxCommandInt {
    @Override
    public ProcessingResult<Boolean> processing(
        TerminalCommandInvocation invocation
    ) {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();

            if (clientsModule == null) {
                LinkedHashMap<String, Object> missingRows = new LinkedHashMap<>();
                missingRows.put("CLIENTS_MODULE", Output.OutputStatus.MISSING);
                Output.printSection(LayerOutput.resolveCommand(this), "Clients modules", missingRows);
                return fetchPrintedResult();
            }

            LinkedHashMap<String, Object> customClientRows = new LinkedHashMap<>();
            customClientRows.put("CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.CUSTOM_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            customClientRows.put("CUSTOM_HTTP_CLIENT_TLS_VERSION", clientsModule.CUSTOM_HTTP_CLIENT_TLS_VERSION);
            customClientRows.put("BUILD_CUSTOM_HTTP_CLIENT", clientsModule.BUILD_CUSTOM_HTTP_CLIENT);

            LinkedHashMap<String, Object> defaultClientRows = new LinkedHashMap<>();
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.DEFAULT_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            defaultClientRows.put("DEFAULT_HTTP_CLIENT_TLS_VERSION", clientsModule.DEFAULT_HTTP_CLIENT_TLS_VERSION);
            defaultClientRows.put("BUILD_DEFAULT_HTTP_CLIENT", clientsModule.BUILD_DEFAULT_HTTP_CLIENT);

            LinkedHashMap<String, Object> trustEveryOneClientRows = new LinkedHashMap<>();
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS", clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_CONNECTION_TIME_OUT_MS);
            trustEveryOneClientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION", clientsModule.TRUST_EVERY_ONE_HTTP_CLIENT_TLS_VERSION);
            trustEveryOneClientRows.put("BUILD_TRUST_EVERY_ONE_HTTP_CLIENT", clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT);

            LinkedHashMap<String, Object> requestRows = new LinkedHashMap<>();
            requestRows.put("HTTP_REQUESTS_TIME_OUT_MS", clientsModule.HTTP_REQUESTS_TIME_OUT_MS);

            // lifecycle-hardening b-03: the shared body-reader executor
            // knobs (previously unprinted) plus the new shutdown drain
            // budget so cli-stats reports every effective value
            LinkedHashMap<String, Object> bodyReaderRows = new LinkedHashMap<>();
            bodyReaderRows.put("HTTP_BODY_READER_POOL_SIZE", clientsModule.HTTP_BODY_READER_POOL_SIZE);
            bodyReaderRows.put("HTTP_BODY_READER_QUEUE_CAPACITY", clientsModule.HTTP_BODY_READER_QUEUE_CAPACITY);
            bodyReaderRows.put("HTTP_BODY_READER_WAIT_ENABLED", clientsModule.HTTP_BODY_READER_WAIT_ENABLED);
            bodyReaderRows.put("HTTP_BODY_READER_WAIT_MILLIS", clientsModule.HTTP_BODY_READER_WAIT_MILLIS);
            bodyReaderRows.put("HTTP_BODY_READER_SHUTDOWN_DRAIN_MS", clientsModule.HTTP_BODY_READER_SHUTDOWN_DRAIN_MS);

            LinkedHashMap<String, Object> okhttpTransportRows = new LinkedHashMap<>();
            okhttpTransportRows.put("HTTP_CLIENT_PROTOCOLS", clientsModule.HTTP_CLIENT_PROTOCOLS);
            okhttpTransportRows.put("HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS", clientsModule.HTTP_CLIENT_CONNECTION_POOL_MAX_IDLE_CONNECTIONS);
            okhttpTransportRows.put("HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS", clientsModule.HTTP_CLIENT_CONNECTION_POOL_KEEP_ALIVE_DURATION_MS);
            okhttpTransportRows.put("HTTP_CLIENT_MAX_REQUESTS", clientsModule.HTTP_CLIENT_MAX_REQUESTS);
            okhttpTransportRows.put("HTTP_CLIENT_MAX_REQUESTS_PER_HOST", clientsModule.HTTP_CLIENT_MAX_REQUESTS_PER_HOST);
            okhttpTransportRows.put("HTTP_CLIENT_ASYNC_POOL_SIZE", clientsModule.HTTP_CLIENT_ASYNC_POOL_SIZE);
            okhttpTransportRows.put("HTTP_CLIENT_READ_TIMEOUT_MS", clientsModule.HTTP_CLIENT_READ_TIMEOUT_MS);
            okhttpTransportRows.put("HTTP_CLIENT_WRITE_TIMEOUT_MS", clientsModule.HTTP_CLIENT_WRITE_TIMEOUT_MS);
            okhttpTransportRows.put("HTTP_CLIENT_CALL_TIMEOUT_MS", clientsModule.HTTP_CLIENT_CALL_TIMEOUT_MS);
            okhttpTransportRows.put("HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE", clientsModule.HTTP_CLIENT_RETRY_ON_CONNECTION_FAILURE);
            okhttpTransportRows.put("HTTP_CLIENT_REDIRECT_POLICY", clientsModule.HTTP_CLIENT_REDIRECT_POLICY);
            okhttpTransportRows.put("HTTP_CLIENT_REQUEST_MAX_BODY_BYTES", clientsModule.HTTP_CLIENT_REQUEST_MAX_BODY_BYTES);

            LinkedHashMap<String, Object> moduleIntegrationRows = new LinkedHashMap<>();
            moduleIntegrationRows.put("CUSTOM_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getCustomHttpClient() != null,
                clientsModule.BUILD_CUSTOM_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("DEFAULT_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getDefaultHttpClient() != null,
                clientsModule.BUILD_DEFAULT_HTTP_CLIENT,
                false
            ));
            moduleIntegrationRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", fetchClientStatus(
                ModuleManager.getTrustEveryOneHttpClient() != null,
                clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT,
                true
            ));

            // live admission counters (known-issues ws-a): point-in-time
            // readings off the OkHttp-backed clients — the same
            // concrete-module-getter pattern ExecutionStatsCommand uses
            // for the worker pool's leaked-permit gauges. A client that is
            // absent prints MISSING; a foreign HttpClient implementation
            // prints UNSUPPORTED because it has no admission accounting
            LinkedHashMap<String, Object> liveAdmissionRows = new LinkedHashMap<>();
            liveAdmissionRows.put("CUSTOM_HTTP_CLIENT", buildLiveAdmissionRows(ModuleManager.getCustomHttpClient()));
            liveAdmissionRows.put("DEFAULT_HTTP_CLIENT", buildLiveAdmissionRows(ModuleManager.getDefaultHttpClient()));
            liveAdmissionRows.put("TRUST_EVERY_ONE_HTTP_CLIENT", buildLiveAdmissionRows(ModuleManager.getTrustEveryOneHttpClient()));

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Module integration", moduleIntegrationRows);
            outputRows.put("Custom HTTP client", customClientRows);
            outputRows.put("Default HTTP client", defaultClientRows);
            outputRows.put("Trust every one HTTP client", trustEveryOneClientRows);
            outputRows.put("Requests", requestRows);
            outputRows.put("Body reader", bodyReaderRows);
            outputRows.put("OkHttp transport", okhttpTransportRows);
            outputRows.put("OkHttp admission (live)", liveAdmissionRows);

            Output.printSection(LayerOutput.resolveCommand(this), "Clients modules", outputRows);

            return fetchPrintedResult();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [ClientsStatusCommand].", e);
        }
    }

    // the single interactive-input slot is for commands that read stdin;
    // a stats dump must not occupy it
    @Override
    public boolean fetchInteractiveInput() {
        return false;
    }

    @Override
    public TerminalCommandDocs fetchCommandDocs() {
        return TerminalCommandDocs.of(
            "Status",
            "outputs clients modules.",
            "Prints the \"Clients modules\" section: custom/default/trust-every-one HTTP client configuration and build flags, request timeouts, the shared HTTP_CLIENT_* OkHttp transport knobs, and a live OkHttp admission snapshot (in-flight vs cap, rejections, async pool readings) per registered client. Every section and table title is styled by the owning layer.",
            null,
            null,
            null
        );
    }

    // resolves the live admission snapshot for one registered client:
    // OkHttpHttpClientImpl directly or TrustEveryOneHttpClientImpl through
    // its delegate; every other HttpClient implementation has no
    // admission accounting and degrades to a single UNSUPPORTED row
    private LinkedHashMap<String, Object> buildLiveAdmissionRows(
        HttpClient httpClient
    ) {
        LinkedHashMap<String, Object> rows = new LinkedHashMap<>();

        if (httpClient == null) {
            rows.put("STATE", Output.OutputStatus.MISSING);
            return rows;
        }

        OkHttpAdmissionStats stats = null;
        if (httpClient instanceof OkHttpHttpClientImpl)
            stats = ((OkHttpHttpClientImpl) httpClient).fetchAdmissionStats();
        else if (httpClient instanceof TrustEveryOneHttpClientImpl)
            stats = ((TrustEveryOneHttpClientImpl) httpClient).fetchAdmissionStats();

        if (stats == null) {
            rows.put("STATE", "UNSUPPORTED");
            return rows;
        }

        rows.put("ADMISSION_MAX_REQUESTS", stats.MAX_REQUESTS);
        rows.put("ADMISSION_IN_FLIGHT", stats.IN_FLIGHT_REQUESTS);
        rows.put("ADMISSION_REJECTED", stats.REJECTED_REQUESTS);
        rows.put("ASYNC_POOL_SIZE", stats.ASYNC_POOL_SIZE);
        rows.put("ASYNC_ACTIVE_THREADS", stats.ASYNC_ACTIVE_THREADS);
        rows.put("ASYNC_QUEUED_TASKS", stats.ASYNC_QUEUED_TASKS);

        return rows;
    }

    private ProcessingResult<Boolean> fetchPrintedResult() {
        return ProcessingResult.successWithoutOutput(LogStatus.INFO, "The clients modules stats were printed.", true);
    }

    private Output.OutputStatus fetchClientStatus(
        boolean available,
        boolean configured,
        boolean fallbackClient
    ) {
        if (!configured)
            return Output.OutputStatus.DISABLED;
        if (!available)
            return Output.OutputStatus.MISSING;
        if (fallbackClient)
            return Output.OutputStatus.FALLBACK;

        return Output.OutputStatus.LOADED;
    }
}
