# Review — mat-10 (vuln scan + SBOM, D27)

- verdict: **APPROVED**
- scope: core/pom.xml hunks + maturity-baseline.md §9

## Verified
1. pom hunks: CycloneDX 2.9.3 `make-aggregate-bom`@package (lines 270-286); security-scan profile dep-check 13.0.0 `check`@verify, failBuildOnCVSS=7, nvdApiKeyEnvironmentVariable=NVD_API_KEY (378-409). mat-05/06 hunks intact; versions pinned literals.
2. Versions: cyclonedx 2.9.3 = latest Central (>7d); dep-check 13.0.0 valid (13.1.0 too new). nvdApiKeyEnvironmentVariable = upstream-recommended (avoids GHSA-qqhq-8r2c-c3f5).
3. D27 scope: Dependabot pre-existing (.github/dependabot.yml), SBOM delivered, vuln-scan capability delivered as Maven profile.
4. Design: CycloneDX on package = correct per D27, ~1-2s, report-only in intent. dep-check opt-in CORRECT (needs NVD_API_KEY + ~20min feed; default verify would break). No secrets in pom.
5. maturity-baseline.md §9 accurate.

## Findings
- F1 (non-blocking spec gap -> follow-up): D27 includes "Trivy (or equivalent) CI vuln-scan job" in ci.yml — mat-10 delivered pom lane only. Follow-up step mat-10b queued.
- F2 (info): dep-check chosen as "(or equivalent)"; Trivy job would cover non-Maven surfaces — fold choice into mat-10b.
- F3 (nit): SBOM on every package — per D27 desired; cyclonedx.skip exists if needed.
