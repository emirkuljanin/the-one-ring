#!/usr/bin/env bash
# Regression table for the QA gate: layer 1 (scripts/qa-gate.sh hook) and layer 2 (.githooks/pre-push).
# Run: bash scripts/qa-gate-test.sh   (uses a throwaway repo, so HEAD there has no QA marker)
set -uo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
# Every temp folder is listed here and removed on exit, even if a check fails partway.
temps=()
trap 'rm -rf ${temps[@]+"${temps[@]}"}' EXIT
# A failed mktemp must stop the script: git -C "" would act on the current (real) repo.
tmp="$(mktemp -d)" && [[ -d "$tmp" ]] || { echo "mktemp failed" >&2; exit 1; }
temps+=("$tmp")
git -C "$tmp" init -q && git -C "$tmp" -c user.email=t@t -c user.name=t commit -q --allow-empty -m init
git -C "$tmp" config core.hooksPath .githooks   # hooks "on", as in a set-up clone
stub_hooks() { mkdir -p "$1/.githooks" && for h in pre-commit pre-push; do printf '#!/bin/sh\nexit 0\n' > "$1/.githooks/$h"; done; }
stub_hooks "$tmp"
sha="$(git -C "$tmp" rev-parse HEAD)"
zeros=0000000000000000000000000000000000000000
export CLAUDE_PROJECT_DIR="$tmp"
fail=0

json() { perl -MJSON::PP -e 'print encode_json({tool_name => "Bash", tool_input => {command => $ARGV[0], description => $ARGV[1]}})' "$1" "${2:-}"; }
expect() { # want got label
  if [[ "$2" == "$1" ]]; then echo "ok   $2  $3"; else echo "FAIL $2 (want $1)  $3"; fail=1; fi
}
hook() { # json [env...] -> exit code, run from another directory, or from $from
  local j="$1"; shift
  (cd "${from:-$here/../rust}" 2>/dev/null || cd /; printf '%s' "$j" | env "$@" bash "$here/qa-gate.sh" hook >/dev/null 2>&1)
  echo $?
}
check() { expect "$1" "$(hook "$(json "$2" "${4:-}")")" "$3"; }

echo "-- layer 1: pushes are blocked"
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
check 2 'GIT push' 'upper case'
check 2 'Git.EXE push' 'mixed-case exe'
check 2 'git "push"' 'quoted subcommand'
check 2 $'git \\\npush' 'bash line continuation'
check 2 $'git `\npush' 'PowerShell line continuation'
check 2 'git -C repo push' '-C dir'
check 2 'git -C "/c/my dir" push' '-C quoted dir'
check 2 'git -C my\ dir push' '-C escaped space'
check 2 'git -c core.x=y push origin' '-c k=v'
check 2 'git --no-pager push' 'option without value'
check 2 'git push --dry-run && git push' 'dry run then real push'
check 2 'git commit -am x && git push' 'commit then push'
check 2 'git commit -m "$(git push)"' 'push in a $( ) message'
check 2 'git commit -m "`git push`"' 'push in a backtick message'

