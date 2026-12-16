# Documentation maintenance process

How the evergreen `docs/` tree is kept truthful over time: who reviews doc
changes, what the freshness markers mean and when a page counts as stale, how
the quarterly audit runs, and how this process consumes the
[guarantees registry](../testing/guarantees-registry.md). This page codifies
the operating rules; the binding page-format rules live in
[DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) and the
evergreen-vs-frozen tree rules in [versioning.md](versioning.md) — where they
disagree with this page, those files win and this page must be corrected.

## Scope

- "Maintenance" covers the **evergreen top-level `docs/` tree** only:
  `architecture/`, `core/`, `api/`, `guides/`, `operations/`, `testing/`,
  `reference/`, `development/`, `templates/`, plus the meta pages
  `docs/README.md`, `docs/MIGRATION_MAP.md`, and
  `docs/DOCUMENTATION_STANDARDS.md`.
- Frozen `docs/<version>/` snapshots (currently [2.0.0/](../2.0.0/))
  are **exempt** — they are point-in-time archives and are not edited after
  freeze except for link fixes (see [versioning.md](versioning.md)). A frozen
  page that still carries a `**Last verified:**` footer must keep it parseable,
  but footer presence and age are not enforced there.
- `docs/templates/` is exempt from footer/staleness enforcement: template
  pages carry the literal `<version> — <YYYY-MM-DD>` placeholder, not a real
  verification marker. The lint's exact exemption list lives in
  `tools/docs/check-freshness.py` and must stay mirrored on this page — an
  exemption is never added silently.

## Freshness markers

Every evergreen page ends with a `**Last verified:** <version> — <YYYY-MM-DD>`
footer per `DOCUMENTATION_STANDARDS.md`:

- `Last verified` names the doc line the page's claims were checked against
  plus the date. It is updated **only** when the page's claims were actually
  re-verified against source — never as a cosmetic touch.
- A behavior-changing change (code, config surface, commands) must update the
  pages it affects **in the same change**. Documentation drift is a defect,
  not a follow-up.
- Superseded pages are removed and inbound links repointed — there are no
  "deprecated" stubs inside `docs/`.

### Staleness thresholds

A page is flagged stale by the freshness lint when its `Last verified` marker
on an evergreen directory is older than:

| Threshold | Effect |
|-----------|--------|
| **180 days** | warning — the page enters the audit's stale-list candidates |
| **365 days** | failure — `check-docs.sh` exits non-zero until the page is re-verified or the marker is corrected |

Frozen `docs/<version>/` trees are exempt from all freshness rules — footer
presence and staleness — unconditionally; the one exception is that a frozen
page which *does* carry a `**Last verified:**` footer must still parse
(non-empty version + valid ISO date). `docs/templates/` is exempt entirely —
template files carry the literal `<version> — <YYYY-MM-DD>` placeholder, not
a real marker. The lint's exact exemption list is enumerated in
`tools/docs/check-freshness.py` and must stay mirrored on this page — an
exemption is never added silently.

The `FOOTER_PENDING_PREFIXES` baseline in `check-freshness.py` — the
documented escape hatch for in-flight migration directories whose pages do
not yet carry footers (a missing footer there reports `KNOWN-VIOLATION`,
non-failing, while present footers stay fully enforced) — was **emptied at
doc-08d reconciliation**: every doc-08a/b/c copy target was verified
footer-complete first. The list must stay empty; it is never extended
silently, and any future entry must be mirrored here and in
`tools/docs/README.md`.

## The blocking doc gate

`bash tools/docs/check-docs.sh` is the **required, blocking** documentation
gate — it runs as the `docs` job in `.github/workflows/ci.yml`:

1. `markdownlint-cli2` — style and structure lint (`.markdownlint-cli2.jsonc`).
2. `check-links.py` — internal relative-link and anchor resolution.
3. `check-mermaid.mjs` — ```mermaid fenced-block syntax via mermaid-cli.
4. `check-freshness.py` — footer presence/parse, the staleness thresholds
   above, and the guarantees-registry status-enum check (added by the doc-07b
   sub-step of this same process).

Any PR that touches `docs/**` (or adds markdown elsewhere in the repo) must
leave `check-docs.sh` green. There is no docs-only bypass — doc changes are
reviewed and gated like code changes.

## Review ownership

- Doc PRs go through the same maintainer review path as source changes.
  Reviewers check the page against
  [STYLE_GUIDE.md](../../STYLE_GUIDE.md) (repo rules),
  [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) (page
  rules), and this process page.
- The reviewer spot-verifies factual claims against current source: env vars
  vs `builders/env/*` literals, `$` commands vs command registrations, class
  names vs the post-rename tree, defaults vs `modules/*Module.java`.
- `check-docs.sh` green is a precondition for merge, not a substitute for
  review — the lint cannot detect a wrong-but-well-formed claim.

## Stale-page list ownership

- The **quarterly audit owns the stale list**: the set of pages whose
  `Last verified` marker predates behavior they describe, or whose cited
  source anchors no longer exist.
- Individual change steps never self-declare a page "stale" in a vacuum —
  they either fix the affected page in the same change or flag it through the
  audit.
- A page found stale is re-verified claim-by-claim against current source;
  only then is its `Last verified` marker advanced.

## Quarterly audit cadence

The audit runs once per quarter (or on demand before a release cut) and
produces a written audit note in the program's research/STATUS record. The
checklist:

1. **Blocking gate:** `bash tools/docs/check-docs.sh` — must be green,
   including the freshness stage.
2. **Stale-page sweep:** list evergreen pages by `Last verified` age
   (oldest first); spot re-verify the oldest pages against source; fold
   findings into the stale list.
3. **Guarantees-registry review:** audit
   [testing/guarantees-registry.md](../testing/guarantees-registry.md) —
   `partial` rows get a proving-test hunt or stay honestly `partial`;
   `documented-limitation` rows re-open only on new evidence (see below).
4. **IA drift check:** `docs/README.md` area statuses vs actual directories,
   `docs/MIGRATION_MAP.md` status column completeness, and reading-order
   validity.
5. **Output:** the audit note records findings; fixes land as normal reviewed
   doc PRs — an audit never edits pages silently.

## Guarantees-registry integration

[testing/guarantees-registry.md](../testing/guarantees-registry.md) is the
canonical guarantee→code→test map for this repository. The maintenance
process consumes it as follows:

- The registry's `Last verified` footer is its freshness anchor and is
  covered by the same staleness thresholds as every other evergreen page.
- Its `Status` column is restricted to the documented enum — `covered`,
  `partial`, `documented-limitation` — enforced by the freshness lint.
- `partial` and `documented-limitation` rows are **honest markers**:
  `partial` means thin or indirect coverage, `documented-limitation` means an
  accepted, recorded bound. Audits may upgrade a row **only** with new
  proving-test evidence — a `partial` is never silently upgraded to
  `covered`, and a `documented-limitation` is never quietly removed.
- The published page is canonical. The audit-depth research draft
  (`plan/external-audit/research/guarantees-registry.md`) carries claim IDs
  and `file:line` anchors for reviewers; `plan/` is a local artifact and is
  **never linked from `docs/`**.
- Registry updates follow the same review rules as any other doc change.

## Annotation conventions

- `uncommitted on dev` markers (e.g. status lines on pages describing
  in-flight work) are **true-while-uncommitted**: they describe the state of
  the working tree at authoring time, not a permanent property of the page.
- The publication sweep owns their removal when the initiative's commits
  land — recorded in the program's publication plan, not re-litigated per
  page.
- Do not proliferate ad-hoc status annotations. The sanctioned freshness
  signals are the `Last verified` footer and the guarantees-registry `Status`
  column; anything else must justify itself in review.

## Versioning interplay

Release-cut reconciliation — when the evergreen tree becomes a
`docs/<version>/` snapshot, when `docs/MIGRATION_MAP.md` is deleted, and how
stale `docs/2.0.0/` copies are reconciled — is owned by
[versioning.md](versioning.md). This page owns the ongoing cadence; that page
owns the cut mechanics.

## Related

- [versioning.md](versioning.md) — evergreen vs frozen trees, release cuts
- [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) — binding page rules
- [testing/guarantees-registry.md](../testing/guarantees-registry.md) — guarantee→test map
- [README.md](../README.md) — tree index and reading order
- [templates/subsystem-page.md](../templates/subsystem-page.md) — page skeleton
- [CONTRIBUTING.md](../../CONTRIBUTING.md) — contributor requirements
- `tools/docs/check-docs.sh` — the blocking gate (repo root)

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
