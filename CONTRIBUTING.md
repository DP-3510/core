# Contributing

## Requirements

- Java 21
- Maven 3.8+

## Build and test

```bash
cd core
mvn clean verify
```

The build enforces `-Xlint:all -Werror`, runs JUnit tests, and produces a JaCoCo coverage report at
`core/target/site/jacoco/index.html`.

## Development rules

- Keep the project Java 21 compatible.
- Preserve the DP-3510 coding style used in the existing source.
- Use `ProcessingResult<T>` for operational failures instead of throwing exceptions across module
  boundaries.
- Do not introduce a logging framework for core output unless the logging architecture is changed
  deliberately and documented.
- Do not print secrets, tokens, passwords, private keys, or secret-bearing objects.
- Add or update tests for behavior changes.
- Update documentation when behavior, configuration, commands, or public APIs change.
- Keep commits small and logically separated: implementation, integration/refactoring, tests, and
  documentation should not be mixed unnecessarily.

## Before submitting

1. Run `cd core && mvn clean verify`.
2. Check `git diff --check`.
3. Confirm documentation still matches behavior.
4. Confirm no secrets or environment-specific local files are included.

## Reporting issues

Include the core version, Java version, operating system, relevant configuration keys (never secret
values), expected behavior, actual behavior, and a minimal reproduction.
