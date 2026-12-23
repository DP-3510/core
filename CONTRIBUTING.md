# Contributing

Thank you for contributing to core. This repository is a Java 27 library project with a nested Maven
project in `core/`.

The authoritative repository-local coding rules are in [STYLE_GUIDE.md](STYLE_GUIDE.md). Read that
guide before changing production code; pull requests should not depend on private tooling or
machine-specific configuration to be understandable or reproducible.

## Requirements

- Java 27
- Maven 3.8 or newer

## Build and test

Run the canonical verification command from the repository root:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

The build enforces `-Xlint:all -Werror`, runs JUnit tests, and produces a JaCoCo coverage report at
`core/target/site/jacoco/index.html`.

For a local snapshot installation, use:

```bash
mvn -B -ntp -f core/pom.xml clean install
```

## Coding style

The full rules and examples are in [STYLE_GUIDE.md](STYLE_GUIDE.md). The most important expectations
are:

1. Operational production methods return `ProcessingResult<T>` and callers check `getSuccess()` before
   using `getData()`.
2. Operational failures are reported through `ProcessingResult` instead of being thrown across module
   boundaries. Use the established `LogStatus` values and clear English messages ending with a period.
3. Public operational methods validate input through validator methods that log the concrete failure;
   the caller then returns a higher-level failure such as `"Wrong input args."`.
4. Formatting uses four spaces, LF line endings, same-line opening braces, `catch`/`else` on a new
   line, one parameter per line in multi-line signatures, and no wildcard imports in new code.
5. Import sections remain ordered as `// java`, `// mvn` or `// spring`, `// core`, `// sdk`, and
   `// own`, even when empty. In this repository, core's own packages belong under `// own`.
6. Class sections follow the fixed hierarchy `// VARIABLES` -> `// CONSTRUCTORS` ->
   `// GETTERS & SETTERS` -> `// VALIDATORS` -> functional sections. Validators are placed immediately
   after getters/setters and before all other functions.
7. Use `// WRITE` only for genuine CRUD write-operation sections in a read/write/delete structure. Use
   `// IMPL` for general implementation or operational sections, including non-CRUD I/O such as console,
   stream, terminal, queue, protocol, or orchestration behavior.
8. Follow the established naming conventions and preserve existing public identifiers exactly, including
   historical misspellings, unless a deliberate API-breaking change has been approved and documented.
9. Do not introduce restricted production idioms listed in the style guide, including Javadoc comments,
   Lombok, records, `var`, streams, lambdas, unnecessary `Optional`, broad enhanced-for conversion, or
   checked `throws` across operational boundaries.
10. Tests may use normal JUnit idioms, assertions, lifecycle annotations, and `throws` declarations, but
    they keep the ordered import-section headers.

## Tests and documentation

- Add or update tests for behavior changes.
- Keep tests deterministic and independent of private infrastructure.
- Use dummy or placeholder values for credential-shaped inputs; never use real secrets.
- Update documentation when behavior, configuration, commands, public APIs, platform support, or
  compatibility expectations change.
- Documentation changes must keep `bash tools/docs/check-docs.sh` green (markdownlint, internal-link
  and Mermaid checks, and the freshness lint) and follow the maintenance process in
  [docs/development/maintenance.md](docs/development/maintenance.md) — freshness markers, review
  ownership, and the quarterly audit cadence.
- Keep usage examples neutral and repository-local. Do not use private machine paths or private service
  names as examples.

## Secrets and local files

Never commit or print secrets, tokens, passwords, private keys, secret-bearing objects, real runtime
environment files, or environment-specific local files. Use placeholders in documentation and tests.
Generated build output under `core/target/` is local build output, not contribution content.

## Release process

Release publication is a maintainer-only manual process and is outside normal contributor pull
requests. See [RELEASING.md](RELEASING.md). Do not add real credentials, signing keys, upload tokens,
or unapproved release automation to the repository.

## Change scope and commits

Keep changes small and logically separated. Implementation, integration or refactoring, tests, and
documentation should not be mixed unnecessarily. Do not sweep unrelated cleanup, generated files, local
operational notes, or machine-specific files into a contribution.

## Before submitting

1. Run `mvn -B -ntp -f core/pom.xml clean verify` from the repository root.
2. Run `git diff --check` and correct whitespace errors.
3. Confirm the style-guide requirements above.
4. Confirm documentation still matches behavior.
5. Confirm no secrets, real environment files, private machine paths, or environment-specific local
   files are included.

## Reporting issues

Include the core version, Java version, operating system, relevant configuration keys (never secret
values), expected behavior, actual behavior, and a minimal reproduction. For security-sensitive reports,
use the process in [SECURITY.md](SECURITY.md) instead of opening a public issue with sensitive details.
