package io.github.dp3510.core.builders;
// java
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
// mvn
import tools.jackson.databind.ObjectMapper;
// own
import io.github.dp3510.core.interfaces.variables.LxVariablesInt;
import io.github.dp3510.core.interfaces.modules.LxModuleBuilderControllerInt;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
import io.github.dp3510.core.builders.clients.*;
import io.github.dp3510.core.builders.variables.modules.*;
import io.github.dp3510.core.modules.*;
import io.github.dp3510.core.core.BuilderRegistry;
import io.github.dp3510.core.core.ModuleFactoryRegistry;
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.modules.LxBuildableInt;
import io.github.dp3510.core.interfaces.modules.LxModuleFactoryInt;
import io.github.dp3510.core.interfaces.performance.LxAdaptivePolicyInt;
import io.github.dp3510.core.interfaces.performance.LxGcMonitoringInt;
import io.github.dp3510.core.interfaces.performance.LxMemoryManagementInt;
import io.github.dp3510.core.interfaces.performance.LxPerfMetricsInt;
import io.github.dp3510.core.interfaces.performance.LxPerfModuleInt;
import io.github.dp3510.core.interfaces.performance.LxPerformanceConstraintsInt;
import io.github.dp3510.core.modules.perf.AdaptivePolicyEngineModule;
import io.github.dp3510.core.modules.perf.GcControllerModule;
import io.github.dp3510.core.modules.perf.MemoryManagerModule;
import io.github.dp3510.core.modules.perf.PerfCoordinatorModule;
import io.github.dp3510.core.modules.perf.PerfMetricsRegistryModule;
import io.github.dp3510.core.modules.perf.PerformanceConstraintsModule;

public class ModuleBuilderControllerModule implements LxModuleBuilderControllerInt {

    // VARIABLES
    public static final String DEBUGGING_MODULE_KEY = "debugging-module";
    public static final String FILE_LOGGING_MODULE_KEY = "file-logging-module";
    public static final String MAIN_MODULE_KEY = "main-module";
    public static final String PERFORMANCE_MODULE_KEY = "performance-module";
    public static final String PERFORMANCE_TUNING_MODULE_KEY = "performance-tuning-module";
    public static final String EXECUTION_MODULE_KEY = "execution-module";
    public static final String VAULT_MODULE_KEY = "vault-module";
    public static final String NETWORK_MODULE_KEY = "network-module";
    public static final String CLIENTS_MODULE_KEY = "clients-module";
    public static final String ROOT_PROTECTION_MODULE_KEY = "root-protection-module";
    public static final String SECURITY_MODULE_KEY = "security-module";
    public static final String PROGRESS_MODULE_KEY = "progress-module";
    public static final String TERMINAL_CONFIGURATIONS_MODULE_KEY = "terminal-configurations-module";
    public static final String RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE_KEY = "runtime-resilience-configurations-module";
    public static final String VARIABLES_CONFIGURATIONS_MODULE_KEY = "variables-configurations-module";
    public static final String MODULE_BUILDING_MODULE_KEY = "module-building-module";

    public static final String DEFAULT_HTTP_CLIENT_KEY = "default-http-client";
    public static final String CUSTOM_HTTP_CLIENT_KEY = "custom-http-client";
    public static final String TRUST_EVERY_ONE_HTTP_CLIENT_KEY = "trust-every-one-http-client";

    private static final List<String> BASIC_MODULE_KEYS = List.of(
        DEBUGGING_MODULE_KEY,
        FILE_LOGGING_MODULE_KEY,
        MAIN_MODULE_KEY,
        PERFORMANCE_MODULE_KEY,
        PERFORMANCE_TUNING_MODULE_KEY,
        EXECUTION_MODULE_KEY,
        ROOT_PROTECTION_MODULE_KEY,
        SECURITY_MODULE_KEY,
        PROGRESS_MODULE_KEY,
        TERMINAL_CONFIGURATIONS_MODULE_KEY,
        RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE_KEY,
        VARIABLES_CONFIGURATIONS_MODULE_KEY
    );

    private static final List<String> ADDITIONAL_MODULE_KEYS = List.of(
        VAULT_MODULE_KEY,
        NETWORK_MODULE_KEY,
        CLIENTS_MODULE_KEY
    );

