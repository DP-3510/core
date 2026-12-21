# Maven latest-version research — 2026-12-11

Source: Maven Central `maven-metadata.xml` for each artifact plus `spring-boot-dependencies-4.2.0.pom`.

## Spring Boot BOM

- `org.springframework.boot:spring-boot-dependencies`
  - latest/release metadata: `4.2.0` (GA)
  - newer pre-releases exist only for the same line: `4.2.0-RC2`, `RC1`, `M2`, `M1`
  - managed versions inside `4.2.0`: `jackson-bom.version=3.1.8`, `junit-jupiter.version=6.1.3`, `spring-framework.version=7.1.0`, `maven-compiler-plugin.version=3.16.0`

## Direct dependencies

- `tools.jackson.core:jackson-databind`
  - latest GA: `3.3.0`
  - note: Boot `4.2.0` BOM manages Jackson `3.1.8`; reaching `3.3.0` requires a `jackson-bom` override/import after the Boot BOM so all Jackson 3 modules stay aligned.
- `org.junit.jupiter:junit-jupiter`
  - latest GA: `6.1.3` (same as Boot `4.2.0` manages)
  - newest published non-snapshot: `6.2.0-M1` (milestone, not GA)

## Explicit Maven plugins

| artifact | core now | SDK now | latest GA | newest published non-snapshot |
| --- | --- | --- | --- | --- |
| maven-enforcer-plugin | 3.7.0 | 3.4.1 | 3.7.0 | 3.7.0 |
| maven-resources-plugin | 3.5.0 | 3.3.1 | 3.5.0 | 4.0.0-beta-2 |
| maven-compiler-plugin | 3.16.0 | 3.11.0 | 3.16.0 | 4.0.0-beta-5 |
| maven-surefire-plugin | 3.6.1 | 3.6.1 | 3.6.1 | 3.6.1 |
| maven-jar-plugin | 3.5.1 | — | 3.5.1 | 4.0.0-beta-2 |
| jacoco-maven-plugin | 0.8.16 | 0.8.12 | 0.8.16 | 0.8.16 |
| central-publishing-maven-plugin | 0.12.0 | — | 0.12.0 | 0.12.0 |
| maven-source-plugin | 3.4.0 | — | 3.4.0 | 4.0.0-beta-1 |
| maven-javadoc-plugin | 3.12.0 | — | 3.12.0 | 3.12.0 |
| maven-gpg-plugin | 3.2.8 | — | 3.2.8 | 3.2.8 |

## Interpretation recorded for planning

- "Latest stable" is treated as latest GA for production/build stability.
- Newer Maven plugin `4.0.0-beta-*` and JUnit `6.2.0-M1` are pre-release; they are reported but not proposed unless the user explicitly approves pre-release builds.
- Proposed effective dependency refresh: Spring Boot `4.2.0` (unchanged), Jackson BOM override to `3.3.0`, JUnit stays Boot-managed `6.1.3` (latest GA), explicit plugin versions move to latest GA.
