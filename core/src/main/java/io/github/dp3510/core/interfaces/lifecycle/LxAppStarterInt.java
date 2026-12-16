package io.github.dp3510.core.interfaces.lifecycle;
// java
// mvn
// own

/**
 * Application starter contract: the top-level entry point that boots the
 * layered core (L0 {@code CoreStarter} -&gt; L1 SDK -&gt; L2 service).
 *
 * <p>Each starter's {@link #processing()} first starts the lower layer and
 * then adds its own modules. The method returns {@code void} and reports
 * progress through the logging/terminal infrastructure rather than
 * {@link io.github.dp3510.core.tools.debugging.ProcessingResult}.
 *
 * @since 1.5.0
 */
public interface LxAppStarterInt {

    /**
     * Starts this application layer and everything below it.
     */
    public void processing();
}
