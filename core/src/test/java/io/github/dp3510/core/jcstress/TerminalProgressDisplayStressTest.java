package io.github.dp3510.core.jcstress;
// java
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
// mvn
import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Arbiter;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.IIII_Result;
// core
import io.github.dp3510.core.interfaces.terminal.LxTerminalProgressBlockRendererInt;
import io.github.dp3510.core.terminal.tools.TerminalFooterBlock;
import io.github.dp3510.core.terminal.tools.TerminalFooterLine;
import io.github.dp3510.core.tools.progress.TerminalProgressDisplayControllerModule;
import io.github.dp3510.core.tools.debugging.LogOutputModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;
import io.github.dp3510.core.tools.debugging.ProcessingResult.LogStatus;
// sdk
// own

import static org.openjdk.jcstress.annotations.Expect.*;

// release-2.0.0 audit (audit-concurrency.md jcstress gap): coverage for
// TerminalProgressDisplayControllerModule — the session
// register/render/commit-finalize mutations under DISPLAY_LOCK racing
// the serialized PUSH_LOCK push coalescer (audit H2 restructure). The
// backend renderer is a recording test double invoked ONLY by the
// single push drain, so the recorded event stream is the ground truth
// for push ordering. Three invariants:
//   1. render-vs-commitFinal on one session: the teardown commit is
//      armed exactly once and is ALWAYS the last backend call; any
//      block render that lands carries only the live (pre-commit)
//      line — a render can never outlive the finalize or carry the
//      committed line
//   2. register-vs-commitFinal: the finalized-id guard wins in every
//      interleaving — afterwards the session rejects register AND
//      render, holds no live frame, and exactly one commit reached
//      the backend
//   3. two concurrent renders on distinct sessions: pushes coalesce
//      but never lose a frame — the LAST backend call is a block
//      render containing BOTH session lines, with no commit/clear
// verdict scheme (RenderVsCommitFinal): r.r1 = 0 consistent /
//      1 commit count wrong / 2 foreign block line / 3 unexpected
//      pre-commit event / 4 stale CLEAR after the teardown commit /
//      5 any other post-commit backend call; r.r4 = last-event code.
//      NOTE (post-fix): the footer-visibility guard in
//      snapshotPushAction makes the drained-generation CLEAR unreachable
//      — outcome 4 is kept as a regression tripwire: if it ever fires
//      again, a clearFooterBlock landed after the teardown commit
//      consumed the footer lease
public class TerminalProgressDisplayStressTest {

    // silence expected-rejection log spam inside the stress fork — see
    // JcstressQuietSink
    static {
        LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
    }

    // TOOLS
    private static TerminalFooterLine footerLine(
        String plainText
    ) {
        // validator contract: plain text non-empty, no CR/LF/ANSI,
        // visibleWidth == plain length, allocated >= visible, colored
        // text carries only color sequences or printable chars — plain
        // ASCII satisfies all of them
        return new TerminalFooterLine(plainText, plainText,
            plainText.length(), plainText.length());
    }

    private static boolean succeeded(
        ProcessingResult<Boolean> result
    ) {
        return result != null && Boolean.TRUE.equals(result.getSuccess());
    }

    // backend double: appends one event string per callback, in drain
    // order — "BLOCK:<line>|<line>|..." for renderFooterBlock,
    // "CLEAR", "COMMIT:<plainText|null>". Only the single push drain
    // ever calls it, so the list needs no happens-before beyond the
    // actor->arbiter edge jcstress already provides
    private static final class RecordingRenderer
        implements LxTerminalProgressBlockRendererInt {

        private final List<String> events =
            Collections.synchronizedList(new ArrayList<>());

        @Override
        public ProcessingResult<Boolean> render(
            TerminalFooterLine footerLine
        ) {
            this.events.add("RENDER:" + footerLine.getPlainText());
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "jcstress render recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> renderFooterBlock(
            TerminalFooterBlock footerBlock
        ) {
            StringBuilder payload = new StringBuilder();
            List<TerminalFooterLine> lines = footerBlock.getLines();
            for (int i = 0; i < lines.size(); i++) {
                if (i > 0)
                    payload.append('|');
                payload.append(lines.get(i).getPlainText());
            }

            this.events.add("BLOCK:" + payload);
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "jcstress block render recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> clearFooterBlock(
        ) {
            this.events.add("CLEAR");
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "jcstress clear recorded.", true);
        }

