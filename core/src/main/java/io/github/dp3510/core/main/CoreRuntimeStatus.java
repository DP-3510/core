package io.github.dp3510.core.main;
// java
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
// mvn
// own
import io.github.dp3510.core.configs.MainConfigurations;
import io.github.dp3510.core.lifecycle.CoreLifecycleState;
import io.github.dp3510.core.lifecycle.CoreLifecycleStatus;
import io.github.dp3510.core.secrets.SecretManager;
import io.github.dp3510.core.terminal.Terminal;

public final class CoreRuntimeStatus {

    public final ZonedDateTime CREATED_AT;

    public final String CORE_VERSION;
    public final boolean CORE_AUTO_START;
    public final CoreLifecycleState CORE_STATE;
    public final String CORE_STATE_MESSAGE;

    public final boolean IS_APP_ACTIVE;
    public final String APP_NAME;
    public final String APP_VERSION;

    public final boolean TERMINAL_AVAILABLE;
    public final boolean TERMINAL_ENABLED;
    public final boolean OBJECT_MAPPER_AVAILABLE;
    public final boolean SCANNER_AVAILABLE;

    public final boolean CUSTOM_HTTP_CLIENT_AVAILABLE;
    public final boolean DEFAULT_HTTP_CLIENT_AVAILABLE;
    public final boolean TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE;

    public final boolean MAIN_CONFIGURATIONS_AVAILABLE;
    public final boolean CORE_LIFECYCLE_STATUS_AVAILABLE;
    public final boolean SECRET_MANAGER_AVAILABLE;

    public final int ADDITIONAL_MODULE_COUNT;
    public final Set<String> ADDITIONAL_MODULE_KEYS;
    public final int TYPED_MODULE_COUNT;
    public final Set<Class<?>> TYPED_MODULE_TYPES;

    public final int SECRET_COUNT;
    public final Set<String> SECRET_KEYS;

    private CoreRuntimeStatus() {
        this.CREATED_AT = ZonedDateTime.now();

        MainConfigurations mainConfigurations = ModuleManager.getMainConfigurations();
        CoreLifecycleStatus lifecycleStatus = ModuleManager.getCoreLifecycleStatus();
        Terminal terminal = ModuleManager.getTerminal();
        SecretManager secretManager = ModuleManager.getSecretManager();

        this.MAIN_CONFIGURATIONS_AVAILABLE = mainConfigurations != null;
        this.CORE_LIFECYCLE_STATUS_AVAILABLE = lifecycleStatus != null;
        this.SECRET_MANAGER_AVAILABLE = secretManager != null;

        this.CORE_VERSION = mainConfigurations != null ? mainConfigurations.CORE_VERSION : "not-set";
        this.CORE_AUTO_START = mainConfigurations != null && mainConfigurations.CORE_AUTO_START;
        this.CORE_STATE = lifecycleStatus != null ? lifecycleStatus.getState() : null;
        this.CORE_STATE_MESSAGE = lifecycleStatus != null ? lifecycleStatus.getMessage() : "not-set";

        this.IS_APP_ACTIVE = mainConfigurations != null && mainConfigurations.IS_APP_ACTIVE;
        this.APP_NAME = mainConfigurations != null ? mainConfigurations.APP_NAME : "not-set";
        this.APP_VERSION = ModuleManager.getAppVersion();

        this.TERMINAL_AVAILABLE = terminal != null;
        this.TERMINAL_ENABLED = terminal != null && terminal.fetchTerminalEnabled();
        this.OBJECT_MAPPER_AVAILABLE = ModuleManager.getObjectMapper() != null;
        this.SCANNER_AVAILABLE = ModuleManager.getScanner() != null;

        this.CUSTOM_HTTP_CLIENT_AVAILABLE = ModuleManager.getCustomHttpClient() != null;
        this.DEFAULT_HTTP_CLIENT_AVAILABLE = ModuleManager.getDefaultHttpClient() != null;
        this.TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE = ModuleManager.getTrustEveryOneHttpClient() != null;

        this.ADDITIONAL_MODULE_KEYS = Collections.unmodifiableSet(new LinkedHashSet<>(ModuleManager.getAdditionalModulesKeySet()));
        this.ADDITIONAL_MODULE_COUNT = this.ADDITIONAL_MODULE_KEYS.size();
        this.TYPED_MODULE_TYPES = Collections.unmodifiableSet(new LinkedHashSet<>(ModuleManager.getTypedModuleTypes()));
        this.TYPED_MODULE_COUNT = this.TYPED_MODULE_TYPES.size();

        this.SECRET_KEYS = secretManager != null
            ? Collections.unmodifiableSet(new LinkedHashSet<>(secretManager.keySet()))
            : Collections.emptySet();
        this.SECRET_COUNT = this.SECRET_KEYS.size();
    }

    public static CoreRuntimeStatus capture() {
        return new CoreRuntimeStatus();
    }
}
