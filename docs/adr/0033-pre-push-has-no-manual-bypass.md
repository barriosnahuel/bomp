# ADR 0033 — The pre-push hook has no manual bypass

- **Status:** Accepted
- **Date:** 2026-12-26
- **Supersedes:** —

## Context

The pre-push hook, CLAUDE.md and CONTRIBUTING.md offered `git push --no-verify` for cosmetic pushes, because the Gradle
linters take long for a typo in the README. Agents do most of the pushes, and they read that line at the moment a check
fails, which is when the bypass does the most harm. The maintainer's rule for agents is to never use `--no-verify`.

## Decision

- The docs and the hook no longer offer the bypass.
- The hook decides by itself: when every changed file is one that ktlint, detekt and Spotless don't read (Markdown, shell
  scripts, `.githooks/`, `.github/`, `.circleci/`, `.claude/`), it skips the Gradle linters.
- The grep guards always run. They take seconds.

## Alternatives considered

- **Keep the bypass for people only.** Nothing tells a person from an agent in a terminal.
- **Always run everything.** Simplest, but a docs push would pay for a Gradle build that has nothing to check.
- **List the files that need the linters instead.** A new file type would skip them silently; with an allowlist it runs
  them.

## Consequences

- A change to a string resource or a code comment now runs the linters.
- git still accepts `--no-verify`. This removes the invitation, not the flag. CI runs the same checks.
- `scripts/test-pre-push.sh` guards the decision. It runs in the `worktree-cleanup-test` CI job.

## Revisit when

- A linter starts to read one of the skipped file types.
