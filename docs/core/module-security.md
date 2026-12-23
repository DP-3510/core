# Module security contract and token infrastructure

**Source:** `io.github.dp3510.core.interfaces.security` — `LxModuleSecInt`, `LxSecurityPolicyInt`, `LxTokenInt`, `LxTokenManagerInt`, `LxTokenScopeInt`, `LxTokenSecretInt`, `LxTokenTypeInt`, `ModuleProtectionState`, `SecurityOperationKind`, `SecurityTokenState`; `io.github.dp3510.core.security` — `TokenManagerModule`, `TokenModule`, `TokenRecordModule`, `TokenScopeModule`, `TokenSecretModule`, `TokenAuthorizationPolicyModule`, `RootRegistrySecurityPolicyModule`, `OpenSecurityPolicyModule`, `RegistryUnlockTokenTypeModule`, `TokenOperationEvent`, `TokenOperationKind`, `TokenOperationEventEmitter`
**API surface:** [api/interfaces/security.md](../api/interfaces/security.md), [api/interfaces/registry.md](../api/interfaces/registry.md) — `ModuleManager.getTokenManager()` / `ModuleManager.getModuleRegistrySecurity()`
**Audience:** consumers, contributors

File references below are relative to `core/src/main/java/io/github/dp3510/core/`.

## Purpose

Core 2.0 stage 1 (AUD-002) added two cooperating layers. The **module security
contract** (`LxModuleSecInt`) is an opt-in contract implemented BY the protected
object — a registry, the module registry, or any user module — exposing a
protection state, LOCK/UNLOCK/PROTECT/UNPROTECT transitions, and a single
pre-execution gate `checkPermission`. The **token infrastructure**
(`LxTokenManagerInt` + `LxTokenInt` + the `LxTokenTypeInt`/`LxTokenScopeInt`/
`LxTokenSecretInt` support contracts) is the credential machinery behind
selective security policies: it issues, tracks, validates, expires, consumes
and revokes scoped, secret-bearing tokens whose proof material is `char[]`
end to end. Protection is strictly opt-in: functional modules that never
implement the contract (or report `UNPROTECTED`) are unaffected, and the
default `OpenSecurityPolicyModule` permits everything so adopting the contract
changes no observable behavior.

## Configuration

| Variable / knob | Default | Since | Notes |
|-----------------|---------|-------|-------|
| `ROOT_PROTECTION_MODE` | `STRICT_PROTECTION` | 2.0 | `RootProtectionModule` field latched once at `RegistryBootstrapModule.completeBootstrap()`; `STRICT_PROTECTION` or `DYNAMIC_ACCESS` — see [universal-registry.md](universal-registry.md) for the issuance-gate matrix |
| `ROOT_PROTECTION_MAX_ACTIVE_TOKENS` | `8` | 2.0 | Active-token cap for the `registry-unlock` type (`RegistryUnlockTokenTypeModule.getMaxActiveTokens` reads it lazily, `>= 1` enforced by `RootProtectionModuleBuilder`) |

Per-variable pages: [reference/configuration/variables/root-protection/](../reference/configuration/variables/root-protection/).

## Usage

### Consuming the token manager

`TokenManagerModule` is seeded as a regular typed module
(`ModuleManagerModule.seedDefaults`, `core/core/ModuleManagerModule.java`);
`ModuleManager.getTokenManager()` returns the live `LxTokenManagerInt`
(`core/core/ModuleManager.java:451`). It is replaceable through the standard
typed-module `replaceModule` path like any other seeded module — a
security-relevant consequence: both `TokenAuthorizationPolicyModule` and
`RootRegistrySecurityPolicyModule` resolve `ModuleManager.getTokenManager()`
lazily on every authorization decision, so
`replaceModule(LxTokenManagerInt.class, permissiveImpl)` swaps the oracle that
decides every root mutation (a fail-open risk in the same consumer-misuse
class as removing seeded modules).

