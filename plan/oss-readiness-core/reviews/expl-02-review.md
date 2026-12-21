# expl-02 independent review

- step: `expl-02` — Create downstream integration examples and consumer skeleton
- stage: expl
- review round: 1
- date: 2026-12-10
- reviewer: devin-reviewer (independent)

## Verdict

CHANGES_REQUESTED

The seven artifacts themselves pass the substantive coordinate, package, consumer-bootstrap, build, dependency-tree, secret-hygiene, downstream-nonmodification, and git-boundary checks. Approval is nevertheless blocked by an execution/evidence-boundary violation: `expl-01` was started in the same cumulative worktree while `expl-02` artifact correction and validation were still underway. No isolated worktree was used, and no explicit user-approved parallelization deviation for that overlap is recorded. The approved plan requires serialized step execution unless isolated worktrees preserve step evidence (`sections/verification-publication-steps.md:1179-1191`). The evidence itself records concurrent `expl-01` work, so the requested no-overlap condition is not met even though the artifact write sets are disjoint.

This review made no implementation edit, commit, staging, push, publication, or downstream edit.

## Passing substantive verification

| Check | Result |
| --- | --- |
| Exact artifact set | PASS — independent scan of `expl/downstream`, `expl/docker`, and `expl/consumer-maven` outside ignored `target/` output found exactly the seven approved files and no extras. All seven live files are byte-identical to the `after/` evidence copies and `after-manifest.txt` hashes. |
| `expl-03` overlap | PASS — `expl/README.md` remains absent. |
| Beta coordinate | PASS — `integration-expectations.md:4`, `integration-expectations.md:25`, `maven-dependency.example.xml:2-5`, and `consumer-maven/pom.xml:25-28` use exactly `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`. This matches the approved `ver-01` beta amendment. |
| Package/Spring integration | PASS — active imports use `io.github.dp3510.core.*`; `@Import(SslSetter.class)` is preferred at `spring-import.example.java:7-12` and `integration-expectations.md:75-86`; both scan alternatives use exactly `io.github.dp3510.core`. No old active `import core.` or old-FQCN use exists. The only `DP-3510-frameworks:core` mention is the explicit mixed-artifact warning at `integration-expectations.md:107-116`. |
| Docker expectations | PASS — `java-21-template-expectations.md:30-51` gives exact `.example` copy guidance and prohibits committing real env files/secrets; `:53-75` covers Java 21, `docker_subnet`, variable-driven paths, TTY/stdin, and JAR placement expectations. |
| Consumer in-memory bootstrap | PASS — `CoreBootstrapConsumerTest.java:18-25` injects `Environment.of(Collections.emptyMap())`, sets `.startTerminal(false)`, and asserts `bootstrapResult.getSuccess()`. `Environment.of(...)` is a real in-memory immutable map factory (`core/src/main/java/io/github/dp3510/core/tools/Environment.java:27-34`), and `CoreBootstrap` passes that environment into `CoreStarter`. |
| Consumer project shape | PASS — `consumer-maven/pom.xml:16-35` uses Java release 21, JUnit `6.1.3`, and the beta core dependency; `:46-53` uses Surefire `3.6.1`. The consumer contains no Spring, Vault, MongoDB, secret marker, host-specific path, or `.startTerminal(true)`. |
| Core install | PASS — reviewer independently reran `mvn -B -ntp -f core/pom.xml clean install`: exit 0, `Tests run: 115, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`, and local installation of `io.github.dp-3510:core:1.5.0-beta-01-SNAPSHOT`. |
| Consumer verify | PASS — reviewer independently reran `mvn -B -ntp -f expl/consumer-maven/pom.xml clean verify`: exit 0, `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0`, `BUILD SUCCESS`. |
| Consumer dependency tree | PASS — reviewer independently reran `dependency:tree`; it exactly matched `consumer-maven-dependency-tree.txt`, with one `io.github.dp-3510:core:jar:1.5.0-beta-01-SNAPSHOT:compile`, JUnit `6.1.3`, zero `DP-3510-frameworks:core`, and zero Spring/Vault/MongoDB artifact lines. The separate consumer POM proves binary local-artifact consumption rather than same-reactor source consumption. |
| Secrets/public hygiene | PASS — reviewer scans of the seven artifacts found no private-key material, token/password assignments, `/home/`, `/Users/`, or `/srv/docker-fs`, and no consumer Vault/MongoDB/Spring requirement; Vault/MongoDB wording is explanatory exclusion/alignment prose, while Spring matches are only the intended downstream example/documentation. No env-like file content is copied in the evidence. |
| Downstream nonmodification | PASS — reviewer recomputed the twelve downstream SDK/infra-plane source hashes; all match `downstream-nonmodification.txt`, and downstream git status shows only the pre-existing approved `ver-01` modifications. |
| Evidence consistency | PASS for internal consistency — all 42 rows in `evidence-files-manifest.txt` validate (`evidence-files.txt`/manifest self-exclusion aside), `step.diff` reproduces byte-exactly at SHA-256 `7d34b86958a22ab76cc6ed2c3560d6d8009f3ca46bee6dec8a490421271de043` with diff exit 1 and empty stderr, required exit files are zero, and no env-like evidence copies exist. |
| Git boundary | PASS — HEAD remains `9a065f10e0924ea13d75ef4ffbc3db409529f2ca`; the cached and tracked diffs are empty; `git diff --check` exits 0; reflog shows no expl-02 commit; no staging, push, or publication occurred. |

