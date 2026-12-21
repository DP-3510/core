# Review — doc-02 (docs IA decision + template + migration map)

**Verdict: APPROVED** (r2; r1 CHANGES-NEEDED -> fix-cycle -> r2 APPROVED)

## r1 findings -> resolution verified r2
1. Move-vs-freeze contradiction RESOLVED: single COPY rule — pages copied to top-level tree, docs/2.0.0 frozen snapshot, reconcile at next release; consistent across MIGRATION_MAP.md + DOCUMENTATION_STANDARDS.md.
2. components/README.md -> absorbed by doc-03 api/+core/ index pages.
3. arguments/ uniform group-README convention stated.
4. Dead links -> HTML-comment known-violation marker for doc-05 link-check exclusion.
5. STYLE_GUIDE.md linking consistent.

## Advisory (dismissed)
docs/README.md:11 `plan/...` is inline code (repo-root path), not a markdown link; plan/ is gitignored so a relative link would 404 for consumers anyway. Non-issue.