```java
import io.github.dp3510.core.core.ModuleManager;
import io.github.dp3510.core.interfaces.security.*;
import io.github.dp3510.core.security.TokenScopeModule;
import io.github.dp3510.core.tools.debugging.ProcessingResult;

LxTokenManagerInt tokens = ModuleManager.getTokenManager();

// register a consumer token type, then issue a scoped credential
ProcessingResult<Boolean> registered =
tokens.registerTokenType(new MyTokenTypeModule());          // implements LxTokenTypeInt

Set<SecurityOperationKind> ops = new LinkedHashSet<>();
ops.add(SecurityOperationKind.WRITE);
LxTokenScopeInt scope = new TokenScopeModule("my-security-id", ops);

ProcessingResult<LxTokenInt> issued =
tokens.issueToken("my-token-type", "owner-principal", scope);
if (!issued.getSuccess())
    return ProcessingResult.error(issued.getLogStatus(), "Cannot issue the token.");

LxTokenInt token = issued.getData();

// present the token wherever an LxModuleSecInt target gates an operation
ProcessingResult<Boolean> allowed =
tokenManager.validateToken(token, SecurityOperationKind.WRITE, "my-security-id");
```

### Root unlock tokens (composition root only)

The only built-in privileged credential is the `registry-unlock` token type
(`security/RegistryUnlockTokenTypeModule.java`, `TYPE_ID = "registry-unlock"`):
scope = one `targetSecurityId` + permitted operations restricted to
`{UNLOCK, WRITE}`, no TTL, not single-use, capped by
`ROOT_PROTECTION_MAX_ACTIVE_TOKENS`. `RegistryBootstrapModule.issueRootUnlockToken()`
(`core/core/RegistryBootstrapModule.java`) is the ONLY supported issuance
path for `core-root` — it lazily binds the type through the impl-only
`TokenManagerModule.registerPrivilegedTokenType` and mints a token scoped to
`core-root` through `ModuleManager.getTokenManager()`, gated by
`RegistryManagerModule.isRootTokenIssuancePermitted()` (impl-only; a foreign
`LxRegistryManagerInt` cannot prove the gate and is rejected). Consumers
consume the handle through the impl-only `RegistryModule.requestUnlock(LxTokenInt)`
/ `mutateUnlocked(LxTokenInt, batch)` overloads — the cast to the concrete
class is the second half of the privilege boundary, the same trust model as
`storeFixedRootModule`.

**Privileged issuance channel (FSR-03 / SEC-004).** The generic-mint hole is
closed at two layers. Registration: `"registry-unlock"` is a RESERVED type id
— public `LxTokenManagerInt.registerTokenType` rejects it with
`"reserved-type-id"` (first-wins squatting would otherwise hand the id to a
hostile type policy), while the composition root binds it through
`registerPrivilegedTokenType`, which records the REGISTRATION CHANNEL in the
`RegisteredTokenType` holder. Issuance: `RegistryUnlockTokenTypeModule`
reports `isPubliclyIssuable() == false` (a default-`true` SPI flag on
`LxTokenTypeInt`), so public `issueToken` fails closed with
`"type-not-issuable"` against the registration-time bound scalar — and the
impl-only `issuePrivilegedToken` overload mints the handle stamped
`isPrivilegedTypeToken()`. Authorization: the ROOT registry's UNLOCK/WRITE
gate (`RegistryModule.isPrivilegedTypeTokenAuthorized`) requires that stamp
on a concrete `TokenModule` — unforgeable because `TokenModule`'s
constructor is package-private, so a foreign `LxTokenInt` or a token of a
publicly registered type (even one whose scope permits `{UNLOCK, WRITE}` on
`core-root`) can never unlock root. Non-root registries keep the
scope-only check — their lock is a consumer-owned coordination domain.
`isRootTokenIssuancePermitted()` remains a composition-root issuance policy
consulted only on the sanctioned bootstrap path; under
`STRICT_PROTECTION` it is a policy gate, not an in-process security
boundary — see
[operations/known-issues.md](../operations/known-issues.md) "Root protection is
token-gated end to end".

### Opting a user module into protection

A user module opts in by implementing `LxModuleSecInt` and routing sensitive
operations through `checkPermission` before acting; the policy it reports via
`getSecurityPolicy()` decides which credentials authorize which
`SecurityOperationKind`. Plugging `TokenAuthorizationPolicyModule` makes every
gate a full `validateToken` pipeline call; `OpenSecurityPolicyModule` keeps the
adoption behavior-neutral.

### Trusted-identity boundary (SEC-002 / FINAL-SEC-003 Model A)