echo "-- layer 1: switching off the git hooks is blocked"
check 2 'git commit --no-verify -m x' '--no-verify'
check 2 'git commit -nm x' 'commit -n'
check 2 'git config core.hooksPath /dev/null' 'set core.hooksPath'
check 2 'git -c core.hooksPath=x commit -m y' '-c core.hooksPath='
check 2 'git config --unset core.hooksPath' 'unset core.hooksPath'
check 2 'CLAUDECODE= git status' 'blank CLAUDECODE'
check 2 '$env:CLAUDECODE = ""' 'PowerShell CLAUDECODE'
check 2 'Remove-Item env:CLAUDECODE' 'Remove-Item CLAUDECODE'
check 2 'unset CLAUDECODE' 'unset CLAUDECODE'
check 2 'env -u CLAUDECODE git status' 'env -u CLAUDECODE'
check 2 'env -i git status' 'env -i'
check 2 'git -c alias.p=push p' 'push alias'
check 2 'git commit --no-veri -m x' 'abbreviated --no-verify'
check 2 'del env:CLAUDECODE' 'PowerShell del alias'
check 2 'ri Env:CLAUDECODE' 'PowerShell ri alias'
check 2 'export -n CLAUDECODE' 'export -n'
check 2 'declare +x CLAUDECODE' 'declare +x'
check 2 'env --unset=CLAUDECODE git status' 'env --unset='
check 2 'git config core.hooksPath ""' 'blank core.hooksPath'
check 2 'git config --local core.hooksPath x' '--local core.hooksPath'
check 2 'git config set core.hooksPath x' 'set subcommand'
check 2 'git config unset core.hooksPath' 'unset subcommand'
check 2 'git config --unset --local core.hooksPath' '--unset after flags'
check 2 'git config --remove-section core' 'remove the core section'
check 2 'rm env:CLAUDECODE' 'PowerShell rm alias'
check 2 'git commit -m "a\" ; git push ; echo \"b"' 'PowerShell quote trick'
check 2 'git commit -nm "x"' 'commit -n, quoted message'
check 2 "git commit -anm 'x'" 'commit -an, quoted message'
check 2 "git commit -nam 'x'" 'commit -na, quoted message'
check 2 'pwsh -Com "git push origin main"' 'push behind pwsh -Com'
check 2 'bash -cm "git push"' 'push behind -cm'
check 2 'GIT_CONFIG_COUNT=1 GIT_CONFIG_KEY_0=core.hooksPath GIT_CONFIG_VALUE_0=x git commit -m y' 'env-var config'

check 2 'git -c "alias.ci=commit -n" ci -m x' 'commit -n alias via -c'
check 2 'git -c alias.ci=commit ci -n -m x' 'commit alias via -c'
check 2 'git config alias.ci "commit -n"' 'commit alias via config'
check 2 "echo '-m \"' ; git push ; echo '\"'" 'quote trick hides a push'
check 2 "echo '-m \"' ; git commit -n -m x ; echo '\"'" 'quote trick hides commit -n'
check 2 "grep -rn 'commit -m \"' docs ; git push origin main ; echo \"done\"" 'grep with -m quote, then push'

echo "-- layer 1: everything else is allowed"
check 0 'git status && git log' 'no push'
check 0 'git commit -m "Gate git push behind QA"' 'push only in -m message'
check 0 'git commit -am "Gate git push behind QA"' 'push only in -am message'
check 0 'git commit -m "Fix the connection screen"' 'message with an n word'
check 0 'git commit -F msg.txt && echo "- Commit -n notes"' '-n text outside a git commit'
check 0 $'git commit -F m.txt\n# - Commit -n handling notes' '-n on a later line'
check 0 'git status' 'push only in description' 'Check state before git push'
check 0 'git log --oneline | grep push' 'grep push'
check 0 'git config --get core.hooksPath' 'read core.hooksPath'
check 0 'git config --get core.hooksPath       # must print .githooks' 'read with a comment'
check 0 'git config --get core.hooksPath 2>/dev/null' 'read, stderr redirected'
check 0 'git config --get core.hooksPath > out.txt' 'read into a file'
check 0 "$(sed -n '/^git config --get core.hooksPath/p' "$here/../.claude/skills/pre-push-qa/SKILL.md")" 'the pre-push-qa skill line'
check 0 'gh pr create' 'gh'
check 0 'git pushx' 'other word'