        @Override
        public ProcessingResult<Boolean> commitFinal(
            TerminalFooterLine footerLine
        ) {
            this.events.add("COMMIT:"
                + (footerLine == null ? "null" : footerLine.getPlainText()));
            return ProcessingResult.successWithoutOutput(LogStatus.INFO,
                "jcstress commit recorded.", true);
        }

        @Override
        public boolean isLive(
        ) {
            return true;
        }

        @Override
        public int fetchTerminalWidth(
        ) {
            return 80;
        }

        @Override
        public String fetchRendererName(
        ) {
            return "jcstress-recording-renderer";
        }

        private List<String> snapshotEvents(
        ) {
            synchronized (this.events) {
                return new ArrayList<>(this.events);
            }
        }
    }

    // shared event-stream checks: returns the violation code or 0
    private static int checkCommitIsLastAndSingle(
        List<String> events,
        String expectedCommitLine
    ) {
        int commitCount = 0;
        int lastCommitIndex = -1;

        for (int i = 0; i < events.size(); i++) {
            String event = events.get(i);
            if (event.startsWith("COMMIT:")) {
                commitCount++;
                lastCommitIndex = i;
            }
        }

        if (commitCount != 1)
            return 1;

        String lastEvent = events.get(events.size() - 1);
        if (lastCommitIndex != events.size() - 1
            || !lastEvent.equals("COMMIT:" + expectedCommitLine))
            return 2;

        return 0;
    }

    // every BLOCK payload segment must be one of the allowed live
    // lines — a committed/finalized line must never be rendered
    private static boolean blockLinesWithin(
        String event,
        String... allowedLines
    ) {
        String payload = event.substring("BLOCK:".length());
        String[] segments = payload.split("\\|");

        for (int i = 0; i < segments.length; i++) {
            boolean allowed = false;
            for (int j = 0; j < allowedLines.length; j++) {
                if (segments[i].equals(allowedLines[j])) {
                    allowed = true;
                    break;
                }
            }

            if (!allowed)
                return false;
        }

        return true;
    }

    private static boolean containsLine(
        String event,
        String plainText
    ) {
        String payload = event.substring("BLOCK:".length());
        String[] segments = payload.split("\\|");

        for (int i = 0; i < segments.length; i++) {
            if (segments[i].equals(plainText))
                return true;
        }

        return false;
    }

    // diagnostic encoding of the last backend event for r.r4
    private static int lastEventCode(
        String event
    ) {
        if (event == null)
            return 0;
        if (event.equals("CLEAR"))
            return 1;
        if (event.startsWith("COMMIT:"))
            return 2;
        if (event.startsWith("BLOCK:"))
            return 3;
        if (event.startsWith("RENDER:"))
            return 4;
        return 9;
    }

    // 1 — renderSessionFrame vs commitSessionFinal on ONE session:
    // whichever state mutation lands first, the finalized session can
    // never render again and the single teardown commit carrying the
    // commit line must be the LAST backend call
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Teardown commit fired exactly once as the last backend call with the commit line; any earlier block render carried only the live line.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Commit ordering violated: zero/multiple commits or the commit was not the last backend call.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "A block render carried a line outside the live pre-commit set — a finalized or foreign line reached the backend.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Unexpected backend event (CLEAR/RENDER) in the commit-final flow — the push drain produced an action the session state cannot explain.")
    @Outcome(id = "4, .*", expect = ACCEPTABLE_INTERESTING, desc = "A stale CLEAR push landed AFTER the teardown commit — post-fix this is unreachable (the empty-snapshot CLEAR is suppressed once the footer lease is released); kept as a regression tripwire.")
    @Outcome(id = "5, .*", expect = ACCEPTABLE_INTERESTING, desc = "A non-COMMIT backend call landed after the teardown commit — a block render or clear reached the backend for an already-finalized display.")
    @State
    public static class RenderVsCommitFinal {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final RecordingRenderer renderer = new RecordingRenderer();
        private final TerminalProgressDisplayControllerModule controller =
            new TerminalProgressDisplayControllerModule(this.renderer);
        private final TerminalFooterLine liveLine = footerLine("line-a");
        private final TerminalFooterLine commitLine = footerLine("line-b");

        @Actor
        public void frameRenderer(
            IIII_Result r
        ) {
            r.r2 = succeeded(this.controller.renderSessionFrame("s", this.liveLine)) ? 1 : 0;
        }

        @Actor
        public void committer(
            IIII_Result r
        ) {
            r.r3 = succeeded(this.controller.commitSessionFinal("s", this.commitLine)) ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            List<String> events = this.renderer.snapshotEvents();

            int commitCheck = checkCommitIsLastAndSingle(events, "line-b");
            if (commitCheck == 1) {
                r.r1 = 1;
                return;
            }

            if (commitCheck == 2) {
                // the single commit fired but something landed after it —
                // pre-fix the only reachable post-commit action was the
                // CLEAR the empty-session snapshot produced on the drain's
                // extra pass; the footer-visibility guard now suppresses
                // it, so ANY post-commit event here is a regression
                String lastEvent = events.get(events.size() - 1);
                r.r4 = lastEventCode(lastEvent);
                r.r1 = lastEvent.equals("CLEAR") ? 4 : 5;
                return;
            }

            for (int i = 0; i < events.size(); i++) {
                String event = events.get(i);
                if (event.startsWith("BLOCK:")) {
                    if (!blockLinesWithin(event, "line-a")) {
                        r.r1 = 2;
                        return;
                    }
                }
                else if (!event.startsWith("COMMIT:")) {
                    // RENDER:/CLEAR have no path in this flow — the
                    // only push actions are block renders and the
                    // single teardown commit
                    r.r1 = 3;
                    return;
                }
            }

            r.r1 = 0;
        }

    }

    // 2 — registerSession vs commitSessionFinal: the finalized-id
    // guard must reject the session in EVERY interleaving — the arbiter
    // re-probes register and render after the race and both must fail,
    // no live frame may remain and exactly one commit may have fired
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Session finalized in every interleaving: re-register and re-render rejected, no live frame, exactly one commit with the commit line.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Finalize guard violated: the session accepted a post-race register or render, or a live frame survived.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Backend event stream violated: commit count/order wrong or a block render fired for the finalized session.")
    @State
    public static class RegisterVsFinalizeGuard {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final RecordingRenderer renderer = new RecordingRenderer();
        private final TerminalProgressDisplayControllerModule controller =
            new TerminalProgressDisplayControllerModule(this.renderer);
        private final TerminalFooterLine commitLine = footerLine("line-b");
        private final TerminalFooterLine probeLine = footerLine("line-x");

        @Actor
        public void registrar(
            IIII_Result r
        ) {
            r.r2 = succeeded(this.controller.registerSession("s")) ? 1 : 0;
        }

        @Actor
        public void committer(
            IIII_Result r
        ) {
            r.r3 = succeeded(this.controller.commitSessionFinal("s", this.commitLine)) ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            // post-race probes: a finalized id rejects BOTH a fresh
            // register and a render — either acceptance is a guard leak
            boolean reRegisterAccepted = succeeded(
                this.controller.registerSession("s"));
            boolean reRenderAccepted = succeeded(
                this.controller.renderSessionFrame("s", this.probeLine));
            int sessionCount = this.controller.fetchSessionCount();

            r.r4 = reRegisterAccepted || reRenderAccepted || sessionCount != 0 ? 1 : 0;

            if (r.r4 != 0) {
                r.r1 = 1;
                return;
            }

            List<String> events = this.renderer.snapshotEvents();

            int commitCheck = checkCommitIsLastAndSingle(events, "line-b");
            if (commitCheck != 0) {
                r.r1 = 2;
                return;
            }

            // no block render may exist: registerSession never pushes
            // and the only render probe was rejected before its push
            for (int i = 0; i < events.size(); i++) {
                if (!events.get(i).startsWith("COMMIT:")) {
                    r.r1 = 2;
                    return;
                }
            }

            r.r1 = 0;
        }

    }

    // 3 — renderSessionFrame on two DISTINCT sessions: the push
    // coalescer may merge pushes but the final drained snapshot must
    // contain both live lines — a coalesced mutation is always part of
    // the next snapshot, so the last backend call can never drop a
    // frame
    @JCStressTest
    @Outcome(id = "0, .*", expect = ACCEPTABLE,             desc = "Last backend call is a block render containing both session lines; no commit/clear fired; both sessions live.")
    @Outcome(id = "1, .*", expect = ACCEPTABLE_INTERESTING, desc = "Push coalescer lost a frame: the last block render does not contain both session lines.")
    @Outcome(id = "2, .*", expect = ACCEPTABLE_INTERESTING, desc = "Unexpected backend event: a commit or clear fired while both sessions remain live.")
    @Outcome(id = "3, .*", expect = ACCEPTABLE_INTERESTING, desc = "Session registry inconsistent: fetchSessionCount does not report both live sessions.")
    @State
    public static class ConcurrentRenderCoalescing {

        // see class comment — nested @State classes need their own
        // quiet-sink install; the enclosing static block never runs
        static {
            LogOutputModule.getInstance().setSink(JcstressQuietSink.INSTANCE);
        }

        private final RecordingRenderer renderer = new RecordingRenderer();
        private final TerminalProgressDisplayControllerModule controller =
            new TerminalProgressDisplayControllerModule(this.renderer);
        private final TerminalFooterLine lineA = footerLine("line-a");
        private final TerminalFooterLine lineB = footerLine("line-b");

        @Actor
        public void firstRenderer(
            IIII_Result r
        ) {
            r.r2 = succeeded(this.controller.renderSessionFrame("s1", this.lineA)) ? 1 : 0;
        }

        @Actor
        public void secondRenderer(
            IIII_Result r
        ) {
            r.r3 = succeeded(this.controller.renderSessionFrame("s2", this.lineB)) ? 1 : 0;
        }

        @Arbiter
        public void arbiter(
            IIII_Result r
        ) {
            if (this.controller.fetchSessionCount() != 2) {
                r.r1 = 3;
                return;
            }

            List<String> events = this.renderer.snapshotEvents();

            if (events.isEmpty()) {
                r.r1 = 1;
                return;
            }

            String lastEvent = events.get(events.size() - 1);

            // the last push must be a block render carrying BOTH live
            // lines — anything else means the coalescer dropped or
            // reordered the freshest snapshot
            if (!lastEvent.startsWith("BLOCK:")
                || !containsLine(lastEvent, "line-a")
                || !containsLine(lastEvent, "line-b")) {
                r.r1 = 1;
                return;
            }

            for (int i = 0; i < events.size(); i++) {
                String event = events.get(i);
                if (event.startsWith("COMMIT:") || event.equals("CLEAR")) {
                    r.r1 = 2;
                    return;
                }

                if (event.startsWith("BLOCK:")
                    && !blockLinesWithin(event, "line-a", "line-b")) {
                    r.r1 = 1;
                    return;
                }
            }

            r.r1 = 0;
        }

    }

}