`LxTokenManagerInt` has no concept of principals, accounts, sessions, or an
identity provider — `TokenManagerModule` stays domain- and
identity-provider-independent by design. The `owner` argument of
`issueToken(tokenTypeId, owner, scope)` and the `revoker` argument of every
revocation call are therefore **trusted claims** (FINAL-SEC-003 disposition:
Model A, trusted composition root): plain `String`s the composition root
vouches for, recorded and compared verbatim — never independently
authenticated, proven, normalized, or case-folded. An arbitrary string is NOT
proof of identity — any in-process caller can pass any value, and supplying a
truthful value is the caller's responsibility, not something core can verify.

Every identity-bearing call path and what the library actually verifies:

- `issueToken(tokenTypeId, owner, scope)` records `owner` verbatim on the
  token record; it authenticates nothing. Whoever supplies `owner` at issuance
  chooses which revoker string the record will later accept.
- `revokeToken(tokenId, revoker)` and `revokeTokensForTarget(targetSecurityId,
  revoker)` permit a revocation only when `revoker` equals the record's stored
  `owner` verbatim or is a member of the privileged-revoker set
  (`TokenManagerModule.isRevokerPermitted`, `security/TokenManagerModule.java`).
- `registerPrivilegedRevoker(revoker)` — impl-only on the concrete
  `TokenManagerModule`, not part of `LxTokenManagerInt` — admits a revoker
  string into that set; it authenticates nothing either. The authorized
  production caller is the composition root:
  `RegistryBootstrapModule` (`core/core/RegistryBootstrapModule.java`) is the
  designated site for privileged-revoker registration alongside
  `issueRootUnlockToken` — it currently registers no privileged revoker (the
  mechanism exists for administrative revocation of tokens the composition
  root does not own), and no other production code calls it.
- `TokenAuthorizationPolicyModule` binds a credential to
  `LxModuleSecInt.getSecurityId()` — a target identifier, not a principal — and
  performs no identity check beyond the token validation pipeline itself.

Consequences:

- Supplying truthful owner/revoker identities is the **composition root's /
  caller's responsibility**. Core cannot and does not authenticate them; audit
  events report the stored `owner` claim, which is itself caller-supplied.
- In-process callers are already trusted: they can call `issueToken`,
  `registerTokenType`, and `registerPrivilegedRevoker` directly — and, by
  casting to the concrete `TokenManagerModule`, the impl-only
  `registerPrivilegedTokenType`/`issuePrivilegedToken` channel that mints
  root-unlock credentials (the SEC-004 boundary blocks the PUBLIC surface,
  not the trusted JVM). The boundary is stated here, not enforced; no
  credential machinery is added.
- Foreign `LxTokenInt` handles presented to a registry run their own
  `getScope()`/`permits()` code, but NEVER under registry `MUTATION_LOCK`:
  `RegistryModule` resolves token applicability strictly before acquiring
  the monitor (final-sec-002), so a blocking `permits()` stalls only its
  own call, never that registry's mutations. Core-issued handles carry the
  built-in immutable scope snapshot and run no user code — see "SPI
  invocation boundary" above.

## Behavior notes

- **Contract shape.** `LxModuleSecInt` fixes the transition request shape and
  the `checkPermission` gate, not the concurrency mechanism — implementations
  MUST linearize state reads and transitions under one monitor per object.
  Requesting the already-active state is an idempotent success. An error
  `ProcessingResult` from `checkPermission` means the operation MUST NOT
  execute.
- **View pattern.** `RegistryModule` and `ModuleManagerModule` do NOT implement
  `LxModuleSecInt` directly — `LxRegistryInt.requestLock()` and
  `LxModuleSecInt.requestLock()` clash on the `ProcessingResult` generic under
  `-Werror`, so each exposes `getSecurityContract()` returning a private
  delegating view (`RegistryModule.SecurityContractView`,
  `ModuleManagerModule.SecurityContractView`). `ModuleManager.getModuleRegistrySecurity()`
  is the facade accessor for the module-registry view. On `LxTokenInt`
  credentials the view delegates straight to the privileged
  `requestUnlock(LxTokenInt)` path WITHOUT a pre-check — a second validation
  would double-consume single-use tokens and double-emit audit events.
