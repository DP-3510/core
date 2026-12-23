# Onboarding: clone, build, test, run, first contribution

This page walks a new contributor from an empty machine to a verified local build
and a first pull request against `io.github.dp-3510:core`. Every command below is
copy-paste verified against this repository — the same commands CI runs in
[.github/workflows/ci.yml](../../.github/workflows/ci.yml) and
[CONTRIBUTING.md](../../CONTRIBUTING.md).

Core is a **Java 27 library** (the L0 runtime layer), not a standalone
application. The Maven project lives in the `core/` child directory of the clone
root; all commands run from the clone root unless noted otherwise.

## Prerequisites

| Requirement | Version | Enforced by |
|-------------|---------|-------------|
| JDK | Java 27 (`[27,)` per the Maven enforcer) | `core/pom.xml` `enforce-build-requirements` |
| Maven | 3.8 or newer | `core/pom.xml` `enforce-build-requirements` |
| Node.js | 22 | only needed for the documentation checks below |

## 1. Clone

```bash
git clone https://github.com/DP-3510/core.git
cd core
```

The repository is public under the Apache License, Version 2.0. Local build output under `core/target/` is
gitignored build output — never commit it.

## 2. Build and test

The canonical verification command — identical to the CI `verify` job:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

This compiles with `-Xlint:all -Werror`, runs the JUnit suite through Surefire,
and writes a JaCoCo coverage report to `core/target/site/jacoco/index.html`
(advisory only — no coverage thresholds, decision D21). To install the current
build into your local Maven repository for consumption by another project
(the released `2.0.x` already resolves from Maven Central):

```bash
mvn -B -ntp -f core/pom.xml clean install
```

## 3. Test tiers

The default `verify` run **excludes** tests tagged `@Tag("slow")`,
`@Tag("concurrency")`, and `@Tag("integration")` (Surefire `excludedGroups`,
default `slow,concurrency,integration` in `core/pom.xml`). Opt-in Maven profiles
re-include each tier:

| Profile | Runs |
|---------|------|
| `-Pslow-tests` | everything except `concurrency` + `integration` |
| `-Pconcurrency-tests` | everything except `slow` + `integration` |
| `-Pintegration-tests` | everything except `slow` + `concurrency` |
| `-Pall-tests` | the full unfiltered suite |

```bash
mvn -B -ntp -f core/pom.xml clean verify -Pall-tests
```

## 4. Optional quality gates

These profiles are **opt-in only** — they are not bound to the default
lifecycle, so plain `clean verify` never runs them:

| Profile | What it runs | Notes |
|---------|--------------|-------|
| `-Pbenchmarks` | JMH micro-benchmarks (`src/jmh/java`, six benchmark classes) | `mvn -f core/pom.xml -Pbenchmarks verify`; manual/nightly only, no CI gating or thresholds (D26) |
| `-Pmutation` | PIT mutation testing, default scope `io.github.dp3510.core.builders.env.modules.*` | `mvn -f core/pom.xml verify -Pmutation`; widen with `-Dpitest.targetClasses=`; report-only (D23) |
| `-Psecurity-scan` | OWASP dependency-check, `failBuildOnCVSS=7` | `mvn -f core/pom.xml verify -Psecurity-scan`; requires the `NVD_API_KEY` environment variable (D27) |

## 5. Run

Core is a library — there is no `core` server to start. To see it run, either:

- **Consume it from a small application.** Add the released artifact as a dependency
  (install core locally only when developing core itself) and bootstrap it; the worked example lives in
  [`docs/2.0.0/getting-started.md`](../guides/getting-started.md) (minimal
  `CoreBootstrapModule.builder()...start()` entry point).
- **Deploy through the Docker template.** `docker/java-27/` is a reusable
  template for a consuming application's container — copy each
  `*.env.example` to its real `*.env` counterpart before editing (see §6).
  Expectations and copy commands:
  [expl/docker/java-27-template-expectations.md](../../expl/docker/java-27-template-expectations.md)
  and [guides/integration/docker-java-27.md](../guides/integration/docker-java-27.md).

## 6. Configure

Runtime configuration is environment-variable driven: the `builders/env/*`
parsers read process environment variables with defaults from
`modules/*Module.java`. The complete knob list with real defaults is the
[configuration reference](../reference/configuration/README.md) (196 variables);
the Docker env-file workflow is:

```bash
cd docker/java-27
for file in core-env/*.env.example; do
    cp "$file" "${file%.example}"
done
```

Edit the copies — never the tracked `.example` files, and never commit real
`.env` files, secrets, tokens, or host-specific paths. `docker-compose.yml`
loads `core-env/{main,debugging,network,clients,vault,secrets,execution,performance}.env`.

## 7. Documentation checks

Docs are linted, link-checked, and Mermaid-validated by a **blocking** CI job
(decision D25). Before committing doc changes, run the same check locally:

```bash
npm ci --prefix tools/docs
bash tools/docs/check-docs.sh
```

This runs markdownlint, the internal link checker (`tools/docs/check-links.py`),
and the Mermaid syntax check (`tools/docs/check-mermaid.mjs`) over every
committable markdown file. New pages must follow
[DOCUMENTATION_STANDARDS.md](../DOCUMENTATION_STANDARDS.md) and, for
subsystem pages, [templates/subsystem-page.md](../templates/subsystem-page.md)
— including the `Last verified` footer.

## 8. First contribution

1. **Work on `dev`, never `main`.** This repository is public under the Apache
   License, Version 2.0 and all
   changes land on `dev` first; promotion to `main` happens only after the
   GitHub CI run on `dev` is green (see [AGENTS.md](../../AGENTS.md)). Branch
   your work from `dev`.
2. **Read the style rules first.** [STYLE_GUIDE.md](../../STYLE_GUIDE.md) is
   authoritative — `ProcessingResult<T>` returns, `LogStatus` semantics,
   validator placement, import sections, naming. Summary in
   [CONTRIBUTING.md](../../CONTRIBUTING.md).
3. **Keep changes small and split by concern** — implementation, tests, and
   docs in logically separate commits; commit messages are short capitalized
   English sentences ending with a period.
4. **Add or update tests** for behavior changes; keep them deterministic and
   free of real secrets.
5. **Verify before submitting:**

   ```bash
   git diff --check
   mvn -B -ntp -f core/pom.xml clean verify
   bash tools/docs/check-docs.sh   # if you touched docs/
   ```

6. **Report issues** per [CONTRIBUTING.md](../../CONTRIBUTING.md); security
   reports go through [SECURITY.md](../../SECURITY.md), not public issues.

## Related

- [versioning.md](versioning.md) — how this documentation tree is versioned
- [README.md](../README.md) — documentation index and reading order
- [reference/configuration/README.md](../reference/configuration/README.md) — all 196 env knobs with real defaults
- [core/environment-and-module-builders.md](../core/environment-and-module-builders.md) — the builder pattern behind §6
- [guides/getting-started.md](../guides/getting-started.md) — consumer quickstart
- [RELEASING.md](../../RELEASING.md) — maintainer-only release process (not part of contributing)

---

**Last verified:** 2.0.1 — 2026-12-23
