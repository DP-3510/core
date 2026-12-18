# Documentation Standards

Binding conventions for every page under `docs/`. The per-subsystem page skeleton
lives in [templates/subsystem-page.md](templates/subsystem-page.md); this file
defines the rules around it.

## Hard rules

1. **No invented behavior.** Every claim — defaults, env var names, command
   names, state transitions, error semantics — is verified against source before
   it is written. Unverifiable items are listed as open questions, never guessed.
2. **Real config defaults only.** Any documented default is copied from
   `core/src/main/java/io/github/dp3510/core/modules/*Module.java` and
   `builders/env/*` (and `builders/clients/`, `builders/loaders/` where the var
   is parsed there). Cite the source class in the page.
3. **`ProcessingResult` / error behavior is documented where relevant.** Pages
   for modules or commands that return `ProcessingResult` state the success /
   error / `LogStatus` semantics (`INFO`, `MESSAGE`, `WARNING`, `ERROR`,
   `SECURITY`, `EXCEPTION`, `CORE`) and what each outcome means for the caller.
4. **Every subsystem page links to its source package** (e.g.
   `io.github.dp3510.core.modules.execution`) and, where the surface is public,
   to the API page under `api/`.
5. **Markdown is canonical.** No HTML, no Javadoc-in-markdown duplication of
   source contracts — link to the interface page or the Javadoc instead.
6. **Mermaid for diagrams.** Architecture, lifecycle, execution, memory, module,
   network, and operations diagrams are Mermaid blocks embedded in the relevant
   page; every diagram is verified against the real wiring (state tables,
   `ModuleBuilderControllerModule` ordering, `ModuleManager` registries).

## Page metadata

Every page starts with an H1 title and ends with a footer line:

```markdown
**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-16
```

- `Last verified` names the doc line the page was checked against plus the date.
  Update it only when the page's claims were re-verified against source.
- Pages that describe behavior introduced in a specific version keep a
  `Since:` note next to the claim (existing `1.x` "since" tags in ported pages
  are preserved for history — see `docs/2.0.0/migration.md`).

## Voice and format

- American English, second person for guides ("you"), third person for
  reference pages.
- Tables for enumerations (env vars, commands, statuses); short paragraphs for
  rationale. Code blocks are `java`, `bash`, or `text` as appropriate and must
  be copy-paste runnable where the page claims they are.
- Relative links only inside `docs/`; links out of `docs/` go up with `../`
  (e.g. `../../RELEASING.md`).
- One canonical owner per fact: index pages link to the owner page instead of
  restating rules (precedent: `docs/2.0.0/conventions/`).

## Versioning

- Evergreen pages (top-level `architecture/ core/ api/ guides/ operations/
  testing/ reference/ development/`) describe the **current** development line
  and carry the `Last verified` marker.
- `docs/<version>/` trees are frozen snapshots of a release line; they are not
  edited after freeze except for link fixes.
- During the doc-03..doc-06 migration, pages are **copied** from `docs/2.0.0/`
  into the top-level tree — the `docs/2.0.0/` original stays frozen and
  unedited until the migration completes and the next release line is cut
  (see `MIGRATION_MAP.md` for the authoritative rule).
- When a page is superseded by a migration or rewrite, the old page is removed
  and inbound links are repointed — no "deprecated" stubs inside `docs/`.

## Validation

- Doc-05 adds a **blocking** CI check (D25): markdownlint, internal-link
  validation, and Mermaid syntax validation must pass. Until it lands, run a
  self-check before committing docs: no broken relative links, valid table
  syntax, fenced code blocks closed.

---

**Last verified:** 2.0.0-beta-01-SNAPSHOT — 2026-12-17
