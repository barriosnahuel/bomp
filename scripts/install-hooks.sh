#!/usr/bin/env bash
#
# Installs the repo's git hooks into the repo's actual hooks directory
# ($(git rev-parse --git-common-dir)/hooks) as STUBS: each installed hook only hands over to
# .githooks/<name> of the worktree git is running it in.
#
# Why a stub and not a copy: every worktree shares that directory, and this script runs at the start
# of every Claude Code session. With a copy, the branch that opened the last session decides which
# hooks run everywhere. The stub is the same text on every branch, so each one runs its own version.
# Rationale: ADR 0032. Covered by scripts/test-install-hooks.sh.
#
# Why not `git config core.hooksPath .githooks`: the remote (CCR) environment sets core.hooksPath
# globally to install commit-signing / Co-authored-by hooks (~/.ccr-git-hooks). A repo-local value
# would override that and silently break verified commits. CCR's hooks are passthroughs that chain to
# $(git rev-parse --git-common-dir)/hooks/<name> — exactly where the stubs go.
#
# Idempotent: re-running only rewrites a hook whose stub changed. A committed SessionStart hook
# (.claude/settings.json) re-runs this every session, so a fresh clone self-arms.

set -euo pipefail

root="$(git rev-parse --show-toplevel)"
hooks_dir="$(git rev-parse --git-common-dir)/hooks"
src_dir="$root/.githooks"

if [ ! -d "$src_dir" ]; then
  echo "✘ $src_dir not found — run from inside the repo." >&2
  exit 1
fi

mkdir -p "$hooks_dir"

# The stub depends only on the hook's name. `exec` keeps the exit status, arguments and stdin git
# gives the hook. The `bash` fallback covers a checkout that lost the executable bit.
stub_for() {
  cat <<EOF
#!/usr/bin/env bash
# Installed by scripts/install-hooks.sh — do not edit: every Claude Code session rewrites it.
# Runs .githooks/$1 of the current worktree, so each branch runs its own version.
root="\$(git rev-parse --show-toplevel 2>/dev/null)" || exit 0
hook="\$root/.githooks/$1"
[ -f "\$hook" ] || exit 0
[ -x "\$hook" ] && exec "\$hook" "\$@"
exec bash "\$hook" "\$@"
EOF
}

installed=0
for src in "$src_dir"/*; do
  [ -f "$src" ] || continue
  name="$(basename "$src")"
  dest="$hooks_dir/$name"
  stub="$(stub_for "$name")"
  if [ -f "$dest" ] && [ "$(cat "$dest")" = "$stub" ]; then
    continue  # already up to date
  fi
  printf '%s\n' "$stub" >"$dest"
  chmod +x "$dest"
  echo "✓ installed hook: $name"
  installed=$((installed + 1))
done

if [ "$installed" -eq 0 ]; then
  echo "✓ git hooks already up to date."
fi

exit 0
