# ADR 0032 — Git hooks are installed as stubs, not copies

- **Status:** Accepted
- **Date:** 2026-12-26
- **Supersedes:** —
- **Amends:** [ADR 0014](0014-worktree-lifecycle-sibling-layout-and-cleanup.md), decision 5 only: the hooks still go into
  `$(git rev-parse --git-common-dir)/hooks`, but as stubs

## Context

Every worktree shares one hooks directory, and `scripts/install-hooks.sh` runs at the start of every Claude Code session.
It copied the hooks of the branch that opened the session, so the last session decided which hooks ran in every worktree.
In another repository of the maintainer, an old branch reinstalled that way a `pre-commit` that only warned, and the
version that blocked stopped running everywhere without anyone noticing.

## Decision

The installer writes a **stub** per hook: a few lines that run `.githooks/<name>` of the worktree git is running in. The
stub is the same text on every branch, so it doesn't matter which one installed last.

## Alternatives considered

- **Keep copying.** Simpler, but an old branch replaces everyone's hooks.
- **`git config core.hooksPath .githooks`.** Per-worktree with no installer, but it overrides the remote environment's
  global value and breaks verified commits (ADR 0014).

## Consequences

- Editing a hook takes effect on its branch at once, with no reinstall.
- A branch without a given hook runs none.
- Until every open branch has this change, a session on an old one copies its hooks back. The next session on an
  up-to-date branch fixes it.
- `scripts/test-install-hooks.sh` guards this. It runs in the `worktree-cleanup-test` CI job, to avoid a new container.

## Revisit when

- The remote environment stops owning `core.hooksPath`.