echo "-- layer 1: errors fail closed"
expect 2 "$(hook '{"tool_input":{"command":"cd x\ngit push"')" 'truncated JSON'
expect 2 "$(hook '{"tool_input":{}}')" 'no command field'
expect 2 "$(hook "$(json 'git status')" PERL5OPT=-MNoSuchModule)" 'perl fails'
mkdir -p "$tmp/fakebin" && printf '#!/bin/sh\nexit 127\n' > "$tmp/fakebin/perl" && chmod +x "$tmp/fakebin/perl"
expect 2 "$(hook "$(json 'git status')" PATH="$tmp/fakebin:$PATH")" 'perl missing'
unborn="$(mktemp -d)" && [[ -d "$unborn" ]] || { echo "mktemp failed" >&2; exit 1; }; temps+=("$unborn")   # hooks on and present, but no commit yet: only HEAD can't be read
git -C "$unborn" init -q && git -C "$unborn" config core.hooksPath .githooks && stub_hooks "$unborn"
err="$( (printf '%s' "$(json 'git push')" | CLAUDE_PROJECT_DIR="$unborn" bash "$here/qa-gate.sh" hook) 2>&1 >/dev/null)"; rc=$?
expect 2 "$rc" 'HEAD unreadable'
expect yes "$([[ "$err" == *"can't read HEAD"* ]] && echo yes || echo no)" 'HEAD unreadable hits its own branch'

echo "-- layer 1: commits and pushes need the hooks on (real config, not the command text)"
off="$(mktemp -d)" && [[ -d "$off" ]] || { echo "mktemp failed" >&2; exit 1; }; temps+=("$off")
git -C "$off" init -q && git -C "$off" -c user.email=t@t -c user.name=t commit -q --allow-empty -m init
expect 2 "$(hook "$(json 'git commit -F m.txt')" CLAUDE_PROJECT_DIR="$off")" 'commit, hooks off'
expect 2 "$(hook "$(json 'git push')" CLAUDE_PROJECT_DIR="$off")" 'push, hooks off'
expect 0 "$(hook "$(json 'git status')" CLAUDE_PROJECT_DIR="$off")" 'status, hooks off'
git -C "$off" config core.hooksPath /dev/null
expect 2 "$(hook "$(json 'git commit -F m.txt')" CLAUDE_PROJECT_DIR="$off")" 'commit, hooks pointed elsewhere'
check 0 'git commit -F m.txt' 'commit, hooks on'
check 0 "git commit -m 'Title' -m '- Add the -n handling'" 'two -m messages'
mv "$tmp/.githooks/pre-commit" "$tmp/pre-commit.bak"
check 2 'git commit -F m.txt' 'commit, pre-commit file missing'
check 2 "echo '-m \"' ; git commit -m x ; echo '\"'" 'hidden commit, pre-commit file missing'
mv "$tmp/pre-commit.bak" "$tmp/.githooks/pre-commit"
: > "$tmp/.githooks/pre-push"
check 2 'git commit -F m.txt' 'commit, pre-push file empty'
stub_hooks "$tmp"

echo "-- layer 1: a recorded pass unlocks the push"
printf 'QA RESULT: PASS\n' > "$tmp/report.md"
(cd "$tmp" && bash "$here/qa-gate.sh" record "$tmp/report.md" >/dev/null)
expect 0 "$(hook "$(json 'git push')")" 'marked HEAD'

