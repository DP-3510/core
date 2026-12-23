package io.github.dp3510.core.terminal.engine.metaflags;
// java
import java.util.List;
// mvn
// own
import io.github.dp3510.core.interfaces.commands.LxTerminalMetaFlagInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagContext;
import io.github.dp3510.core.terminal.invocation.TerminalMetaFlagOutcome;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;

/**
 * Built-in {@code -y} meta flag (command-contract §1.5): marks the
 * pending invocation {@code approved=true} so the engine skips the
 * interactive approval prompt. May appear anywhere in the segment; it
 * is stripped from the arg stream before validation and never enters
 * the argument map.
 *
 * <p>The flag returns a CONTINUE outcome carrying a patched immutable
 * {@link TerminalCommandInvocation} copy — the original invocation is
 * never mutated (protocol §3 immutable-snapshot rule). The
 * {@code autoApproved} audit marker described by the engine spec has no
 * field on the landed invocation DTO; the auto-approval is recorded in
 * the {@link ProcessingResult} message and the engine-side meta-flag
 * controller observes which flag produced the approval.
 *
 * <p>Stateless and thread-safe; never throws.
 *
 * @since 2.0.0-beta
 */
public class YesApprovalMetaFlagModule implements LxTerminalMetaFlagInt {

    // CONSTANTS
    private static final List<String> META_FLAG_TOKENS = List.of("-y");

    // CONSTRUCTORS
    public YesApprovalMetaFlagModule(

    ) {

    }

    // LxTerminalMetaFlagInt
    @Override
    public List<String> fetchMetaFlagTokens() {
        return META_FLAG_TOKENS;
    }

    @Override
    public String fetchMetaFlagSyntax() {
        return "-y";
    }

    @Override
    public String fetchMetaFlagDescription() {
        return "Approves the command without an interactive approval prompt.";
    }

    @Override
    public boolean fetchMetaFlagTakesArguments() {
        return false;
    }

    @Override
    public ProcessingResult<TerminalMetaFlagOutcome> apply(
        TerminalCommandInvocation invocation,
        List<String> flagArguments,
        TerminalMetaFlagContext context
    ) {
        try {
            if (invocation == null)
                return ProcessingResult.success(LogStatus.WARNING,
                    "Meta flag [-y] applied without an invocation; continuing unchanged.",
                    TerminalMetaFlagOutcome.continueOutcome(null));

            TerminalCommandInvocation approvedInvocation =
                new TerminalCommandInvocation(
                    invocation.fetchInvocationId(),
                    invocation.fetchCommandName(),
                    invocation.fetchArguments(),
                    true,
                    invocation.fetchRawSegment(),
                    invocation.fetchMaskedSegment()
                );

            return ProcessingResult.success(LogStatus.MESSAGE,
                "Meta flag [-y] auto-approved invocation ["
                    + invocation.fetchInvocationId()
                    + "] for command [" + invocation.fetchCommandName() + "].",
                TerminalMetaFlagOutcome.continueOutcome(approvedInvocation));
        }
        catch (Exception e) {
            return ProcessingResult.error(LogStatus.EXCEPTION,
                "Exception while applying meta flag [-y].", e);
        }
    }
}
