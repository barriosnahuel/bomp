#!/usr/bin/env bash
#
# Behaviour test for scripts/install-hooks.sh (ADR 0032).
#
# Every worktree shares one hooks directory and every Claude Code session runs the installer. This
# asserts that each branch runs its own hook version, whichever branch installed last.
#
# Pure bash + git, no network: it builds a throwaway repo with two branches, one worktree each, with
# different pre-commit hooks that log which version ran.
#
# Run locally or in CI:  ./scripts/test-install-hooks.sh

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
INSTALLER="${INSTALLER:-$SCRIPT_DIR/install-hooks.sh}"

fails=0
pass() { echo "  ✓ $1"; }
fail() {
  echo "  ✘ $1"
  fails=$((fails + 1))
}

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
export GIT_AUTHOR_NAME=t GIT_AUTHOR_EMAIL=t@t GIT_COMMITTER_NAME=t GIT_COMMITTER_EMAIL=t@t

log="$tmp/ran.log"

# Writes a hook that logs its version, its arguments and its stdin, then exits with the given
# status. Git gives arguments to some hooks and stdin to others. The stub must pass both.
write_hook() { # <path> <version> <exit status>
  mkdir -p "$(dirname "$1")"
  cat >"$1" <<EOF
#!/usr/bin/env bash
stdin="\$(cat 2>/dev/null || true)"
echo "$2 args=[\$*] stdin=[\$stdin]" >>"$log"
exit $3
EOF
  chmod +x "$1"
}

main="$tmp/repo"
git init -q -b main "$main"
write_hook "$main/.githooks/pre-commit" A 0
cp "$INSTALLER" "$main/install-hooks.sh"
git -C "$main" add -A
git -C "$main" commit -q --no-verify -m base

git -C "$main" branch b
other="$tmp/repo-b"
git -C "$main" worktree add -q "$other" b
write_hook "$other/.githooks/pre-commit" B 0
git -C "$other" add -A
git -C "$other" commit -q --no-verify -m "hook B"

hooks_dir="$(git -C "$main" rev-parse --path-format=absolute --git-common-dir)/hooks"

commit_in() { # <worktree> <file>
  : >"$log"
  echo x >"$1/$2"
  git -C "$1" add "$2"
  git -C "$1" commit -q -m "$2" </dev/null >/dev/null 2>&1
  echo $?
}

check_each_runs_its_own() { # <label>
  local status
  status="$(commit_in "$main" "f-$1-main")"
  if [ "$status" = 0 ] && grep -q '^A ' "$log" && ! grep -q '^B ' "$log"; then
    pass "$1: a commit on main runs the hook of main (A)"
  else
    fail "$1: a commit on main ran $(tr '\n' ' ' <"$log")(exit $status), expected A"
  fi
  status="$(commit_in "$other" "f-$1-b")"
  if [ "$status" = 0 ] && grep -q '^B ' "$log" && ! grep -q '^A ' "$log"; then
    pass "$1: a commit on branch b runs the hook of b (B)"
  else
    fail "$1: a commit on b ran $(tr '\n' ' ' <"$log")(exit $status), expected B"
  fi
}

echo "▸ The last session was on branch b"
(cd "$other" && bash ./install-hooks.sh >/dev/null)
check_each_runs_its_own "installed from b"

echo "▸ The last session was on main"
(cd "$main" && bash ./install-hooks.sh >/dev/null)
check_each_runs_its_own "installed from main"

echo "▸ A hook that rejects a commit rejects it only on its branch"
write_hook "$other/.githooks/pre-commit" B 1
git -C "$other" add -A
git -C "$other" commit -q --no-verify -m "hook B rejects"
status="$(commit_in "$other" f-reject-b)"
if [ "$status" != 0 ]; then
  pass "the exit status of the branch hook reaches git, and git rejects the commit"
else
  fail "the hook of b exits with 1, but the commit passed"
fi
git -C "$other" reset -q
status="$(commit_in "$main" f-reject-main)"
if [ "$status" = 0 ]; then
  pass "main still commits with its own hook"
else
  fail "main got the rejection of branch b (exit $status)"
fi

echo "▸ Arguments and stdin reach the branch hook"
: >"$log"
(cd "$main" && echo "line" | "$hooks_dir/pre-commit" one two)
if grep -q '^A args=\[one two\] stdin=\[line\]' "$log"; then
  pass "the stub passes the arguments and stdin without changes"
else
  fail "the hook got: $(cat "$log")"
fi

echo "▸ A branch without the hook does not run the hook of a different branch"
rm "$other/.githooks/pre-commit"
git -C "$other" add -A
git -C "$other" commit -q --no-verify -m "no hook"
status="$(commit_in "$other" f-no-hook)"
if [ "$status" = 0 ] && [ ! -s "$log" ]; then
  pass "without .githooks/pre-commit on the branch, the stub does nothing"
else
  fail "the branch without a hook ran $(tr '\n' ' ' <"$log")(exit $status)"
fi

echo "▸ Idempotent"
out="$(cd "$main" && bash ./install-hooks.sh)"
if [ "$out" = "✓ git hooks already up to date." ]; then
  pass "a second install writes nothing"
else
  fail "the second install printed: $out"
fi

echo
if [ "$fails" -eq 0 ]; then
  echo "✅ all install-hooks behaviour tests passed"
  exit 0
fi
echo "❌ $fails assertion(s) failed"
exit 1
