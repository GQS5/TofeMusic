## Summary

<!-- What does this PR do, and why? Link to the issue it resolves. -->

Resolves #

## Type of change

- [ ] Bug fix
- [ ] New feature
- [ ] Refactor
- [ ] Documentation
- [ ] Dependency / build change

## Testing

<!-- Describe how this was tested. -->

- [ ] `./gradlew clean build` is green with zero failures (JDK 21).
- [ ] New behavior has tests (see docs/CONTRIBUTING.md §4).

## Checklist (docs/CONTRIBUTING.md §5)

- [ ] No invariant from §2 is violated (scan imports and collaborators).
- [ ] No new `runRepeating` call; no new threads without the named-daemon pattern.
- [ ] No `org.bukkit.*` import in `model` or `parser`.
- [ ] No direct engine access from `command`/`listener`/`api` consumers.
- [ ] Failure paths return typed results, not nulls/empty `Optional`s.
- [ ] Any new mutable state has exactly one owner thread and no leaked references.
- [ ] Any untrusted input is bounded by `ParserLimits` or an equivalent cap.
- [ ] Paper and Folia both honored for scheduled work.
- [ ] Documentation (`*.md`) updated if architecture, lifecycle, or public API changed.

## Screenshots / logs (if applicable)

<!-- Delete this section if not needed. -->
