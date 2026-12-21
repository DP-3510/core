# REVIEW — op-04

VERDICT: APPROVED

- InterruptibleInputStream: wait/notify under INPUT_LOCK, spurious-wakeup
  safe, wait(50) bounded no busy-spin, close idempotent (does not close
  source), reopen resets only the flag — correct.
- TerminalInputStream wraps all reads; no bypass. Terminal.stop() closes
  the right stream in both modes; restart reopens correctly.
- Tradeoff accepted: real EOF now polls until stop() — stop() is the
  shutdown contract.
- Tests assert real thread termination in both modes; state restored.
- Non-blocking: reopen() doesn't reset half-line buffer state; stop()
  logs ERROR "Terminal input stream was closed" (pre-existing path);
  footer erase lazy on next write (pre-existing).
