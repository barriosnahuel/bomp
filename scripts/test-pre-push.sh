#!/usr/bin/env bash
#
# Behaviour test for .githooks/pre-push (ADR 0033): when does it run the Gradle linters?
#
# Pure bash + git, no network and no Gradle: it builds a throwaway repo where the guards and
# `gradlew` are fakes that log their name, then feeds the hook the lines git would send.
#
# Run locally or in CI:  ./scripts/test-pre-push.sh

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
HOOK="${HOOK:-$SCRIPT_DIR/../.githooks/pre-push}"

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
unset PREPUSH_FULL

repo="$tmp/repo"
log="$tmp/ran.log"
zeros=0000000000000000000000000000000000000000
unknown=1111111111111111111111111111111111111111

git init -q -b develop "$repo"
mkdir "$repo/scripts"
# The fakes: every guard the hook names, plus gradlew.
fakes="$(grep -o '^\./scripts/[a-z-]*\.sh' "$HOOK" | sort -u) ./gradlew"
for fake in $fakes; do
  printf '#!/usr/bin/env bash\necho "%s $*" >>"%s"\n' "$fake" "$log" >"$repo/$fake"
  chmod +x "$repo/$fake"
done
cp "$HOOK" "$repo/pre-push"
chmod +x "$repo/pre-push"
git -C "$repo" add -A
git -C "$repo" commit -q -m base
base="$(git -C "$repo" rev-parse HEAD)"
git -C "$repo" update-ref refs/remotes/origin/develop "$base"

# Starts from the base commit, changes the given files and prints the new commit.
commit_files() { # <file>...
  git -C "$repo" checkout -q --detach "$base"
  local file
  for file in "$@"; do
    mkdir -p "$repo/$(dirname "$file")"
    echo x >"$repo/$file"
  done
  git -C "$repo" add -A
  git -C "$repo" commit -q -m change
  git -C "$repo" rev-parse HEAD
}

# Runs the hook for one pushed ref and checks which half ran.
expect() { # <label> <yes|no: linters> <remote sha> <file>...
  local label="$1" want="$2" remote="$3" sha got=no guards=no
  shift 3
  sha="$(commit_files "$@")"
  : >"$log"
  (cd "$repo" && echo "refs/heads/x $sha refs/heads/x $remote" | ./pre-push) >"$tmp/out" 2>&1
  local status=$?
  grep -q '^\./gradlew ktlintCheck' "$log" && got=yes
  grep -q '^\./scripts/check-' "$log" && guards=yes
  if [ "$status" = 0 ] && [ "$got" = "$want" ] && [ "$guards" = yes ]; then
    pass "$label"
  else
    fail "$label — exit $status, linters: $got (want $want), guards: $guards"
  fi
}

echo "▸ Pushes with nothing for the linters to read"
expect "Markdown only" no "$base" README.md docs/adr/0001.md
expect "shell scripts and repo tooling" no "$base" scripts/x.sh .githooks/pre-push .circleci/config.yml .claude/settings.json
expect "a new remote branch is compared with develop" no "$zeros" README.md

echo "▸ Pushes that need the linters"
expect "a Kotlin file" yes "$base" app/src/main/kotlin/A.kt
expect "one Kotlin file among docs" yes "$base" README.md app/src/main/kotlin/A.kt CHANGELOG.md
expect "a file type nobody listed" yes "$base" config/detekt/detekt-config.yml
expect "a new remote branch with Kotlin" yes "$zeros" A.kt
expect "a remote commit this clone doesn't have" yes "$unknown" A.kt

echo "▸ When the range can't be resolved"
git -C "$repo" update-ref -d refs/remotes/origin/develop
expect "without origin/develop, the linters run" yes "$zeros" README.md
git -C "$repo" update-ref refs/remotes/origin/develop "$base"

echo "▸ Several refs, deletions and failures"
kotlin="$(commit_files B.kt)"
docs="$(commit_files B.md)"
: >"$log"
(cd "$repo" && printf 'refs/heads/a %s refs/heads/a %s\nrefs/heads/b %s refs/heads/b %s\n' "$kotlin" "$base" "$docs" "$base" | ./pre-push) >/dev/null 2>&1
if grep -q '^\./gradlew ktlintCheck' "$log"; then
  pass "Kotlin in the first of two refs still runs the linters"
else
  fail "the docs-only second ref hid the Kotlin of the first"
fi
: >"$log"
(cd "$repo" && echo "(delete) $zeros refs/heads/x $base" | ./pre-push) >/dev/null 2>&1
if [ ! -s "$log" ]; then pass "deleting a branch runs nothing"; else fail "a deletion ran: $(cat "$log")"; fi
printf '#!/usr/bin/env bash\nexit 1\n' >"$repo/gradlew"
(cd "$repo" && echo "refs/heads/x $kotlin refs/heads/x $base" | ./pre-push) >"$tmp/out" 2>&1
status=$?
if [ "$status" != 0 ] && ! grep -q -e '--no-verify' "$tmp/out"; then
  pass "a failing linter blocks the push and doesn't suggest a bypass"
else
  fail "exit $status with a failing linter: $(cat "$tmp/out")"
fi

echo
if [ "$fails" -eq 0 ]; then
  echo "✅ all pre-push behaviour tests passed"
  exit 0
fi
echo "❌ $fails assertion(s) failed"
exit 1
