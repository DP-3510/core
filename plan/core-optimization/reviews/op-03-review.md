# REVIEW — op-03

VERDICT: APPROVED

- Monitor stop precedes file-logging stop, both null-guarded; WARNING
  for inactive monitor ignored; handler always runs.
- HttpRequestSender: all request derefs guarded; single config read
  guarded with typed error; checkBeforeProcessing names [request] first.
- Tests: no network, state restored, 7 new (350 green).
- Nits accepted: double blank line at HttpRequestSender:76-77.
