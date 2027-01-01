# Releasing core

This repository is prepared for Maven Central release readiness, but release publication is a manual
maintainer process. This document does not publish anything, does not contain credentials, and does
not authorize adding release automation.

## Current status

- The current development artifact is `io.github.dp-3510:core:2.1.1-SNAPSHOT` —
  the `2.1.0` line (env→var API rename, see
  [docs/guides/migration-2.1.0.md](docs/guides/migration-2.1.0.md)) was released
  on 2027-01-01: `v2.1.0` is tagged at merge commit `4552286` on `main` and the
  artifact is published on Maven Central. On the `2.0.x` line, `2.0.0`, `2.0.1`,
  and `2.0.2` are all published on Maven Central (`2.0.2` since 2026-12-24 — an
  earlier revision of this document incorrectly claimed it was never published;
  it resolves as a dependency).
- Provenance note for the record: the `v2.0.0` tag points to merge commit `acfba92`,
  while the published `2.0.0` artifact was built from `c98b10c`; the delta is a
  javadoc-only pom change, so the published jar content is identical. `v2.0.1` is
  tagged at its true release commit (`b259a42`), closing that provenance gap.
- `2.0.0`, `2.0.1`, `2.0.2`, and `2.1.0` are Maven Central publications: Central
  upload remains a manual maintainer process gated on the prerequisites below
  (all satisfied).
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

Signing assumes an interactive GPG agent/pinentry. For headless signing, use `--pinentry-mode loopback`
with `gpg.passphrase` supplied through the maintainer's private settings or environment — never commit
the passphrase.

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

For the current snapshot shape, expected local artifacts include (version follows `core/pom.xml` —
`2.1.0` at the time of this release):

```bash
test -f core/target/core-2.1.0.jar
test -f core/target/core-2.1.0-sources.jar
test -f core/target/core-2.1.0-javadoc.jar
```

Those artifact checks are a dry-run shape check only. Unsigned artifacts are not publishable release
artifacts.

### japicmp gate and the approved-2.1.0 override

The `release` profile arms the japicmp gate: `breakBuildOnBinaryIncompatibleModifications` and
`breakBuildOnSourceIncompatibleModifications` default to `false` on dev branches but are set to `true`
by `-Prelease`, so `mvn -Prelease verify` fails on any binary- or source-incompatible API drift versus
the baseline (the newest `v*` release tag via `japicmp-baseline.sh`).

The `2.1.0` release is the documented exception: its env→var API removals are explicitly approved
breaking changes recorded in `CHANGELOG.md`. For that release only, the maintainer override disables
the two break flags (plain `-D` properties — the command line wins over both the pom defaults and the
release-profile values):

```bash
mvn -B -ntp -f core/pom.xml -Prelease \
    -Djapicmp.breakBuildOnBinaryIncompatibleModifications=false \
    -Djapicmp.breakBuildOnSourceIncompatibleModifications=false \
    -Dgpg.skip=true clean verify
```

This override is legitimate ONLY for a release whose breaking changes are explicitly approved and
recorded in the changelog. It is not a way to silence an unplanned API break — japicmp still produces
its report either way. `2.1.0` has shipped (2027-01-01) and the overrides were dropped: the gate stays
armed, so any future binary/source-incompatible drift fails the release profile again.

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

## Cutting a release — the 2.1.0 precedent (completed 2027-01-01)

The `2.1.0` release was cut with this checklist and is now published on Maven
Central (`v2.1.0` tagged at merge commit `4552286` on `main`, portal-published
2027-01-01). The same procedure applies to future releases; a release whose
breaking changes are explicitly approved and recorded in `CHANGELOG.md` (like
`2.1.0`'s env→var removals) additionally passes the two
`-Djapicmp.breakBuildOn*IncompatibleModifications=false` overrides described in
"japicmp gate and the approved-2.1.0 override" above. Checklist, in order:

1. Bump `core/pom.xml` `<version>` from the current `-SNAPSHOT` to the release
   version (e.g. `2.1.1`).
2. Run the pre-release gates on the release commit:

   ```bash
   mvn -B -ntp -f core/pom.xml test
   mvn -B -ntp -f core/pom.xml -Pall-tests clean verify
   bash tools/docs/check-docs.sh
   ```

   then the unsigned release-shape validation WITH the japicmp override (the approved breaks would
   otherwise fail the gate — see "japicmp gate and the approved-2.1.0 override" above):

   ```bash
   mvn -B -ntp -f core/pom.xml -Prelease -Dgpg.skip=true \
       -Djapicmp.breakBuildOnBinaryIncompatibleModifications=false \
       -Djapicmp.breakBuildOnSourceIncompatibleModifications=false \
       clean verify
   ```

3. Commit the version bump (and any release-note finalization) on `main-dev`, open/merge per the
   normal review flow, then tag the release commit `v<version>` and push the tag.
4. Run the signed deploy:

   ```bash
   mvn -B -ntp -f core/pom.xml -Prelease clean deploy
   ```

   For `2.1.0` specifically, append the same two japicmp override properties — the release profile
   arms the break flags and the approved env→var removals would fail the build. (`-Dgpg.skip=true` is
   NOT used here: the real deploy must produce signatures.)
5. Review the uploaded deployment in the Central Portal and publish manually after portal validation
   (`autoPublish` is not configured).
6. Bump `core/pom.xml` `<version>` to the next `-SNAPSHOT` (e.g. `2.1.2-SNAPSHOT` or `2.2.0-SNAPSHOT`
   per the next-line decision) and commit on `main-dev`.
7. Re-arm the japicmp gate: with the release published, future `-Prelease` runs keep
   `breakBuildOn*IncompatibleModifications=true` and no override — any new incompatible drift fails
   the release profile again. (This was done after `2.1.0`: the overrides were dropped and the gate
   stayed armed.)

## Real future publication outline — outside this initiative

Only after explicit maintainer approval and completion of all prerequisites:

1. Reconfirm the migration, relocation, semantic-versioning, namespace, and git-history publication
   decisions for the release line.
2. Run the mandatory pre-release verification gate above on the release commit.
3. Configure real maintainer-controlled GPG and Central Portal credentials outside the repository.
4. Run a real signed build and deploy command such as:

   ```bash
   mvn -B -ntp -f core/pom.xml -Prelease clean deploy
   ```

   Releases with explicitly approved breaking changes (as `2.1.0`'s env→var removals were)
   additionally pass the two `-Djapicmp.breakBuildOn*IncompatibleModifications=false` overrides
   described above; all other releases run the armed gate.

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
