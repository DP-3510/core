# Releasing core

This repository is prepared for Maven Central release readiness, but release publication is a manual
maintainer process. This document does not publish anything, does not contain credentials, and does
not authorize adding release automation.

## Current status

- The current artifact is `io.github.dp-3510:core:2.0.0-beta-01-SNAPSHOT`.
- `2.0.0-beta-01-SNAPSHOT` is a development snapshot. It is not a Maven Central release version and is not
  available as a published Maven Central release.
- This initiative prepares metadata, documentation, build shape, and local validation guidance only.
- No real Maven Central publication, credential use, GPG signing, upload, tag, or automated release
  workflow is part of the current initiative.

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

Maven Central requires a non-SNAPSHOT version. This initiative does not make that decision and does
not edit the POM version for release.

If the current line is released without a further product/version decision, the expected first release
follows the coordinated `2.0.0-beta-01-SNAPSHOT` development line — for example `2.0.0-beta-01` or a
later `2.0.0` — after which development should move to a new snapshot according to the maintainer's
version policy. That expectation is not a release promise.

The decision must be explicit because the current development line contains breaking coordinate,
package, and dependency migrations while using coordinated snapshot `2.0.0-beta-01-SNAPSHOT`. Strict
semantic versioning treats incompatible API changes as major-version changes for published consumers.
Keeping the release line at `2.0.x` can therefore be defended only as a pre-first-public-release/product
decision, and even then it must not be described as compatibility with old `DP-3510-frameworks:core`
or `core.*` consumers.
If evidence later proves that old artifacts were publicly distributed, reconsider the major version
and relocation metadata before release.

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
test -f core/target/core-2.0.0-beta-01-SNAPSHOT.jar
test -f core/target/core-2.0.0-beta-01-SNAPSHOT-sources.jar
test -f core/target/core-2.0.0-beta-01-SNAPSHOT-javadoc.jar
```

Those artifact checks are a dry-run shape check only. Unsigned artifacts are not publishable release
artifacts.

## Real future publication outline — outside this initiative

Only after explicit maintainer approval and completion of all prerequisites:

1. Decide and set a non-SNAPSHOT release version in `core/pom.xml`.
2. Update `CHANGELOG.md` with truthful release notes and the release date only when the release is
   actually being made.
3. Reconfirm the migration, relocation, semantic-versioning, namespace, and git-history publication
   decisions.
4. Run full local verification.
5. Configure real maintainer-controlled GPG and Central Portal credentials outside the repository.
6. Run a real signed build and deploy command such as:

   ```bash
   mvn -B -ntp -f core/pom.xml -Prelease clean deploy
   ```

7. Because `autoPublish` is not configured in the current POM, review the uploaded deployment in the
   Central Portal and publish manually only after portal validation and maintainer review.
8. Record the exact version, commit, date, and validation evidence in the maintainer's release notes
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
