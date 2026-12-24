# Releasing core

This repository is prepared for Maven Central release readiness, but release publication is a manual
maintainer process. This document does not publish anything, does not contain credentials, and does
not authorize adding release automation.

## Current status

- The current artifact is `io.github.dp-3510:core:2.0.2` — source release
  (tag `v2.0.2`, GitHub release) proceeds independently; Maven Central
  publication is a pending manual deploy step and does not block the
  repository. `2.0.0` and `2.0.1` are published (2026-12-23); `2.0.2` is a
  test/build/docs-only patch with no production-code delta.
- Provenance note for the record: the `v2.0.0` tag points to merge commit `acfba92`,
  while the published `2.0.0` artifact was built from `c98b10c`; the delta is a
  javadoc-only pom change, so the published jar content is identical. `v2.0.1` is
  tagged at its true release commit (`b259a42`), closing that provenance gap.
- Both `2.0.0` and `2.0.1` are Maven Central publications: Central upload remains a
  manual maintainer process gated on the prerequisites below (all satisfied).
- This document does not publish anything, does not contain credentials, and does not authorize
  adding release automation.

## Maintainer prerequisites

Before any real release, the maintainer must complete these prerequisites outside the repository:

1. Verify ownership/control of the lowercase Maven Central namespace `io.github.dp-3510` in the
   Central Portal.
2. Create and protect a maintainer-controlled GPG signing key.
3. Distribute the public GPG key to a key server supported by Maven Central and confirm that Central
   can validate it.
4. Create a Central Portal user token for publishing.
5. Store credentials only in the maintainer's private Maven `settings.xml`, a private GPG keyring or
   agent, or another approved secret store. Never commit them to this repository, print them in CI
   logs, or paste them into documentation or issues.
6. Confirm the old-artifact distribution and relocation question in
   [docs/2.0.0/migration.md](docs/2.0.0/migration.md) before relying on the current version choice.

Credential shape example without secrets:

```xml
<settings>
    <servers>
        <server>
            <id>central</id>
            <username><!-- Central Portal token username --></username>
            <password><!-- Central Portal token password --></password>
        </server>
    </servers>
</settings>
```

The `central` server ID matches the `publishingServerId` configured in `core/pom.xml`. The example is
a shape only; it must not be committed with real values.

GPG credential shape without secrets:

- key identifier shape: `<GPG_KEY_ID>` or the maintainer's full fingerprint;
- private-key location: the maintainer's private GPG keyring or hardware/agent-backed key store;
- passphrase handling: interactive GPG agent/pinentry or an approved secret store, never a repository
  file, CI log, issue, or committed Maven settings example;
- public-key distribution: the exported public key only, never the private key.

GPG private-key material and passphrases are not repository content. Prefer the maintainer's normal
GPG keyring/agent or an approved secret store rather than placing plaintext passphrases in project
files.

## Release-time version decision

The release version decision has been made: `2.0.0` (non-SNAPSHOT), tagged `v2.0.0`. Maven Central
requires a non-SNAPSHOT version; the coordinated `2.0.0` development line shipped as the first
stable release.

The decision is defensible only as a pre-first-public-release/product decision: the development line
contains breaking coordinate, package, and dependency migrations, and strict semantic versioning
treats incompatible API changes as major-version changes for published consumers. Keeping the release
line at `2.0.x` must not be described as compatibility with old `DP-3510-frameworks:core` or `core.*`
consumers. If evidence later proves that old artifacts were publicly distributed, reconsider the
major version and relocation metadata before publication.

## Local validation before release

Run the normal verification from the repository root:

```bash
mvn -B -ntp -f core/pom.xml clean verify
```

Then run the unsigned release-shape validation:

```bash
mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true clean verify
```

The second command intentionally uses the `verify` phase, not `deploy`. It does not upload to Maven
Central. With `gpg.skip=true`, it validates compilation/tests plus source and Javadoc artifact
production without requiring GPG credentials. It does **not** validate real signatures, Central Portal
authentication, namespace ownership, upload behavior, or portal validation.

