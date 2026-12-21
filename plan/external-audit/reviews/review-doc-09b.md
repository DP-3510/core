# Review — doc-09b (consumer-bootstrap + terminal-session examples + module-registry consumer example)

**Verdict: APPROVED**

All claimed APIs verified against source: CoreBootstrapModule.builder() fluent surface, ModuleManager.initTerminal/getTerminal/addModule/requireModule/requireAdditionalModule, BuilderRegistry/ModuleFactoryRegistry method sets, LxBuildableInt/LxModuleFactoryInt signatures, TerminalModule.placeCommand ProcessingResult<Boolean>, LxNonInteractiveCommandInt marker.

module-registry.md asymmetry claim independently verified: typed addModule has NO fixed-root check (ModuleManagerModule.java:188-207) while typed replace/remove + all keyed ops DO (:217-262, :319-385); storeModule upsert, storeFixedRootModule pair table, non-root RegistryModule + mutateUnlocked(null,...) null-token acceptance (RegistryModule.java:783) all accurate.

terminal-session.md: all 26 `$` commands match CommandSetterModule placeCommand registrations; output strings verbatim-verified vs HelpCommand/StartCommand/StopCommand/RuntimeStatusCommand/GcCommand/LogSessionsCommand/LogsAuditCommand/EnvVar*/BuildModules/RebuildTools/TerminalModule.

Footers + index links clean; zero edits under docs/2.0.0/, logging/, network/, secrets (parent git-status verified). Flagged `ModuleManager.Terminal.initTerminal()` nit confirmed real — orchestrator fixed both sites to `ModuleManager.initTerminal()` (no nested Terminal class; section-organized statics).

Non-blocking nit noted: consumer-bootstrap.md §1 comment tense ("terminal exists" before initTerminal creates it) — cosmetic, accepted.