- **Token lifecycle.** `issueToken` is two-phase (AUD-SEC-003b +
  FINAL-SEC-001): the lock-free phase reads the `RegisteredTokenType`
  holder, applies the `isPubliclyIssuable` issuance gate
  (`"type-not-issuable"`), normalizes the caller-supplied scope into the
  immutable `TokenScopeModule` snapshot FIRST (null/empty normalized
  values reject `"scope-rejected"` before any further SPI), then runs
  `validateScope` ON the snapshot and finally the per-call
  `getMaxActiveTokens` policy read — every user SPI call with NO monitor
  held, in that fixed order; the locked phase re-verifies holder identity
  (`"type-changed"`) and then runs lazy expiry → active-limit count →
  unique id → `SecureRandom` secret generation → record insert → handle
  build atomically under `TOKEN_LOCK`. ANY post-insert failure removes the
  record and wipes both secret copies — failed issuance leaves no partial
  token.
  `validateToken` is likewise two-phase (AUD-SEC-003c): a lock-free preview
  captures the record `VERSION` epoch, the scope `permits` verdict, the type
  `authorizeUse` result and the constant-time secret compare (against a
  `copySecret` master snapshot wiped in `finally`), then the commit re-enters
  `TOKEN_LOCK`, re-fetches the record and re-verifies record identity +
  `VERSION` epoch + `ACTIVE` state — a transition landing between preview and
  commit denies `"state-changed"` via the epoch recheck, while one caught by
  the `ACTIVE`/lazy-expiry rechecks denies `"not-active"` — before consulting
  the preview verdicts in the original
  order (scope → type policy → secret) and the single-use consume.
  Audit events (`TOKEN_ISSUED`, `TOKEN_TYPE_REGISTERED`,
  `TOKEN_VALIDATED`, `TOKEN_VALIDATION_DENIED`, `TOKEN_REVOKED`,
  `TOKEN_EXPIRED`, `TOKEN_CONSUMED`) are emitted post-lock and never carry
  secret material.
- **Scope snapshot (AUD-SEC-001).** The scope stored on the record AND carried
  by the issued handle is ONE shared immutable `TokenScopeModule` snapshot,
  normalized from the caller-supplied `LxTokenScopeInt` at issuance
  (`TokenManagerModule.prepareIssuancePlan`): the two getter calls are user
  SPI and run outside `TOKEN_LOCK`, and a normalized scope with a null/empty
  target id or operation set rejects issuance with `"scope-rejected"`.
  Post-issuance mutation of a foreign `LxTokenScopeInt` therefore cannot
  alter the token's effective privileges — `validateToken`, revocation and
  `RegistryModule.isTokenApplicableToRegistry` all dispatch `permits()` on
  the built-in snapshot, which executes zero user code.
- **SPI invocation boundary (AUD-SEC-003).** No user-defined SPI executes
  inside `TOKEN_LOCK` on any token path: issuance callbacks
  (`validateScope`/`getMaxActiveTokens`/scope getters) run in the lock-free
  phase A, `SECRET_LENGTH_CHARS`/`DEFAULT_TTL_MICROS`/`SINGLE_USE`/
  `PUBLICLY_ISSUABLE`/`PRIVILEGED` are bound
  once at `registerTokenType`/`registerPrivilegedTokenType` into the
  `RegisteredTokenType` holder, and ALL
  `validateToken` user SPI (`authorizeUse`, the presented handle's
  `getSecret()`/`useSecret`/`TokenSecretAction`, scope `permits`) runs in the
  lock-free preview. Atomicity is preserved by the record `VERSION` epoch
  recheck at commit — any revoke/consume/expiry transition bumps `VERSION`
  inside `setState`, so the loser of a race observes `"state-changed"`
  (or `"not-active"` when caught by the `ACTIVE`/expiry rechecks). A blocking
  callback stalls only its own call, never the manager-wide
  serialization. No user code runs under registry `MUTATION_LOCK`:
  `RegistryModule.isUnlockTokenApplicable` (scope binding plus, on ROOT,
  the privileged-type stamp check) is resolved BEFORE the monitor is
  acquired on every token path (final-sec-002), for foreign and core-issued
  `LxTokenInt` handles alike — a foreign `getScope()`/`permits()` can run
  arbitrary code but only lock-free, stalling its own call.
- **Two-copy secret model.** The stored `TokenRecordModule` holds the master
  `char[]`; the issued `TokenModule` handle holds an independent defensive
  copy inside `TokenSecretModule`. The token id is a public identifier, never
  the secret — a forged handle with a copied id but no matching secret fails
  validation by construction, and the record's scope SNAPSHOT — the same
  immutable `TokenScopeModule` instance the handle carries — is what
  `validateToken` consults.
