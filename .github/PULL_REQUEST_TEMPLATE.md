## Summary

<!-- What changed and why? Keep this short and identify the user-visible or operational effect. -->

## Type of change

- [ ] Bug fix
- [ ] Feature
- [ ] Breaking change
- [ ] Documentation
- [ ] Build/test infrastructure
- [ ] Security or community hygiene

## Compatibility impact

<!-- State whether this affects Maven coordinates, the Java package/binary API, dependency generation,
configuration keys or defaults, startup/lifecycle behavior, terminal behavior, file logging, or
platform-sensitive behavior. Write "none" explicitly when there is no compatibility impact. -->

## Verification

- [ ] `mvn -B -ntp -f core/pom.xml clean verify` passes locally
- [ ] `bash tools/docs/check-docs.sh` passes locally (markdownlint, links, mermaid, freshness)
- [ ] `git diff --check` passes
- [ ] Tests are added or updated where behavior changed
- [ ] Documentation is updated or explicitly not affected
- [ ] Migration or compatibility notes are updated where consumers are affected
- [ ] Relevant `expl/` examples are updated or explicitly not affected
- [ ] Platform-sensitive terminal, file-logging, path, or process behavior is documented or explicitly not affected
- [ ] No secrets, credentials, private keys, tokens, passwords, local variables files, production data, or private local paths are included

## Security and privacy

<!-- Describe security- or privacy-relevant impact. Confirm that report output, examples, tests, and logs do not expose sensitive values. -->

## Additional notes

<!-- Add reviewer context, follow-up work, or known limitations. -->
