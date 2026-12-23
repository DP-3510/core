package consumer_example;
// java
// mvn
// core
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.core.RuntimeDegradedState;
import io.github.dp3510.core.interfaces.commands.LxCommandInt;
import io.github.dp3510.core.interfaces.environment.LxSecretStoreInt;
import io.github.dp3510.core.interfaces.execution.AdmissionContext;
import io.github.dp3510.core.interfaces.execution.AdmissionDecision;
import io.github.dp3510.core.interfaces.execution.LxAdmissionPolicyInt;
import io.github.dp3510.core.interfaces.runtime.LxDegradedModeInt;
import io.github.dp3510.core.interfaces.security.LxSecretHandleInt;
import io.github.dp3510.core.interfaces.terminal.LxSecretInputInt;
import io.github.dp3510.core.terminal.invocation.TerminalCommandInvocation;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

// lifecycle-hardening c-09 expl example — the consumer-facing runtime
// resilience surface (since 2.0.0):
//
// 1. LxDegradedModeInt / RuntimeDegradedState: read the degraded state
//    (NORMAL -> PRESSURE -> EMERGENCY) that backs
//    ModuleManager.isOutOfMemoryDetected(); L1/L2 may substitute their own
//    policy through the typed-module replace path.
//
// 2. LxAdmissionPolicyInt: the allocation-free admission verdict consulted
//    before queue slots/threads/dispatches are allocated. The example shows
//    the decorator pattern — wrap the seeded DefaultAdmissionPolicyModule
//    and re-register through ModuleManager.replaceModule.
//
// 3. LxSecretInputInt / writeSecret: the masked char[] secret-input lane.
//    SecretPromptCommand shows the command-author contract
//    (fetchSecretInputExpected/consumeSecretInputExpected) that routes the
//    NEXT awaited input line through the masked lane; readSecretDirectly
//    shows the programmatic consumer of ModuleManager.getSecretInput().
//
// Route-sink registration (LxLogRouterInt.registerRoute) is covered in
// expl/downstream/runtime-resilience-expectations.md — the pipeline router
// is owned inside LogOutputModule and is not a ModuleManager-registered
// module.
public class RuntimeResilienceExample {

    // 1 — OBSERVE degraded state. getState()/isDegraded() are
    // allocation-free volatile reads, safe on hot paths.
    public static RuntimeDegradedState printDegradedState() {
        LxDegradedModeInt degradedMode = ModuleManager.getDegradedMode();

        if (degradedMode == null)
            return null;   // controller not seeded (pre-bootstrap or custom build)

        RuntimeDegradedState state = degradedMode.getState();
        // state.isDegraded() == (state != NORMAL) — identical to the legacy
        // ModuleManager.isOutOfMemoryDetected() derivation once the
        // controller is registered.
        return state;
    }

    // 1b — SUBSTITUTE the degraded-mode policy (L1/L2). Upward transitions
    // are unauthenticated trusted-JVM hooks; downward transitions are
    // controller-only — a substitute that wants graded recovery must
    // implement the epoch-guarded probe discipline itself or delegate.
    //
    // ModuleManager.replaceModule(LxDegradedModeInt.class, myPolicy);

    // 2 — SUBSTITUTE the admission policy (decorator over the default).
    // evaluate/evaluateWithDefer MUST stay allocation-free, never log,
    // never do I/O and never throw into the caller — they run under real
    // heap exhaustion on every submit/dispatch path.
    public static boolean installLoggingAdmissionDecorator() {
        LxAdmissionPolicyInt previous = ModuleManager.getAdmissionPolicy();
        if (previous == null)
            return false;

        LxAdmissionPolicyInt decorator = new LxAdmissionPolicyInt() {
            @Override
            public String getPolicyId() {
                return "example-admission-decorator";
            }

            @Override
            public AdmissionDecision evaluate(AdmissionContext context) {
                // read-only observation only — never block, never allocate
                // beyond what the wrapped policy already does
                AdmissionDecision decision = previous.evaluate(context);
                return decision;
            }

            @Override
            public AdmissionDecision evaluateWithDefer(AdmissionContext context) {
                return previous.evaluateWithDefer(context);
            }

            @Override
            public ProcessingResult<Boolean> getLastPolicyFailure() {
                return previous.getLastPolicyFailure();
            }
        };

        return ModuleManager.replaceModule(LxAdmissionPolicyInt.class, decorator);
    }