- **Revocation race semantics.** `revokeToken`, `revokeTokensForTarget`,
  `validateToken` and single-use consume all linearize under the same
  `TOKEN_LOCK`: whoever acquires the lock first wins. `validateToken`'s
  linearization point is its phase-B commit — the record identity +
  `VERSION` epoch + `ACTIVE`-state recheck makes any transition that landed
  between the lock-free preview and the commit deny (`"state-changed"` via
  the epoch recheck, `"not-active"` via the `ACTIVE`/lazy-expiry rechecks), so
  revoke-first ⇒ every later validation is denied and validate-first ⇒ that
  authorization completed; in-flight work finishes — revocation blocks NEW
  authorizations after the
  linearization point and never yanks in-flight work. Reuse after
  revocation/expiry is impossible: the record secret is wiped, so even a
  retained handle fails the secret compare (and the state check fails first).
  Revokers must equal the record owner or be a registered privileged revoker
  (`TokenManagerModule.registerPrivilegedRevoker`, impl-only composition-root
  surface) — see "Trusted-identity boundary" above: those strings are
  trusted claims, not independently authenticated identities.
- **Expiration is lazy.** `expiresAtMicros == null` ⇒ no expiry (the type
  decides the default TTL). Due `ACTIVE` records flip to `EXPIRED` with secret
  wipe on the next state read, validation, issuance, `getTokenIds`, or
  `sweepExpiredTokens()` pass — all inside `TOKEN_LOCK`. `REVOKED`/`EXPIRED`
  records release their active-token slot automatically.
- **Single-use is a revocation.** `LxTokenTypeInt.isSingleUse()` consumes a
  token on its first successful `validateToken`: `ACTIVE → REVOKED` with a
  `TOKEN_CONSUMED` audit detail inside the same lock hold — the audit-fixed
  tri-state (`ACTIVE`/`REVOKED`/`EXPIRED`), not a fourth state.
- **Storage.** Records live as keyed entries in a dedicated NON-ROOT
  `RegistryModule` (`core-token-registry`, `TokenManagerModule.TOKEN_STORE`)
  that self-registers lazily via `ModuleManager.registerConsumerRegistryStore`
  on first use — it works inside and after the bootstrap window. Lock order
  is strictly `TOKEN_LOCK → MUTATION_LOCK` (leaf), the proven
  `SECRET_LOCK → MUTATION_LOCK` order; T-0002 holds — every
  `ProcessingResult`/audit event is built AFTER monitor release.
- **JVM limitations (documented, not hidden — D-SEC-10).** `char[]` discipline
  cannot defeat `String` intermediates the JVM/GC may retain, heap dumps, or
  reflection; `@Sensitive` (`tools/security/Sensitive.java`) remains a marker
  only. No secret ever appears in `toString()`, `ProcessingResult`
  data/messages, exceptions, metrics, or audit payloads. The canonical
  cross-area erasure-limits statement — env loading, Vault, terminal input,
  token management, and network/SSL with per-area wipe guarantees — now
  lives in [secret-lifecycle.md](secret-lifecycle.md); see also
  [operations/known-issues.md](../operations/known-issues.md) "Secret material
  in immutable strings".
- **Log redaction pipeline (lifecycle-hardening c-06).**
  `tools/security/SecretRedactionInterceptor` is the built-in FIRST stage of
  the `LogEvent` pipeline — `LogOutputModule` registers it in its constructor
  before any embedder interceptor, so every emitted `LogEvent` (all
  `ProcessingResult` messages and stack traces) passes through
  `SecretScrubber` before console/file/route sinks; flattened `print()`
  lines get the same scrub at the flattened entry, and stream-failure
  reports are scrubbed before enqueue. Clean events return the same instance
  (zero allocation — `SecretScrubber.mightContainSecret` is the trigger
  fast-path). The stage is heuristic defense-in-depth, NOT the primary
  mechanism: producers must still keep secrets out of messages
  (`char[]` discipline, `argSpec.sensitive`, `Output.isSensitiveName`).
  `RUNTIME_RESILIENCE_SECRET_REDACTION_ENABLED` (default `true`) disables
  the stage globally and is resolved live per event through
  `ModuleManager.getRuntimeResilienceConfigurations()`. Documented
  residuals: the opaque `LogEvent.data` payload is producer responsibility
  (never serialized for scrubbing), and `printCommandOutput` /
  `Output.print*` stay byte-faithful by contract — command output masks at
  source (see
  [operations/known-issues.md](../operations/known-issues.md) residual
  entry).
