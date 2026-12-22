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
 * Immutable docs/help metadata declared by a {@code LxCommandInt} via
 * {@code fetchCommandDocs()}: optional {@code group} label for
 * registry-driven {@code help} listings, one-line
 * {@code shortDescription} (feeds the {@code help} listing table and
 * tab-completion right column), optional {@code longDescription},
 * ordered {@code args} specs, {@code examples} and {@code notes}.
 *
 * <p>{@code group} is a free-form grouping label consumed by
 * registry-driven {@code help} output; {@code null} resolves to the
 * default group {@value #DEFAULT_GROUP}. Built-in commands use groups
 * such as {@code Main}, {@code Status} and
 * {@code Modules & secrets management}.
 *
 * <p>Rendered by the {@code --help} meta flag and the registry-driven
 * {@code help} command. All list fields are copied on construction and
 * exposed as unmodifiable views; declaration order is preserved.
 *
 * @since 2.0.0-beta
 */
public final class TerminalCommandDocs {

    /** Group label applied when a command declares {@code null}. */
    public static final String DEFAULT_GROUP = "Application";

    // VARIABLES
    private final String GROUP;
    private final String SHORT_DESCRIPTION;
    private final String LONG_DESCRIPTION;
    private final List<TerminalCommandArgSpec> ARGS;
    private final List<String> EXAMPLES;
    private final List<String> NOTES;

    // CONSTRUCTORS
    public TerminalCommandDocs(
        String group,
        String shortDescription,
        String longDescription,
        List<TerminalCommandArgSpec> args,
        List<String> examples,
        List<String> notes
    ) {
        this.GROUP = group;
        this.SHORT_DESCRIPTION = shortDescription;
        this.LONG_DESCRIPTION = longDescription;
        this.ARGS = copySpecs(args);
        this.EXAMPLES = copyStrings(examples, "examples");
        this.NOTES = copyStrings(notes, "notes");
    }

    // FACTORIES
    /**
     * @param shortDescription one-line summary; used as the fallback
     *        description when a command declares no docs
     * @return docs with no args, examples or notes
     */
    public static TerminalCommandDocs empty(
        String shortDescription
    ) {
        return new TerminalCommandDocs(
            null,
            shortDescription,
            null,
            null,
            null,
            null
        );
    }

    /**
     * @param group grouping label for registry-driven {@code help};
     *        {@code null} resolves to {@link #DEFAULT_GROUP}
     * @param shortDescription one-line summary (never {@code null}
     *        expected; {@code null} is tolerated and rendered empty)
     * @param longDescription extended help text; may be {@code null}
     * @param args declared argument specs in declaration order; may be
     *        {@code null}
     * @param examples usage examples; may be {@code null}
     * @param notes additional notes; may be {@code null}
     * @return immutable docs object
     */
    public static TerminalCommandDocs of(
        String group,
        String shortDescription,
        String longDescription,
        List<TerminalCommandArgSpec> args,
        List<String> examples,
        List<String> notes
    ) {
        return new TerminalCommandDocs(
            group,
            shortDescription,
            longDescription,
            args,
            examples,
            notes
        );
    }

    // GETTERS
    /**
     * @return the declared group label, or {@link #DEFAULT_GROUP} when
     *         none was declared ({@code null} input resolves to the
     *         default — never {@code null})
     */
    public String fetchGroup() {
        return this.GROUP == null ? DEFAULT_GROUP : this.GROUP;
    }
    public String fetchShortDescription() { return this.SHORT_DESCRIPTION; }
    public String fetchLongDescription() { return this.LONG_DESCRIPTION; }
    public List<TerminalCommandArgSpec> fetchArgs() { return this.ARGS; }
    public List<String> fetchExamples() { return this.EXAMPLES; }
    public List<String> fetchNotes() { return this.NOTES; }

    // TOOLS
    private static List<TerminalCommandArgSpec> copySpecs(
        List<TerminalCommandArgSpec> args
    ) {
        try {
            if (args == null)
                return Collections.emptyList();

            return Collections.unmodifiableList(new ArrayList<>(args));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal command docs arguments.", e);
            return Collections.emptyList();
        }
    }

    private static List<String> copyStrings(
        List<String> values,
        String fieldName
    ) {
        try {
            if (values == null)
                return Collections.emptyList();

            return Collections.unmodifiableList(new ArrayList<>(values));
        }
        catch (Exception e) {
            ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while copying terminal command docs [" + fieldName + "].", e);
            return Collections.emptyList();
        }
    }
}