For the current snapshot shape, expected local artifacts include:

```bash
test -f core/target/core-2.0.2.jar
test -f core/target/core-2.0.2-sources.jar
test -f core/target/core-2.0.2-javadoc.jar
```

Those artifact checks are a dry-run shape check only. Unsigned artifacts are not publishable release
artifacts.

## Mandatory pre-release verification gate

Every real publication MUST pass this gate on the exact release commit before deploy:

1. Full unfiltered suite. The default `verify` run excludes the `@Tag("slow")`,
   `@Tag("concurrency")`, and `@Tag("integration")` tiers; `-Pall-tests` re-includes
   them:

   ```bash
   mvn -B -ntp -f core/pom.xml -Pall-tests clean verify
   ```

   A release candidate verified only by the default filtered suite is not
   release-verified — the excluded tiers carry the concurrency, integration, and
   long-running coverage required before publication.

2. Periodic jcstress execution for concurrency-sensitive components. The JCStress
   harness under `core/src/test/java/io/github/dp3510/core/jcstress/` compiles on
   every build but executes only via the opt-in `-Pjcstress` profile:

   ```bash
   mvn -B -ntp -f core/pom.xml verify -Pjcstress
   ```

   Policy: run a full pass before each minor/major release and after any change
   touching shared mutable state under `core/src/main` (locks, atomics, volatile
   fields, registry/token stores). An `INTERESTING` verdict is a real race finding
   to characterize, not a build failure — grading is reported, never gated. For a
   quick check, a smoke pass with reduced iterations is acceptable:
   `-Djcstress.iters=1 -Djcstress.time=50`.

## Real future publication outline — outside this initiative

Only after explicit maintainer approval and completion of all prerequisites:

1. Reconfirm the migration, relocation, semantic-versioning, namespace, and git-history publication
   decisions for `2.0.0`.
2. Run the mandatory pre-release verification gate above on the release commit.
3. Configure real maintainer-controlled GPG and Central Portal credentials outside the repository.
4. Run a real signed build and deploy command such as:

   ```bash
   mvn -B -ntp -f core/pom.xml -Prelease clean deploy
   ```

5. Because `autoPublish` is not configured in the current POM, review the uploaded deployment in the
   Central Portal and publish manually only after portal validation and maintainer review.
6. Record the exact version, commit, date, and validation evidence in the maintainer's release notes
   or approved operational records.

Do not run the real deploy command as a test. It is the publication boundary and uses real credentials.

## Artifact-content checklist

Before manual portal publication, inspect the produced artifacts and metadata. The expected shape is:

- main JAR;
- sources JAR;
- Javadoc JAR;
- `.asc` signatures in the real signed build;
- checksums generated for Central publication by the publishing flow;
- required POM metadata: name, description, URL, license, developer, and SCM;
- LICENSE/NOTICE inclusion expectations verified for the distributed artifacts;
- exactly the intended `Automatic-Module-Name: io.github.dp3510.core` manifest entry in the main JAR.

The unsigned `-Dgpg.skip=true` validation cannot satisfy the signature, checksum-upload, portal, or
immutability checks. It only reduces avoidable build-shape risk before credentials are involved.

## Immutability and rollback

Maven Central publication is immutable. Do not expect to edit, delete, or replace a published artifact
because a mistake is discovered later. Rollback means publishing a corrective later version and clearly
documenting the problem; it does not mean rewriting the original artifact.

## No automation or secrets in this repository

This initiative deliberately does not add a release workflow. Any future automation must separately
address secret storage, branch/tag protection, manual approval, namespace ownership, GPG key handling,
artifact inspection, portal review, and immutable-publication risk. Contributors must never commit real
tokens, passwords, private keys, GPG passphrases, key-export files, or secret-bearing `settings.xml`
files.