    // MODULES
    @Override
    public ProcessingResult<Boolean> buildLxModules() {
        try {
            ProcessingResult<Boolean> basicModulesResult = buildBasicModulesWithResult();

            if (!basicModulesResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build Lx modules because basic modules were not built.");

            ProcessingResult<Boolean> additionalModulesResult = buildAdditionalModulesWithResult();

            if (!additionalModulesResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build Lx modules because additional modules were not built.");

            return ProcessingResult.success(LogStatus.INFO, "Lx modules were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building Lx modules.", e);
        }
    }

    public ProcessingResult<Boolean> buildBasicModulesWithResult() {
        return buildBasicModules(ModuleManager.getVariables());
    }

    public ProcessingResult<Boolean> buildBasicModules(
        LxVariablesInt variables
    ) {
        try {
            ProcessingResult<Boolean> registrationResult = registerModuleBuilders(variables, BASIC_MODULE_KEYS);

            if (!registrationResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build basic modules because the module builders were not registered.");

            boolean defaultPresetFallbackEnabled = ensureModuleBuildingModule(variables);

            return buildRegisteredModules(BASIC_MODULE_KEYS, "basic", defaultPresetFallbackEnabled);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic modules.", e);
        }
    }

    public ProcessingResult<Boolean> buildAdditionalModulesWithResult() {
        return buildAdditionalModules(ModuleManager.getVariables());
    }

    public ProcessingResult<Boolean> buildAdditionalModules(
        LxVariablesInt variables
    ) {
        try {
            ProcessingResult<Boolean> registrationResult = registerModuleBuilders(variables, ADDITIONAL_MODULE_KEYS);

            if (!registrationResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build additional modules because the module builders were not registered.");

            boolean defaultPresetFallbackEnabled = ensureModuleBuildingModule(variables);

            return buildRegisteredModules(ADDITIONAL_MODULE_KEYS, "additional", defaultPresetFallbackEnabled);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building additional modules.", e);
        }
    }

    // PERF MODULE (sections/07 §5) — assembled after all config modules are
    // built and before the STARTED lifecycle state; the constraints module
    // serves live ceilings to EXE-05/EXE-07 and the coordinator owns engine
    // start/stop order. Registration is add-or-replace so repeated bootstrap
    // runs in one JVM stay idempotent.
    public ProcessingResult<Boolean> assemblePerfModuleWithResult() {
        try {
            // the previous coordinator is stopped BEFORE any engine slot is
            // swapped: its stop() resolves engines live, so a half-assembled
            // replacement set would leave it stopping the wrong instances,
            // and a failed stop must abort the rebuild before the new
            // engines are registered
            LxPerfModuleInt existingPerfModule = ModuleManager.getPerfModule();

            if (existingPerfModule != null) {
                ProcessingResult<Boolean> existingStopResult = existingPerfModule.stop();

                if (existingStopResult == null || !existingStopResult.getSuccess())
                    return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the previous perf coordinator was not stopped.");
            }

            PerformanceConstraintsModule performanceConstraints = new PerformanceConstraintsModule(ModuleManager.getPerformanceTuningModule());

            if (!upsertTypedModule(LxPerformanceConstraintsInt.class, performanceConstraints))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the performance constraints module was not registered.");

            // PERF-07: the headless metrics engine implements
            // LxStartableInt/LxStoppableInt and pulls sibling-engine
            // readings live through ModuleManager lookups each tick; the
            // coordinator starts it only when PERF_WORKLOAD_METRICS_ENABLED
            // is set (default ON)
            PerfMetricsRegistryModule perfMetricsRegistry = new PerfMetricsRegistryModule(ModuleManager.getPerformanceTuningModule());

            if (!upsertTypedModule(LxPerfMetricsInt.class, perfMetricsRegistry))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the perf metrics registry module was not registered.");

            // PERF-04a: the memory capture engine is always-on and implements
            // LxStartableInt/LxStoppableInt, so the coordinator below starts
            // its sampler daemon; PERF-04b/05/06/07 register their engines
            // the same way before the next coordinator start()
            MemoryManagerModule memoryManager = new MemoryManagerModule(ModuleManager.getPerformanceTuningModule());

            if (!upsertTypedModule(LxMemoryManagementInt.class, memoryManager))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the memory manager module was not registered.");

            // PERF-05: the GC engine implements LxStartableInt/LxStoppableInt
            // and resolves the DisableExplicitGC flag from the memory engine
            // registered above; the coordinator starts it only when
            // PERF_GC_MONITOR_ENABLED is set
            GcControllerModule gcController = new GcControllerModule(ModuleManager.getPerformanceTuningModule());

            if (!upsertTypedModule(LxGcMonitoringInt.class, gcController))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the GC controller module was not registered.");

            // PERF-06: the adaptive engine implements
            // LxStartableInt/LxStoppableInt and reads its inputs live from
            // the memory/GC engines registered above plus the constraints
            // contract; the coordinator starts it only when
            // PERF_ADAPTIVE_ENABLED is set (default OFF)
            AdaptivePolicyEngineModule adaptivePolicyEngine = new AdaptivePolicyEngineModule(ModuleManager.getPerformanceTuningModule());

            if (!upsertTypedModule(LxAdaptivePolicyInt.class, adaptivePolicyEngine))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the adaptive policy engine module was not registered.");

            PerfCoordinatorModule perfCoordinator = new PerfCoordinatorModule(performanceConstraints);

            if (!upsertTypedModule(LxPerfModuleInt.class, perfCoordinator))
                return ProcessingResult.error(LogStatus.ERROR, "Cannot assemble the perf module because the perf coordinator module was not registered.");

            return perfCoordinator.start();
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while assembling the perf module.", e);
        }
    }

    private <T> boolean upsertTypedModule(
        Class<T> type,
        T module
    ) {
        try {
            if (ModuleManager.existModule(type))
                return ModuleManager.replaceModule(type, module);

            return ModuleManager.addModule(type, module);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering typed module [" + type.getName() + "].", e);
            return false;
        }
    }

    // TOOLS
    @Override
    public ProcessingResult<Boolean> buildLxTools() {
        try {
            ProcessingResult<Boolean> basicToolsResult = buildBasicToolsWithResult();

            if (!basicToolsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build Lx tools because basic tools were not built.");

            ProcessingResult<Boolean> httpClientsResult = buildHttpClientsWithResult();

            if (!httpClientsResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build Lx tools because HTTP clients were not built.");

            return ProcessingResult.success(LogStatus.INFO, "Lx tools were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building Lx tools.", e);
        }
    }

    public ProcessingResult<Boolean> buildBasicToolsWithResult() {
        try {
            ModuleManager.setObjectMapper(new ObjectMapper());

            if (ModuleManager.getScanner() == null)
                ModuleManager.setScanner(new Scanner(System.in));

            ModuleManager.initTerminalProgressController();

            return ProcessingResult.success(LogStatus.INFO, "Basic core tools were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building basic core tools.", e);
        }
    }

    public ProcessingResult<Boolean> buildDefaultHttpClient() {
        return buildHttpClient(HttpClientKind.DEFAULT);
    }

    public ProcessingResult<Boolean> buildCustomHttpClient() {
        return buildHttpClient(HttpClientKind.CUSTOM);
    }

    public ProcessingResult<Boolean> buildTrustEveryOneHttpClient() {
        return buildHttpClient(HttpClientKind.TRUST_EVERY_ONE);
    }

    public ProcessingResult<Boolean> buildHttpClientsWithResult() {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();

            if (clientsModule == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build HTTP clients because the CLIENTS_MODULE module is null.");

            boolean allClientsWereBuilt = true;

            ProcessingResult<Boolean> defaultHttpClientBuildResult = buildDefaultHttpClient();
            if (!defaultHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            ProcessingResult<Boolean> customHttpClientBuildResult = buildCustomHttpClient();
            if (!customHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            ProcessingResult<Boolean> trustEveryOneHttpClientBuildResult = buildTrustEveryOneHttpClient();
            if (!trustEveryOneHttpClientBuildResult.getSuccess())
                allClientsWereBuilt = false;

            if (!allClientsWereBuilt)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build one or more configured HTTP clients.");

            return ProcessingResult.success(LogStatus.INFO, "Configured HTTP clients were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building HTTP clients.", e);
        }
    }

    // REGISTRY
    private ProcessingResult<Boolean> registerModuleBuilders(
        LxVariablesInt variables,
        List<String> moduleKeys
    ) {
        try {
            boolean allBuildersWereRegistered = true;
            List<ModuleBuildEntry> entries = createModuleBuildEntries(variables);

            for (int i = 0; i < entries.size(); i++) {
                ModuleBuildEntry entry = entries.get(i);

                if (!moduleKeys.contains(entry.getKey()))
                    continue;

                if (!upsertRegisteredBuilder(entry.getKey(), entry.getBuilder()))
                    allBuildersWereRegistered = false;

                if (!registerModuleFactory(entry.getKey(), entry.getModuleType()))
                    allBuildersWereRegistered = false;
            }

            if (!allBuildersWereRegistered)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to register one or more module builders.");

            return ProcessingResult.success(LogStatus.INFO, "Module builders were registered successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering module builders.", e);
        }
    }

    private List<ModuleBuildEntry> createModuleBuildEntries(
        LxVariablesInt variables
    ) {
        List<ModuleBuildEntry> entries = new ArrayList<>();

        entries.add(new ModuleBuildEntry(DEBUGGING_MODULE_KEY, DebuggingModule.class, new DebuggingModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(FILE_LOGGING_MODULE_KEY, FileLoggingModule.class, new FileLoggingModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(MAIN_MODULE_KEY, MainModule.class, new MainModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(PERFORMANCE_MODULE_KEY, PerformanceModule.class, new PerformanceModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(PERFORMANCE_TUNING_MODULE_KEY, PerformanceTuningModule.class, new PerformanceTuningModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(EXECUTION_MODULE_KEY, ExecutionModule.class, new ExecutionModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(VAULT_MODULE_KEY, VaultModule.class, new VaultModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(NETWORK_MODULE_KEY, NetworkModule.class, new NetworkModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(CLIENTS_MODULE_KEY, ClientsModule.class, new ClientsModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(ROOT_PROTECTION_MODULE_KEY, RootProtectionModule.class, new RootProtectionModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(SECURITY_MODULE_KEY, SecurityModule.class, new SecurityModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(PROGRESS_MODULE_KEY, ProgressModule.class, new ProgressModuleBuilder(variables)));
        entries.add(new ModuleBuildEntry(TERMINAL_CONFIGURATIONS_MODULE_KEY, TerminalConfigurationsModule.class, new TerminalConfigurationsModuleBuilder(variables)));
        // lifecycle-hardening c-01: shared RUNTIME_RESILIENCE_* knob
        // module — c-03/c-04/c-05/c-06 append fields to the same module
        entries.add(new ModuleBuildEntry(RUNTIME_RESILIENCE_CONFIGURATIONS_MODULE_KEY, RuntimeResilienceConfigurationsModule.class, new RuntimeResilienceConfigurationsModuleBuilder(variables)));
        // the variables/.conf machinery's own knob module — the
        // VARIABLES_* residency bounds consumed lazily by
        // VarFileParserRegistry / DotConfSpecRegistry / DotConfOverlay
        entries.add(new ModuleBuildEntry(VARIABLES_CONFIGURATIONS_MODULE_KEY, VariablesConfigurationsModule.class, new VariablesConfigurationsModuleBuilder(variables)));

        return entries;
    }

    private boolean upsertRegisteredBuilder(
        String key,
        LxBuildableInt<?> builder
    ) {
        try {
            BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

            if (builderRegistry == null) {
                ProcessingResult.error(LogStatus.ERROR, "The builder registry is not available.");
                return false;
            }

            LxBuildableInt<?> existingBuilder = builderRegistry.getBuilder(key);

            if (existingBuilder == null)
                return builderRegistry.addBuilder(key, builder);

            // foreign builder replacements are preserved; only our own
            // entries are refreshed with the current variables
            if (existingBuilder.getClass() != builder.getClass())
                return true;

            return builderRegistry.replaceBuilder(key, builder);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering builder [" + key + "].", e);
            return false;
        }
    }

    private boolean registerModuleFactory(
        String key,
        Class<?> moduleType
    ) {
        try {
            ModuleFactoryRegistry moduleFactoryRegistry = ModuleManager.getModuleFactoryRegistry();

            if (moduleFactoryRegistry == null) {
                ProcessingResult.error(LogStatus.ERROR, "The module factory registry is not available.");
                return false;
            }

            LxModuleFactoryInt<?> factory = new DefaultModuleInstanceFactory(moduleType);
            LxModuleFactoryInt<?> existingFactory = moduleFactoryRegistry.getFactory(key);

            if (existingFactory == null)
                return moduleFactoryRegistry.addFactory(key, factory);

            // foreign factory replacements are preserved
            if (existingFactory.getClass() != factory.getClass())
                return true;

            return moduleFactoryRegistry.replaceFactory(key, factory);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering module factory [" + key + "].", e);
            return false;
        }
    }

    // CORE_DEFAULT_PRESET_FALLBACK is parsed ONCE per build pass by
    // ModuleBuildingModuleBuilder into the ModuleBuildingModule config
    // module (audit B6a) — the module is rebuilt on every call so an
    // var-set + rb-modules cycle picks up the new value, and the effective
    // value stays visible to stats commands through ModuleManager. A failed
    // build degrades to the safe default (fallback disabled) with an error
    // log instead of failing the whole module group
    private boolean ensureModuleBuildingModule(
        LxVariablesInt variables
    ) {
        try {
            ProcessingResult<ModuleBuildingModule> buildResult = new ModuleBuildingModuleBuilder(variables).build();

            if (buildResult == null || !buildResult.getSuccess() || buildResult.getData() == null) {
                ProcessingResult.error(LogStatus.ERROR, "Failed to build the MODULE_BUILDING_MODULE module; the default preset fallback stays disabled.");
                return false;
            }

            placeModuleByType(buildResult.getData());
            return buildResult.getData().CORE_DEFAULT_PRESET_FALLBACK;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the module-building configuration module.", e);
            return false;
        }
    }

    private ProcessingResult<Boolean> buildRegisteredModules(
        List<String> moduleKeys,
        String moduleGroupName,
        boolean defaultPresetFallbackEnabled
    ) {
        try {
            boolean allModulesWereBuilt = true;
            BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();

            for (int i = 0; i < moduleKeys.size(); i++) {
                String moduleKey = moduleKeys.get(i);

                LxBuildableInt<?> builder = builderRegistry == null ? null : builderRegistry.getBuilder(moduleKey);

                if (builder == null) {
                    ProcessingResult.error(LogStatus.ERROR, "The builder [" + moduleKey + "] is not registered.");
                    allModulesWereBuilt = false;
                    continue;
                }

                ProcessingResult<?> moduleBuildResult = builder.build();

                if (moduleBuildResult == null || !moduleBuildResult.getSuccess() || moduleBuildResult.getData() == null) {
                    if (tryPlaceDefaultPreset(moduleKey, builder, defaultPresetFallbackEnabled))
                        continue;

                    allModulesWereBuilt = false;
                    continue;
                }

                placeBuiltModule(moduleKey, moduleBuildResult.getData());
            }

            if (!allModulesWereBuilt)
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build one or more " + moduleGroupName + " modules.");

            return ProcessingResult.success(LogStatus.INFO, moduleGroupName + " modules were built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building " + moduleGroupName + " modules.", e);
        }
    }

    private boolean tryPlaceDefaultPreset(
        String moduleKey,
        LxBuildableInt<?> builder,
        boolean defaultPresetFallbackEnabled
    ) {
        try {
            if (!defaultPresetFallbackEnabled)
                return false;

            ProcessingResult<?> defaultPresetResult = builder.buildDefaultPreset();

            if (defaultPresetResult == null || !defaultPresetResult.getSuccess() || defaultPresetResult.getData() == null) {
                ProcessingResult.error(LogStatus.WARNING, "The module [" + moduleKey + "] failed to build and its default preset is not available.");
                return false;
            }

            ProcessingResult.success(LogStatus.WARNING, "The module [" + moduleKey + "] failed to build; fell back to the default preset.");
            placeBuiltModule(moduleKey, defaultPresetResult.getData());
            return true;
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building the default preset for the module [" + moduleKey + "].", e);
            return false;
        }
    }

    private void placeBuiltModule(
        String moduleKey,
        Object module
    ) {
        try {
            placeModuleByType(module);

            ProcessingResult.success(LogStatus.INFO, "The module [" + moduleKey + "] was set.");
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while placing module [" + moduleKey + "].", e);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> void placeModuleByType(
        T module
    ) {
        if (module == null)
            return;

        ModuleManager.getModuleRegistry().storeModule((Class<T>) module.getClass(), module);
    }

    // HTTP CLIENTS
    private void ensureHttpClientBuildersRegistered() {
        try {
            upsertRegisteredBuilder(DEFAULT_HTTP_CLIENT_KEY, new DefaultHttpClientBuilder());
            upsertRegisteredBuilder(CUSTOM_HTTP_CLIENT_KEY, new CustomHttpClientBuilder());
            upsertRegisteredBuilder(TRUST_EVERY_ONE_HTTP_CLIENT_KEY, new TrustEveryOneHttpClientBuilder());
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while registering HTTP client builders.", e);
        }
    }

    private String httpClientKey(
        HttpClientKind httpClientKind
    ) {
        switch (httpClientKind) {
            case CUSTOM:          return CUSTOM_HTTP_CLIENT_KEY;
            case TRUST_EVERY_ONE: return TRUST_EVERY_ONE_HTTP_CLIENT_KEY;
            default:              return DEFAULT_HTTP_CLIENT_KEY;
        }
    }

    private ProcessingResult<Boolean> buildHttpClient(
        HttpClientKind httpClientKind
    ) {
        try {
            ClientsModule clientsModule = ModuleManager.getClientsModule();
            String httpClientModuleName = fetchHttpClientModuleName(httpClientKind);

            if (clientsModule == null)
                return ProcessingResult.error(LogStatus.ERROR, "Cannot build " + httpClientModuleName + " because the CLIENTS_MODULE module is null.");

            if (!checkHttpClientBuildEnabled(clientsModule, httpClientKind)) {
                placeHttpClient(httpClientKind, null);
                return ProcessingResult.success(LogStatus.INFO, httpClientModuleName + " is not configured to be built.", true);
            }

            ProcessingResult<HttpClient> httpClientBuildResult = tryToBuildHttpClient(httpClientKind);

            if (!httpClientBuildResult.getSuccess())
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build " + httpClientModuleName + ".");

            placeHttpClient(httpClientKind, httpClientBuildResult.getData());
            return ProcessingResult.success(LogStatus.INFO, httpClientModuleName + " was built successfully.", true);
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building " + fetchHttpClientModuleName(httpClientKind) + ".", e);
        }
    }

    private String fetchHttpClientModuleName(
        HttpClientKind httpClientKind
    ) {
        switch (httpClientKind) {
            case CUSTOM:          return "CUSTOM_HTTP_CLIENT";
            case TRUST_EVERY_ONE: return "TRUST_EVERY_ONE_HTTP_CLIENT";
            default:              return "DEFAULT_HTTP_CLIENT";
        }
    }

    private boolean checkHttpClientBuildEnabled(
        ClientsModule clientsModule,
        HttpClientKind httpClientKind
    ) {
        switch (httpClientKind) {
            case CUSTOM:          return clientsModule.BUILD_CUSTOM_HTTP_CLIENT;
            case TRUST_EVERY_ONE: return clientsModule.BUILD_TRUST_EVERY_ONE_HTTP_CLIENT;
            default:              return clientsModule.BUILD_DEFAULT_HTTP_CLIENT;
        }
    }

    private ProcessingResult<HttpClient> tryToBuildHttpClient(
        HttpClientKind httpClientKind
    ) {
        try {
            ensureHttpClientBuildersRegistered();

            BuilderRegistry builderRegistry = ModuleManager.getBuilderRegistry();
            String builderKey = httpClientKey(httpClientKind);
            LxBuildableInt<?> builder = builderRegistry == null ? null : builderRegistry.getBuilder(builderKey);

            if (builder == null)
                return ProcessingResult.error(LogStatus.ERROR, "The builder [" + builderKey + "] is not registered.");

            ProcessingResult<?> httpClientBuildResult = builder.build();

            if (httpClientBuildResult == null ||
                !httpClientBuildResult.getSuccess() ||
                !(httpClientBuildResult.getData() instanceof HttpClient))
                return ProcessingResult.error(LogStatus.ERROR, "Failed to build " + fetchHttpClientModuleName(httpClientKind) + ".");

            return ProcessingResult.success(LogStatus.INFO, fetchHttpClientModuleName(httpClientKind) + " was built successfully.", (HttpClient) httpClientBuildResult.getData());
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while building " + fetchHttpClientModuleName(httpClientKind) + ".", e);
        }
    }

    // okhttp-http-clients s6 — rebuild displacement semantics. The
    // replace* swap returns the displaced client, which is then shut down
    // so a rebuild ($ rb-tools, bootstrap re-entry) never leaks the old
    // client's executor, dispatcher queue or connection pool — every
    // builder now produces an OkHttp-backed client owning all three.
    //
    // shutdownNow() — NOT shutdown() — is deliberate: a rebuild is an
    // abort/replacement context where graceful drain could wedge the
    // terminal command on a hung exchange, while shutdownNow() cancels
    // dispatcher calls immediately for BOTH the OkHttp adapter
    // (cancelAll + evictAll + executor shutdownNow) and legacy JDK/stub
    // clients. In-flight requests on the displaced client are cancelled —
    // acceptable and intended on rebuild; a sender that resolved the old
    // client keeps it for that send only (NetworkRequestSenderModule
    // resolves the preferred client per processing() call, and b-03's
    // stop() owns only the body-reader executor — orthogonal to this
    // slot swap).
    //
    // Concurrency: the swap and the shutdown are deliberately NOT
    // atomic — the old client is already unreachable once replace*
    // returns, which is the correct order. The synchronized
    // HttpClientModules.replace* guarantees each displaced client is
    // returned exactly once, so two concurrent rebuilds can never shut a
    // client down twice or leak one through the swap itself.
    //
    // A null build result (kind not configured) still displaces and
    // shuts down the old client — preserving the "not built -> slot
    // cleared" semantics while fixing the leak. First install
    // (previous == null) and same-instance re-place (previous == next)
    // never trigger a shutdown.
    private void placeHttpClient(
        HttpClientKind httpClientKind,
        HttpClient httpClient
    ) {
        HttpClient previous;
        switch (httpClientKind) {
            case CUSTOM:          previous = ModuleManager.replaceCustomHttpClient(httpClient); break;
            case TRUST_EVERY_ONE: previous = ModuleManager.replaceTrustEveryOneHttpClient(httpClient); break;
            default:              previous = ModuleManager.replaceDefaultHttpClient(httpClient); break;
        }

        if (previous != null && previous != httpClient)
            shutdownQuietly(previous);
    }

    // a shutdown failure must never fail the rebuild — WARNING only
    private static void shutdownQuietly(
        HttpClient httpClient
    ) {
        try {
            httpClient.shutdownNow();
        }
        catch (Throwable t) {
            ProcessingResult.error(LogStatus.WARNING, "Exception while shutting down the displaced HTTP client during rebuild.", t);
        }
    }

    // INTERNAL TYPES
    private static final class ModuleBuildEntry {

        private final String key;
        private final Class<?> moduleType;
        private final LxBuildableInt<?> builder;

        public ModuleBuildEntry(
            String key,
            Class<?> moduleType,
            LxBuildableInt<?> builder
        ) {
            this.key = key;
            this.moduleType = moduleType;
            this.builder = builder;
        }

        // GETTERS & SETTERS
        public String getKey() { return this.key; }
        public Class<?> getModuleType() { return this.moduleType; }
        public LxBuildableInt<?> getBuilder() { return this.builder; }

    }

    private static final class DefaultModuleInstanceFactory implements LxModuleFactoryInt<Object> {

        private final Class<?> moduleType;

        public DefaultModuleInstanceFactory(
            Class<?> moduleType
        ) {
            this.moduleType = moduleType;
        }

        public ProcessingResult<Object> create() {
            try {
                Object module = this.moduleType.getDeclaredConstructor().newInstance();

                return ProcessingResult.success(LogStatus.INFO, "Module [" + this.moduleType.getSimpleName() + "] instance was created.", module);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION, "Exception while creating module [" + this.moduleType.getName() + "] instance.", e);
            }
        }

    }

    private enum HttpClientKind {
        DEFAULT,
        CUSTOM,
        TRUST_EVERY_ONE
    }
}