## Blocking finding

### Same-worktree `expl-01` overlap is explicitly present and is not an approved isolated/serialized exception

- `acceptance-mapping.md:20` states that concurrent `expl-01` work created environment/Vault paths during the `expl-02` implementation window. `redaction-notes.md:6-9`, `static-validation.log:10-11`, and `git-verification.txt:28-33,45` record the same overlap.
- `step.diff:389-421` is not step-scoped for `STATUS.md`: it contains both the `expl-02` implemented row/log entries and unrelated `expl-01` row/start entries. Review therefore cannot treat the captured STATUS delta as solely an `expl-02` delta.
- Cross-checking `expl-01/before-preexisting-nontarget-expl.sha256` shows that `expl-02` changed `Main.java` and `integration-expectations.md` after `expl-01` evidence initialization at 19:03:28: `Main.java` was still hash `de7aaa2763a85a55f8c5bd05812616a2ee6c846c6a5c4acc5c8bb923cae35d68` there but final live/hash evidence is `2f6a4a53549f99c7c23be8671412fc033ecbaf36a7bc05b2a065eaa2e50a5ef2`, and `integration-expectations.md` changed from `0785145ec20270caf813ade3d43b3624cce410247020afc054bf00e802422bdd` to `bf961e50a65e089e0e00b4b41b132a5289d87bc4acb6f2c9d1767d5ac4642d19`. This does not show `expl-01` writing `expl-02` files, but it does prove temporal overlap in one shared mutable worktree.
- The user-approved ordering deviation covers assigning `expl-02` while `expl-01` was not started. It does not, by itself, document approval for concurrent same-worktree execution. The plan permits parallel work only with isolated worktrees while preserving independent step evidence; neither condition is evidenced.

## Required changes

1. Resolve the concurrency deviation explicitly: either record explicit user approval for this exact same-worktree `expl-01`/`expl-02` overlap as a deviation, or redo/repair the affected step-evidence boundary in a serialized or isolated manner as directed by the orchestrator/user.
2. Additive correction evidence must classify the `STATUS.md` entanglement and prove exact file-level disjointness without overwriting the existing evidence. Refresh final validation/git evidence after that resolution.
3. Do not rewrite the seven substantive artifacts for this finding; they currently pass review. After the boundary correction, a focused re-review can reuse the artifact/build evidence unless files change.

## Next review pass

Required after the overlap/evidence-boundary correction. The re-review can focus on the deviation resolution, additive evidence, and regression check of the already passing artifact/build facts.