- **Secret input lane (lifecycle-hardening c-05).** Interactive secret
  prompts (e.g. `$ env-edit`'s value arg, flagged via the command's
  `LxCommandInt.fetchSecretInputExpected()` marker) are collected as
  `char[]`, never `String`: `LxSecretInputInt.readSecret(char[], int)`
  (default `SecretInputModule`, replaceable via the typed-module
  registry — `ModuleManager.getSecretInput()`) accumulates directly into
  a `char[maxLength]` buffer with mask-glyph feedback and wipes that
  buffer on EVERY exit; the answer reaches the command through
  `CommandInputStreamModule.writeSecret(char[])`, which converts
  `char[]`→UTF-8 `byte[]` with no `String` intermediate and queues it in
  the SEPARATE bounded `PENDING_SECRET_LINES` queue (cap
  `MAX_PENDING_LINES` = 1000, fail-fast overflow — nothing queued).
  `writeSecret` takes OWNERSHIP of the input array: it is zeroed on
  EVERY exit path, success or failure (consume-and-destroy — callers
  must not reuse it). Rejections: null, over-length
  (`RUNTIME_RESILIENCE_TERMINAL_SECRET_INPUT_MAX_LENGTH`, default 1024,
  live-resolved), closed stream, and core lifecycle `TERMINATED`/`FAILED`
  (volatile mirror read; `SHUTTING_DOWN` still admits). Queued secret
  `byte[]`s are zeroed when fully consumed by `read()`, and `clear()`/
  `close()` wipe EVERY pending `byte[]` in both queues plus the
  in-flight line (ordinary lines may carry pasted secrets too). The
  lane deliberately bypasses degraded-state admission (control-plane
  input — a rejected secret prompt could strand operator recovery).
  Session capture records only the `<secret>` marker, never the value.
  **Lane readiness (secret-zero s2):** `isInteractiveSecretInputAvailable()`
  reports whether the implementation CAN run the masked byte lane, not
  whether a TTY exists — the default `SecretInputModule` answers `true`
  unconditionally, so piped/non-TTY stdin engages the same `char[]` masked
  lane (echo suppression simply degrades to its WARNING path; piped stdin
  has no tty echo anyway). **Late-flag routing (secret-zero s3):** the
  pending-secret flag is pushed onto the editor's volatile snapshot once
  per await cycle (`publishSecretSnapshot` →
  `TerminalInputStreamModule.setSecretInputExpectedSnapshot`) and the
  command loop re-checks `isSecretInputExpected()` LIVE after the line
  read — a committed secret line is delivered through
  `decodeSecretLineChars` → `writeSecretCommandInput` as `char[]`, never
  re-materialized as a `String` on that path. **Documented residuals:**
  (a) a flag rising WHILE a line is being edited — the editor's `read()`
  parks inside `readNewLine` for the whole edit and NO further snapshot
  publishes happen (the flag poll runs only while awaiting input
  readiness), so the commit takes the editor's normal `String` branch
  (`BUFFER.toString()` + concat) and the typed characters were echoed
  live; delivery still lands on the `char[]` lane via the loop's live
  check, but the transient `String`s and the on-screen echo already
  happened; (b) a flag rising between that live check and the
  interactive guard — the `logicalLine.toCharArray()` fallback, a true
  micro-window (consume-and-destroy lane, `<secret>` marker only).
  See
  [operations/known-issues.md](../operations/known-issues.md) "Secret
  material in immutable strings" for the JVM-erasure limits.
