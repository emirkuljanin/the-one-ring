#!/usr/bin/env bash
# Regression table for the QA gate hook (scripts/qa-gate.sh hook). Run: bash scripts/qa-gate-test.sh
# It needs HEAD to have no QA marker, so it uses a throwaway repo.
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
git -C "$tmp" init -q && git -C "$tmp" -c user.email=t@t -c user.name=t commit -q --allow-empty -m init
export CLAUDE_PROJECT_DIR="$tmp"
fail=0

check() { # expected-exit json-command label
  local json out
  json="$(perl -MJSON::PP -e 'print encode_json({tool_name => "Bash", tool_input => {command => $ARGV[0], description => $ARGV[1]}})' "$2" "${4:-}")"
  (cd "$here/../rust" 2>/dev/null || cd /; printf '%s' "$json" | bash "$here/qa-gate.sh" hook >/dev/null 2>&1)
  out=$?
  if [[ "$out" == "$1" ]]; then echo "ok   $out  $3"; else echo "FAIL $out (want $1)  $3"; fail=1; fi
}

# Blocked (2)
check 2 'git push' 'plain'
check 2 'git push origin main' 'with remote'
check 2 $'git add -A\ngit push' 'second line'
check 2 $'cd x\r\ngit push' 'CRLF'
check 2 $'true;\tgit push' 'tab'
check 2 'git push; git status' 'followed by ;'
check 2 'git push&&echo' 'followed by &&'
check 2 'git push|tee x' 'piped'
check 2 '(git push)' 'subshell'
check 2 'cd C:\x; git push' 'PowerShell chain'
check 2 '/usr/bin/git push' 'absolute path'
check 2 '& "C:\Program Files\Git\cmd\git.exe" push' 'PowerShell exe path'
check 2 'git -C repo push' '-C dir'
check 2 'git -C "/c/my dir" push' '-C quoted dir'
check 2 'git -c core.x=y push origin' '-c k=v'
check 2 'git push --dry-run && git push' 'dry run then real push'
check 2 'git commit -am x && git push' 'commit then push'
# Allowed (0)
check 0 'git status && git log' 'no push'
check 0 'git commit -m "Gate git push behind QA"' 'push only in -m message'
check 0 'git status' 'push only in description' 'Check state before git push'
check 0 'git log --oneline | grep push' 'grep push'
check 0 'gh pr create' 'gh'
check 0 'git pushx' 'other word'

exit $fail
