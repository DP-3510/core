# Subsystem Page Template

Copy this skeleton for every subsystem/feature page. Delete sections that do not
apply, but never delete a **mandatory** section — write `N/A — <reason>` instead.
Rules: [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md).

```markdown
# <Subsystem name>

**Source:** `io.github.dp3510.core.<package>` — `<PrimaryClass>`
**API surface:** <links to api/ contract pages, or "internal — no public contract">
**Audience:** <consumers | operators | contributors>

## Purpose

<Mandatory. What the subsystem does, when it runs in the boot/runtime lifecycle,
and what problem it solves. Two to four sentences, verified against source.>

## Configuration

<Mandatory if the subsystem reads variables or builders; otherwise "N/A — no
configuration surface." One row per knob. Defaults MUST be copied from
`modules/*Module.java` / `builders/variables/*`, never guessed.>

| Variable / knob | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `EXAMPLE_MODULE_ENABLED` | `false` | 1.x | parsed in `builders/variables/...` |

## Usage

<Mandatory. Minimal working example (java/bash/text), then the common variants.
Code must be runnable-shaped — compilable against the real API.>

## Behavior notes

<Conditional-mandatory for modules/commands: `ProcessingResult` contract — what
success/error payloads mean, which `LogStatus` levels are emitted and when,
failure paths the caller must handle, thread-safety and side effects.>

## Diagrams

<Conditional. Mermaid block(s) for lifecycle/state/execution flows. Omit the
section only if the subsystem has no meaningful flow; doc-04 owns the standard
set (architecture/lifecycle/execution/memory/module/network/ops).>

```mermaid
flowchart LR
    A[Boot] --> B[Configured]
```

## Related

- <links to sibling pages, api/ contracts, arguments/ variable pages, source>

---

**Last verified:** <version> — <YYYY-MM-DD>
```