- **Impl-cast trust boundaries.** `isRootTokenIssuancePermitted()`,
  `selectProtectionMode`, `mutateUnlocked`, `requestUnlock(LxTokenInt)`,
  `registerPrivilegedRevoker`, `registerPrivilegedTokenType` and
  `issuePrivilegedToken` are impl-only — reachable only by casting to the
  concrete class, the same trust model as `storeFixedRootModule`. A foreign
  `LxRegistryManagerInt`/`LxRegistryInt`/`LxTokenManagerInt` implementation
  cannot prove the issuance gate and is rejected. The privileged token
  channel is what makes the `registry-unlock` root credential unforgeable
  through the public surface — see "Root unlock tokens" above.
  **Trusted bound (FSR-03 review, documented not enforced):** the
  privileged stamp follows the REGISTRATION CHANNEL, not the type id — a
  type bound through `registerPrivilegedTokenType` whose
  `isPubliclyIssuable()` is `true` would still be mintable through the
  PUBLIC `issueToken` and its handles would carry the privileged stamp,
  i.e. the public path could then vend a root-capable credential for that
  type. This is currently unreachable: the only privileged registration in
  production is `RegistryBootstrapModule.issueRootUnlockToken` binding
  `RegistryUnlockTokenTypeModule` (`isPubliclyIssuable() == false`), and
  any future privileged type must keep `isPubliclyIssuable() == false` or
  consciously accept that public issuance mints privileged-stamped
  handles.
- **Test-scoped escapes.** `TokenManagerModule.getRegistryStore()` exposes the
  raw `RegistryModule`: `get(key)` returns live records and direct mutations
  bypass `TOKEN_LOCK` and the wipe discipline — test/bootstrap inspection
  only, same dangerous-use contract as the other `getRegistryStore()`
  accessors. reg-2 (audit F30) narrowed this escape for the two sensitive
  stores: `TOKEN_STORE` and `SECRET_STORE` carry an
  `OwnerCredentialSecurityPolicyModule` that gates every read, write,
  lock transition, listing, `applySeedBatch` batch-apply and
  `clearForTests` wipe behind the owner-bound credential object
  (credential-carrying overloads exist; the no-arg forms are denied on
  owner-policy stores) the owning module mints privately
  (`storeAccessCredential()` is package-private, so foreign-package
  callers cannot reach it); the
  remaining consumer stores keep the open `OpenSecurityPolicyModule`
  default, and only the factory-built production root carries
  `RootRegistrySecurityPolicyModule`.
- **Stage-2 follow-up (token-manager trust root).** Because
  `LxTokenManagerInt` is a replaceable seeded module and the STRICT issuance
  gate covers only `issueRootUnlockToken`, stage 2 should consider a
  fixed-root token manager and/or centralized issuance gating so neither
  credential minting nor the authorization oracle can be swapped by an
  in-process consumer.
- **Degraded runtime state (lifecycle-hardening c-01).**
  `RuntimeDegradedModeControllerModule` (tools/debugging, implements
  `LxDegradedModeInt` + `LxTeardownInt`) replaces the legacy one-way
  `OUT_OF_MEMORY_DETECTED` boolean with a three-state model —
  `RuntimeDegradedState.NORMAL → PRESSURE → EMERGENCY` — surfaced through
  `ModuleManager.getDegradedMode()`; `isOutOfMemoryDetected()` is now
  derived as `state != NORMAL`, so every legacy shed guard behaves
  identically. Transition rules:
  - **Upward moves are monotonic and evaluation-gated.** A heap probe
    daemon starts at module registration and ticks while NORMAL — it is
    the sole automatic producer of PRESSURE (heap-used % at or above
    `RUNTIME_RESILIENCE_PRESSURE_HEAP_PERCENT`). `reportMemoryPressure`
    remains as a documented MANUAL producer for non-heap signals (worker
    rejection storms, file-sink stalls); `reportOutOfMemory(String,
    OutOfMemoryError)` is the only path to EMERGENCY and keeps its
    signature for the ~16 existing hot-path call sites. Downward
    transitions are impossible outside the controller's own probe loop:
    `requestRecoveryEvaluation()` requires
    `RUNTIME_RESILIENCE_RECOVERY_PROBE_COUNT` consecutive qualifying
    samples — each below `RUNTIME_RESILIENCE_RECOVERY_HEAP_THRESHOLD_PERCENT`
    heap-used — and is refused while the lifecycle is
    SHUTTING_DOWN/TERMINATED/FAILED.
  - **Epoch invalidation.** Every new OOM latch bumps an epoch; a
    recovery streak collected before the latch can never complete a
    downgrade — only N consecutive post-OOM qualifying samples count.
  - **Trust bound.** `reportMemoryPressure`, `reportOutOfMemory`, and
    `requestRecoveryEvaluation` are unauthenticated trusted-JVM hooks —
    any in-process code can move the state upward; only the controller's
    probe loop (epoch-guarded CAS) can move it downward. `getState()` and
    `isDegraded()` are allocation-free volatile reads.
  - **Teardown.** The probe thread is stoppable via `LxTeardownInt` and
    halts on lifecycle SHUTTING_DOWN/TERMINATED; `stop()` is bounded and
    idempotent and the state stays readable afterward.
  - **JVM secret erasure.** Secret hygiene for the emergency path is
    best-effort under heap exhaustion — see
    [secrets-management.md](secrets-management.md) and
    [operations/known-issues.md](../operations/known-issues.md) for the
    documented `String`-escape residuals.

