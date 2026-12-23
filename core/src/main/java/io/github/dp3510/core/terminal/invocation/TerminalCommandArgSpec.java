package io.github.dp3510.core.terminal.invocation;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
// own
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Immutable declaration of one command argument: canonical kebab-case
 * {@code name}, accepted input {@code aliases} (e.g. {@code -n},
 * {@code --name}), {@code required}/{@code positional}/{@code sensitive}
 * flags, and human-readable {@code description}/{@code example} text.
 *
 * <p>{@code sensitive} marks arguments whose VALUES must be masked
 * everywhere they could be echoed: approval rendering,
 * {@code --change-args} echoes, {@code --help} examples, and the
 * session-capture {@code maskedSegment}. Commands declaring sensitive
 * args (e.g. {@code env-edit}'s value argument) rely on the engine and
 * capture paths honoring this flag — raw values must never reach logs
 * or session captures.
 *
 * <p>Feeds {@code --help} rendering, tab completion, approval rendering
 * and engine-side argument validation. The terminal never interprets
 * values — they stay raw strings; boolean-ish arguments use documented
 * {@code "true"}/{@code "false"}/{@code ""} conventions per command.
 *
 * <p>The {@code aliases} list is copied on construction and exposed as
 * an unmodifiable view; declaration order is preserved.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCommandArgSpec {

    // VARIABLES
    private final String NAME;
    private final List<String> ALIASES;
    private final boolean REQUIRED;
    private final boolean POSITIONAL;
    private final boolean SENSITIVE;
    private final String DESCRIPTION;
    private final String EXAMPLE;

    // CONSTRUCTORS
    public TerminalCommandArgSpec(
        String name,
        List<String> aliases,
        boolean required,
        boolean positional,
        boolean sensitive,
        String description,
        String example
    ) {
        this.NAME = name;
        this.ALIASES = copyAliases(aliases);
        this.REQUIRED = required;
        this.POSITIONAL = positional;
        this.SENSITIVE = sensitive;
        this.DESCRIPTION = description;
        this.EXAMPLE = example;
    }

    // GETTERS
    public String fetchName() { return this.NAME; }
    public List<String> fetchAliases() { return this.ALIASES; }
    public boolean fetchRequired() { return this.REQUIRED; }
    public boolean fetchPositional() { return this.POSITIONAL; }
    /**
     * @return {@code true} when this argument's VALUE must be masked in
     *         approval rendering, {@code --change-args} echoes,
     *         {@code --help} examples, and the session-capture
     *         {@code maskedSegment}; the obligation is on every consumer
     *         of this spec — sensitive values never reach logs or
     *         captures unmasked
     */
    public boolean fetchSensitive() { return this.SENSITIVE; }
    public String fetchDescription() { return this.DESCRIPTION; }
    public String fetchExample() { return this.EXAMPLE; }

    // TOOLS
    private static List<String> copyAliases(
        List<String> aliases
    ) {
        try {
            if (aliases == null)
                return Collections.emptyList();

            return Collections.unmodifiableList(new ArrayList<>(aliases));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal command argument aliases.", e);
            return Collections.emptyList();
        }
    }
}