echo "-- layer 1: a linked worktree is judged by its own commit and hooks"
empty_commit() { git -C "$1" -c user.email=t@t -c user.name=t commit -q --allow-empty -m "$2"; }
at() { perl -MJSON::PP -e 'print encode_json({cwd => $ARGV[0], tool_input => {command => $ARGV[1]}})' "$1" "$2"; }
main="$(git -C "$tmp" rev-parse --show-toplevel)"   # a drive path on Windows, as Claude Code sends it
wt="$main/wt"
git -C "$tmp" worktree add -q -b side "$wt" || { echo "worktree add failed" >&2; exit 1; }
stub_hooks "$wt" && mkdir -p "$wt/sub" && empty_commit "$wt" side
expect 2 "$(hook "$(at "$wt" 'git push')")" 'worktree without a pass, main checkout has one'
expect 0 "$(hook "$(at "$off" 'git push')")" "another repo's folder: the project has a pass, the other repo's hooks are off"
expect 0 "$(hook "$(at "$wt/gone" 'git push')")" 'missing folder: the project has a pass'
(cd "$wt" && bash "$here/qa-gate.sh" record "$tmp/report.md" >/dev/null)
empty_commit "$tmp" newer
expect 0 "$(hook "$(at "$wt" 'git push')")" 'worktree with a pass, main checkout has none'
expect 0 "$(hook "$(at "$wt/sub" 'git push')")" 'subfolder of that worktree'
expect 2 "$(hook "$(at "$main" 'git push')")" 'main checkout without a pass, worktree has one'
git -C "$off" config core.hooksPath .githooks && stub_hooks "$off"
(cd "$off" && bash "$here/qa-gate.sh" record "$tmp/report.md" >/dev/null)
expect 0 "$(hook "$(at "$off" 'git push')" CLAUDE_PROJECT_DIR="$off")" 'the other repo has a pass of its own'
expect 2 "$(hook "$(at "$off" 'git push')")" "another repo's pass doesn't count for the project"
mv "$wt/.githooks/pre-commit" "$tmp/pre-commit.bak"
expect 2 "$(hook "$(at "$wt" 'git commit -F m.txt')")" 'worktree on its own hooks, pre-commit file missing there'
mv "$tmp/pre-commit.bak" "$wt/.githooks/pre-commit"
mkdir -p "$main/sub"
expect 0 "$(from="$main/sub" hook "$(at "$main/sub" 'git commit -F m.txt')")" 'commit from a subfolder, hooks on'
git -C "$main" config core.hooksPath ../.githooks   # exists as seen from sub/, but git looks from the top
expect 2 "$(from="$main/sub" hook "$(at "$main/sub" 'git commit -F m.txt')")" 'relative hooks path that git would not find'
git -C "$main" config core.hooksPath .githooks
git -C "$tmp" config extensions.worktreeConfig true
git -C "$wt" config --worktree core.hooksPath "$main/.githooks"
expect 0 "$(hook "$(at "$wt" 'git push')")" "worktree on the main checkout's hooks, by full path"
mv "$tmp/.githooks/pre-push" "$tmp/pre-push.bak"
expect 2 "$(hook "$(at "$wt" 'git commit -F m.txt')")" 'the same, pre-push file missing there'
mv "$tmp/pre-push.bak" "$tmp/.githooks/pre-push"
git -C "$wt" config --worktree core.hooksPath "$(git -C "$off" rev-parse --show-toplevel)/.githooks"
expect 2 "$(hook "$(at "$wt" 'git commit -F m.txt')")" "worktree, another repo's hooks"

echo "-- layer 2: .githooks/pre-push"
git -C "$tmp" -c user.email=t@t -c user.name=t commit -q --allow-empty -m next
new="$(git -C "$tmp" rev-parse HEAD)"
prepush() { (cd "$tmp" && printf "$1" | env "${@:2}" sh "$here/../.githooks/pre-push" origin x >/dev/null 2>&1); echo $?; }
expect 1 "$(prepush "refs/heads/main $new refs/heads/main $sha\n" CLAUDECODE=1)" 'agent, unmarked tip'
expect 0 "$(prepush "refs/heads/main $new refs/heads/main $sha\n" -u CLAUDECODE)" 'owner, unmarked tip (warns)'
expect 0 "$(prepush "refs/heads/main $sha refs/heads/main $zeros\n" CLAUDECODE=1)" 'agent, marked tip'
expect 0 "$(prepush "(delete) $zeros refs/heads/old $sha\n" CLAUDECODE=1)" 'agent, branch deletion'
expect 1 "$(prepush "refs/heads/main $new refs/heads/main $sha" CLAUDECODE=1)" 'agent, no trailing newline'

exit $fail
