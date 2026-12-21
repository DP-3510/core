# Decision briefs — FINAL-SEC-003/004 + VAL-001 inventory (agent 4ce09654)

## SEC-003 identity trust — no authentication anywhere; all strings are claims
- issueToken(owner): recorded verbatim; compared in isRevokerPermitted (:1275)
- revokeToken/revokeTokensForTarget(revoker): owner-equality OR PRIVILEGED_REVOKERS — string compare only
- registerPrivilegedRevoker: IMPL-ONLY public, cast-reachable, grants standing revoke-all, ZERO production callers
- Only production identity supplier: RegistryBootstrapModule.issueRootUnlockToken → owner="registry-bootstrap" constant. No terminal commands touch token API.
- No principal/security-context abstraction exists (LxModuleSecInt is protected-object contract, not caller principal).
- Model B minimal: non-forgeable credential — (a) require LxTokenInt on privileged ops, derive identity from validated record (reuses validateToken, smallest delta); (b) construction-controlled principal type; (c) impl-only + capability gate.

## SEC-004 root protection — generic-mint bypass REAL
- issueRootUnlockToken() is only gated path (isRootTokenIssuancePermitted, RegistryManagerModule:260-277). Public issueToken("registry-unlock",...) has NO gate — any in-process code mints valid root credential in either mode. TYPE_ID "registry-unlock" public constant; validateScope accepts non-empty target ops⊆{UNLOCK,WRITE}; authorizeUse unconditional.
- Type-squatting: registerTokenType public first-wins — hostile type under "registry-unlock" id wins if registered first.
- replaceModule/removeModule only guard FIXED_ROOT_PAIRS (ModuleManagerModule, TerminalModule, LxProgressControllerInt, LxNetworkClientInt) — TokenManagerModule/RootProtectionModule/policies REPLACEABLE post-bootstrap ungated. storeFixedRootModule public bypass. getRegistryStore() live-record escape.
- STRICT vs DYNAMIC gates ONLY post-bootstrap facade issuance; validation identical both modes. Mode latched at completeBootstrap.
- Privileged paths enumerated: facade( gated), generic issueToken(ungated hole), registerTokenType squat, registerPrivilegedRevoker(cast), replaceModule/removeModule(ungated), storeFixedRootModule, getRegistryStore.

## VAL-001 tier inventory (core/pom.xml)
- default excludes slow,concurrency,integration (:53,:227)
- all-tests clears exclusions; concurrency/integration/slow-tests narrow; benchmarks JMH exec; mutation=PIT 1.30.2 targetClasses=builders.env.modules.* ONLY (:549, widen via -Dpitest.targetClasses); jcstress=exec org.openjdk.jcstress.Main iters=5,time=200; security-scan=OWASP dep-check failBuildOnCVSS=7, NVD_API_KEY env (:678)
- NVD_API_KEY: ci.yml:125-155 gated on secrets.NVD_API_KEY, only schedule/workflow_dispatch (never PR). Trivy runs unconditionally.
- CI verify job runs plain mvn clean verify — NO tier profiles in CI.
