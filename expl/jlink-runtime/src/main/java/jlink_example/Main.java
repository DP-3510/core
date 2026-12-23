package jlink_example;
// java
import java.util.Collections;
// mvn
// core
import io.github.dp3510.core.core.CoreBootstrapModule;
import io.github.dp3510.core.tools.EnvironmentModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
// sdk
// own

/**
 * Minimal bootstrap entry point for the jlink runtime image.
 *
 * Boots {@link CoreBootstrapModule} exactly like the canonical
 * consumer-maven example and prints a marker line the smoke script
 * asserts on. Intended to run under the stripped runtime:
 *
 *   target/jlink-runtime/bin/java -cp "app.jar:deps/*" jlink_example.Main
 */
public class Main {

    public static void main(
        String[] args
    ) {
        ProcessingResult<Boolean> bootstrapResult = CoreBootstrapModule.builder()
            .appVersion("jlink-runtime-example")
            .environment(EnvironmentModule.of(Collections.emptyMap()))
            .startTerminal(false)
            .build()
            .start();

        if (!bootstrapResult.getSuccess())
            System.exit(1);

        System.out.println("JLINK_RUNTIME_SMOKE_OK java=" + System.getProperty("java.version"));
    }
}
