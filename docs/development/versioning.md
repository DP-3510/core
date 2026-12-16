# Documentation versioning

How the `docs/` tree is versioned, who keeps pages fresh, and what happens to
pages that fall behind. This page codifies the rules already stated in
[DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) §Versioning and
[MIGRATION_MAP.md](../MIGRATION_MAP.md); where they disagree, those two
files win and this page must be corrected.

## Two kinds of trees

| Tree | Meaning | Editable? |
|------|---------|-----------|
| Top-level `docs/{architecture,core,api,guides,operations,testing,reference,development}/` | **Evergreen** — describes the current development line (`2.0.0-beta-01-SNAPSHOT` today) | Yes — this is where documentation evolves |
| `docs/<version>/` (currently only [2.0.0/](../2.0.0/)) | **Frozen snapshot** of a release line | No — not edited after freeze except link fixes |

Evergreen pages carry a `**Last verified:** <version> — <YYYY-MM-DD>` footer.
Update the marker only when the page's claims were actually re-verified against
source; it is the freshness signal reviewers and the maintenance process rely on.

## Copy semantics during the doc-03..doc-06 migration

The migration from `docs/2.0.0/` into the top-level tree uses **copy, not move**:

1. doc-03..doc-06 copy each page into its target directory per
   [MIGRATION_MAP.md](../MIGRATION_MAP.md), adding the `Last verified`
   footer and checking it against
   [templates/subsystem-page.md](../templates/subsystem-page.md).
2. The `docs/2.0.0/` original stays **frozen and unedited** for the whole
   transition — moving pages out would strip them from the snapshot and break
   its internal links.
3. The top-level copy is the one that evolves; the `docs/2.0.0/` original is
   never edited.
4. `docs/2.0.0/` is **not deleted** by the migration.

## Release cuts

At the next release cut:

- the top-level evergreen tree becomes the documentation source for that
  release line;
- the corresponding `docs/<version>/` snapshot is produced from it;
- stale `docs/2.0.0/` copies are reconciled against the new snapshot —
  `docs/2.0.0/` remains as the point-in-time archive of the 2.0.0 line.

`docs/MIGRATION_MAP.md` is a transitional artifact: it is deleted when the
migration completes and inbound links are repointed.

## Stale pages and ownership

- A page is **stale** when its `Last verified` marker predates behavior changes
  it describes, or when source it cites no longer exists. Behavior-changing
  steps are responsible for updating the pages they affect in the same change —
  documentation drift is a defect, not a follow-up.
- When a page is superseded by a migration or rewrite, the old page is
  **removed** and inbound links are repointed — no "deprecated" stubs inside
  `docs/`.
- Freshness cadence, review ownership, and the quarterly audit process are
  owned by the docs maintenance process — see
  [maintenance.md](maintenance.md) (the stale-page list section in
  particular). Until that process existed, the `Last verified` footer plus
  the blocking doc CI (`tools/docs/check-docs.sh`) were the enforcement
  mechanism; they remain the objective gate.

## Related

- [DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) — binding page rules
- [MIGRATION_MAP.md](../MIGRATION_MAP.md) — per-page move map (transitional)
- [README.md](../README.md) — tree index and reading order
- [onboarding.md](onboarding.md) — contributor path that uses these rules
- [maintenance.md](maintenance.md) — freshness markers, stale-page list, audit cadence

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