    // 2b — manual admission probe (what the gates call internally).
    // ADMIT is a shared singleton; rejections are per-kind singletons —
    // compare with == or isAdmitted(), never construct your own verdict.
    public static boolean admitExampleWorkload() {
        LxAdmissionPolicyInt policy = ModuleManager.getAdmissionPolicy();
        if (policy == null)
            return true;   // policy absent -> gates treat as admit

        AdmissionDecision decision = policy.evaluate(
            AdmissionContext.snapshot(
                AdmissionContext.WORK_KIND_WORKLOAD,
                "example-workload",
                false               // controlPlane — caller-side classification only
            )
        );

        return decision.isAdmitted();
    }

    // 3a — PROGRAMMATIC secret read through the masked lane. The returned
    // char[] is caller-owned: wipe it after the last legitimate use.
    // isInteractiveSecretInputAvailable()==false means piped/non-TTY input —
    // fall back to the ordinary line path with a warning (documented
    // transient-String residual).
    public static char[] readSecretDirectly(char[] prompt, int maxLength) {
        LxSecretInputInt secretInput = ModuleManager.getSecretInput();
        if (secretInput == null || !secretInput.isInteractiveSecretInputAvailable())
            return null;

        ProcessingResult<char[]> result = secretInput.readSecret(prompt, maxLength);
        return result.getSuccess() ? result.getData() : null;
    }

    // 3b — COMMAND-AUTHOR contract: flag the NEXT awaited input line as
    // secret. The terminal input loop polls fetchSecretInputExpected()
    // before each line read; while it holds, the answer is collected via
    // the masked lane and delivered through writeSecret(char[]) — session
    // capture records only a "<secret>" marker. Set the flag immediately
    // BEFORE blocking on the secret read and clear it in
    // consumeSecretInputExpected() (the controller invokes that hook
    // automatically after a secret line is queued).
    public static final class SecretPromptCommand implements LxCommandInt {

        private volatile boolean pendingSecret;

        @Override
        public ProcessingResult<Boolean> processing(TerminalCommandInvocation invocation) {
            try {
                // ... render the prompt, then arm the secret lane and block
                // on the ordinary input read — the controller routes the
                // next line through writeSecret(char[]) while the flag holds
                this.pendingSecret = true;
                // String answer = readNextInputLineSomehow();  // masked on the lane
                return ProcessingResult.success(LogStatus.INFO, "Secret prompt completed.", true);
            }
            catch (Exception e) {
                return ProcessingResult.error(LogStatus.EXCEPTION,
                    "Exception while processing the secret prompt command.", e);
            }
            finally {
                this.pendingSecret = false;   // belt-and-braces; consumeSecretInputExpected is the primary clear
            }
        }

        @Override
        public boolean fetchInteractiveInput() {
            return true;   // this command reads stdin — REQUIRED since 2.0.0
        }

        @Override
        public boolean fetchSecretInputExpected() {
            return this.pendingSecret;
        }

        @Override
        public void consumeSecretInputExpected() {
            this.pendingSecret = false;
        }
    }

    // 3c — HANDLE-based secret crossing (c-07): open an LxSecretHandleInt
    // for material held across a scope longer than one callback (e.g. Vault
    // coordinates crossing the String-based HTTP boundary). The caller owns
    // the handle: copyTo into your own buffer, wipe the buffer, then
    // destroy() — destroy is idempotent.
    public static void useSecretHandleExample() {
        LxSecretStoreInt secretManager = ModuleManager.getSecretManager();
        if (secretManager == null)
            return;

        ProcessingResult<LxSecretHandleInt> handleResult =
            secretManager.openHandle("EXAMPLE_SECRET_KEY");
        if (!handleResult.getSuccess())
            return;

        LxSecretHandleInt handle = handleResult.getData();
        try {
            char[] buffer = new char[handle.length()];
            try {
                handle.copyTo(buffer);
                // ... use buffer; it is caller-owned — wipe when done
            }
            finally {
                java.util.Arrays.fill(buffer, '\0');
            }
        }
        finally {
            handle.destroy();
        }
    }
}
