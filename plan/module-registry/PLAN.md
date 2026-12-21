# module-registry

- created: 2026-12-13
- STATUS: APPROVED (user approved executing deferred audit items:
  registry migration, status-command tests, getter de-logging)

## 1. Goal

Collapse ModuleManager's ~14 typed volatile module fields onto the
existing `TYPED_MODULES` ConcurrentHashMap registry (addModule/
replaceModule/getModule/requireModule), preserving every public
getter/setter signature and default-instance semantics. Then:

- mr-02: getters return plainly (no per-call ProcessingResult alloc).
- mr-03: status-command + secrets-command test wave (9 status commands,
  5 secrets commands — audit M8).

## 2. Steps

- mr-01: migrate typed module fields → registry. Keep scalar state
  (APP_VERSION, flags, shutdown handler, scanners?) as fields —
  inventory first, migrate only true module objects.
- mr-02: de-log pure getters (after mr-01 lands — same file).
- mr-03: status-command tests.

## 3. Publication

dev → push → merge main → push; version unchanged.
