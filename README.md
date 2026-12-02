# core

`DP-3510-frameworks:core` is the L0 bootstrap library of the framework stack. It loads
environment-driven configuration, manages secrets, builds HTTP clients, wires SSL for Spring Boot,
hosts the interactive terminal, and provides shared logging/output tools for the layers above it.

## Requirements

- Java 21
- Maven

## Build and test

```bash
cd core
mvn clean test
mvn clean install
```

`mvn clean install` installs the `1.3.0-SNAPSHOT` artifact into the local Maven repository for
dependent SDKs and services.

## Documentation

The detailed project documentation lives in
[core/src/main/description](core/src/main/description/README.md):

- [Architecture](core/src/main/description/architecture/README.md)
- [Boot arguments](core/src/main/description/arguments/README.md)
- [Components](core/src/main/description/components/README.md)
- [Terminal CLI](core/src/main/description/terminal/README.md)
- [Integration guide](core/src/main/description/integration/README.md)
- [Known issues](core/src/main/description/known-issues.md)

## Output tools

`core.tools.Output` formats arrays, primitive arrays, collections, maps and application objects as
bounded, aligned trees. Built-in terminal commands use the same formatter for their configuration
sections. `ProcessingResult` can also append an explicit payload tree through its
`*WithDataOutput` factories.

```java
Output.print("values", values);
ProcessingResult.successWithDataOutput(LogStatus.MESSAGE, "Fetched values.", values);
```
