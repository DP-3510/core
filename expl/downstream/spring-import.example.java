package your.app;
// java
// spring
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;
// core
import io.github.dp3510.core.setters.SslSetter;
// sdk
// own

@Import(SslSetter.class)
@SpringBootApplication
public class Application {
}

// Preferred integration: compile-time-safe @Import(SslSetter.class) above.
// If component scanning is used instead, the exact alternative is:
// @SpringBootApplication(scanBasePackages = {"your.app", "io.github.dp3510.core"})
