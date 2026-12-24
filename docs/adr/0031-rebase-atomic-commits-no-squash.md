# ADR 0031 — Rebase, atomic commits and no squash

- **Status:** Accepted
- **Date:** 2026-12-23
- **Supersedes:** —

## Context

A squash merge folds every commit of a PR into one, so the reason for each change survives only in the PR description. A
rebase keeps the commits but rewrites the branch, so the next push has to be forced.

Claude Code's auto mode stopped one of those pushes (`git push --force-with-lease`) in another repository of the
maintainer, and the work waited for an approval. PRs already land here by rebase
([ADR 0014](0014-worktree-lifecycle-sibling-layout-and-cleanup.md)), so the same stop can happen in this repo.

## Decision

- **Atomic commits:** one change per commit, with its reason in the message.
- **A branch catches up with `develop` by rebase.**
- **`.claude/settings.json` allows** `git push --force-with-lease` to a named work branch, and **denies** a forced push
  that names `develop`, `release/*`, `HEAD`, `--all` or `--mirror`.
- **Squash merging is off in the GitHub settings.** A PR lands by rebase or merge commit.

## Alternatives considered

- **Squash, with merges of `develop` into the branch.** Never needs a forced push, but `develop` loses the reason for
  each commit.
- **Very small PRs, with squash.** One change per PR, at the cost of more approvals for the maintainer.

## Consequences

- Claude Code evaluates permission rules before the auto-mode check, so an allowed push doesn't wait.
- A rule matches the command text. That is why CLAUDE.md fixes its form; any other form goes back to the auto-mode check.
- Project allow rules apply only once the folder is trusted in Claude Code. Deny rules always apply.
- The rules cover Claude Code only. For everything else, a GitHub ruleset blocks force pushes to `develop` with an empty
  bypass list.

## Revisit when

- Claude Code stops a push that uses the form in CLAUDE.md.
- The default branch changes: the deny rules name `develop`.

## References

- [Claude Code permissions](https://code.claude.com/docs/en/permissions)
- [Claude Code permission modes](https://code.claude.com/docs/en/permission-modes#how-the-classifier-evaluates-actions)
