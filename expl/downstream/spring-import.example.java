package your.app;
// java
// spring
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
// core
import io.github.dp3510.core.setters.SslSetterModule;
// sdk
// own

@Import(SslSetterModule.class)
@SpringBootApplication
public class Application {
}

// Preferred integration: compile-time-safe @Import(SslSetterModule.class) above.
// If component scanning is used instead, the exact alternative is:
// @SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