## Diagrams

### Token lifecycle

```mermaid
stateDiagram-v2
    [*] --> ACTIVE : issueToken — two-phase: lock-free SPI<br/>(holder read → isPubliclyIssuable gate → scope snapshot<br/>→ validateScope(snapshot) → getMaxActiveTokens) then<br/>atomic under TOKEN_LOCK<br/>(holder recheck → lazy expiry → limit check → id →<br/>secret → insert → handle)
    ACTIVE --> REVOKED : revokeToken / revokeTokensForTarget<br/>(owner or privileged revoker; secret wiped)
    ACTIVE --> REVOKED : validateToken success on single-use type<br/>(TOKEN_CONSUMED detail — not a 4th state)
    ACTIVE --> EXPIRED : expiresAtMicros due — lazy transition on next<br/>locked read/validation/issue/sweep (secret wiped)
    REVOKED --> [*] : slot released; retained handles fail secret compare
    EXPIRED --> [*] : slot released; retained handles fail secret compare
```

### Authorization flow

```mermaid
flowchart LR
    OP["protected operation"] --> GATE["LxModuleSecInt.checkPermission<br/>(SecurityOperationKind, authorization)"]
    GATE --> POL["LxSecurityPolicyInt.authorize<br/>target = security-contract view"]
    POL -->|"LxTokenInt credential"| VM["LxTokenManagerInt.validateToken<br/>two-phase: lock-free preview →<br/>TOKEN_LOCK commit with VERSION epoch recheck"]
    VM --> V1["preview (lock-free): record fetch + holder read + non-ACTIVE early-out<br/>→ VERSION epoch capture → scope permits → type authorizeUse<br/>→ constant-time char[] match on a copySecret snapshot — all user SPI outside the lock<br/>commit (TOKEN_LOCK): record re-fetch → identity + VERSION + ACTIVE<br/>recheck (state-changed / not-active) → lazy expiry →<br/>built-in rechecks → preview verdicts in order → single-use consume"]
    V1 -->|"success"| ALLOW["operation proceeds"]
    V1 -->|"error result"| DENY["operation MUST NOT execute<br/>TOKEN_VALIDATION_DENIED audit event"]
    POL -->|"null credential"| OPEN{"policy decides"}
    OPEN -->|"OpenSecurityPolicyModule"| ALLOW
    OPEN -->|"RootRegistrySecurityPolicyModule"| LOCKONLY["LOCK only — every other op denied"]
```

## Related

- [universal-registry.md](universal-registry.md) — `core-root` protection
  modes, root-mutation token flow, store inventory (`core-token-registry`),
  CORE-category audit routing
- [secrets-management.md](secrets-management.md) — `char[]` secret hygiene and
  the documented `String`-escape boundary the token model shares
- [secret-lifecycle.md](secret-lifecycle.md) — central JVM-erasure-limits doc:
  per-area secret representation, wipe guarantees, and residuals
- [module-registry.md](module-registry.md) — `ModuleManagerModule` seeded
  modules and the `getSecurityContract()` view
- [api/interfaces/security.md](../api/interfaces/security.md) — contract
  signatures for every `interfaces/security` type
- [api/interfaces/registry.md](../api/interfaces/registry.md) — registry
  contracts the token store and root registry implement
- [testing/guarantees-registry.md](../testing/guarantees-registry.md) —
  "Root protection, tokens & core output" guarantee rows
- [operations/known-issues.md](../operations/known-issues.md) — JVM secret
  hygiene limitations

---

**Last verified:** 2.0.0 — 2026-12-23
