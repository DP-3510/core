package io.github.dp3510.core.terminal.available_commands.status;
// java
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
// mvn
// own
import io.github.dp3510.core.interfaces.LxCommandInt;
import io.github.dp3510.core.main.CoreRuntimeStatus;
import io.github.dp3510.core.tools.Output;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

public class RuntimeStatusCommand implements LxCommandInt {

    @Override
    public void processing() {
        try {
            CoreRuntimeStatus status = CoreRuntimeStatus.capture();

            LinkedHashMap<String, Object> coreRows = new LinkedHashMap<>();
            coreRows.put("CORE_VERSION", status.CORE_VERSION);
            coreRows.put("CORE_AUTO_START", status.CORE_AUTO_START);
            coreRows.put("CORE_STATE", status.CORE_STATE);
            coreRows.put("CORE_STATE_MESSAGE", status.CORE_STATE_MESSAGE);
            coreRows.put("CREATED_AT", status.CREATED_AT);

            LinkedHashMap<String, Object> applicationRows = new LinkedHashMap<>();
            applicationRows.put("IS_APP_ACTIVE", status.IS_APP_ACTIVE);
            applicationRows.put("APP_NAME", status.APP_NAME);
            applicationRows.put("APP_VERSION", status.APP_VERSION);

            LinkedHashMap<String, Object> toolRows = new LinkedHashMap<>();
            toolRows.put("TERMINAL_AVAILABLE", status.TERMINAL_AVAILABLE);
            toolRows.put("TERMINAL_ENABLED", status.TERMINAL_ENABLED);
            toolRows.put("OBJECT_MAPPER_AVAILABLE", status.OBJECT_MAPPER_AVAILABLE);
            toolRows.put("SCANNER_AVAILABLE", status.SCANNER_AVAILABLE);

            LinkedHashMap<String, Object> clientRows = new LinkedHashMap<>();
            clientRows.put("CUSTOM_HTTP_CLIENT_AVAILABLE", status.CUSTOM_HTTP_CLIENT_AVAILABLE);
            clientRows.put("DEFAULT_HTTP_CLIENT_AVAILABLE", status.DEFAULT_HTTP_CLIENT_AVAILABLE);
            clientRows.put("TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE", status.TRUST_EVERY_ONE_HTTP_CLIENT_AVAILABLE);

            LinkedHashSet<String> typedModuleTypeNames = new LinkedHashSet<>();
            Iterator<Class<?>> typedModuleTypeIterator = status.TYPED_MODULE_TYPES.iterator();
            while (typedModuleTypeIterator.hasNext()) {
                typedModuleTypeNames.add(typedModuleTypeIterator.next().getName());
            }

            LinkedHashMap<String, Object> moduleRows = new LinkedHashMap<>();
            moduleRows.put("ADDITIONAL_MODULE_COUNT", status.ADDITIONAL_MODULE_COUNT);
            moduleRows.put("ADDITIONAL_MODULE_KEYS", status.ADDITIONAL_MODULE_KEYS);
            moduleRows.put("TYPED_MODULE_COUNT", status.TYPED_MODULE_COUNT);
            moduleRows.put("TYPED_MODULE_TYPES", typedModuleTypeNames);

            LinkedHashMap<String, Object> secretRows = new LinkedHashMap<>();
            secretRows.put("SECRET_COUNT", status.SECRET_COUNT);
            secretRows.put("SECRET_KEYS", status.SECRET_KEYS);

            LinkedHashMap<String, Object> outputRows = new LinkedHashMap<>();
            outputRows.put("Core", coreRows);
            outputRows.put("Application", applicationRows);
            outputRows.put("Runtime tools", toolRows);
            outputRows.put("HTTP clients", clientRows);
            outputRows.put("Modules", moduleRows);
            outputRows.put("Secrets", secretRows);

            Output.printSection("Core runtime status", outputRows);
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION, "Exception while processing [RuntimeStatusCommand].", e);
        }
    }
}
