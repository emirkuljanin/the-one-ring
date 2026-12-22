#!/usr/bin/env bash
# Pre-push QA gate (docs/qa.md, ADR 0008).
#
#   scripts/qa-gate.sh hook               Claude Code PreToolUse hook: blocks an agent's push unless
#                                         HEAD has a QA pass marker. It reads the hook JSON on stdin.
#   scripts/qa-gate.sh record <report>    Record a PASS for HEAD. The pre-push-qa skill runs this
#                                         after the final report says "QA RESULT: PASS".
#   scripts/qa-gate.sh status             Print whether HEAD has passed QA.
#   scripts/qa-gate.sh classify [base]    Print "none", "docs" or "code" for the commits in base..HEAD.
#
# Markers live in .git/qa-gate/ (in a linked worktree: .git/worktrees/<name>/qa-gate/), never committed.
# Writing one by hand defeats the gate and breaks a non-negotiable (AGENTS.md).
set -euo pipefail

gate_dir() { echo "$(git rev-parse --git-dir)/qa-gate"; }
head_sha() { git rev-parse HEAD; }

default_base() {
  git rev-parse --verify -q origin/main >/dev/null && git merge-base HEAD origin/main && return
  git rev-list --max-parents=0 HEAD | tail -1
}

cmd="${1:-}"
case "$cmd" in
  hook)
    # First layer: it stops an agent before the push runs. The second layer is .githooks/pre-push,
    # which checks the commits actually being pushed. Only exit code 2 stops a tool call, so every
    # error path below exits 2 (fail closed).
    trap 'echo "QA gate: internal error; command blocked" >&2; exit 2' ERR
    input="$(cat)"
    # One perl pass over tool_input.command. Exit codes:
    #   42 = allow, 10 = push (hooks on + marker), 12 = commit (hooks on), 11 = disables hooks (block)
    # Any other exit (bad JSON, no command field, perl missing or failing) blocks.
    rc=0
    perl -MJSON::PP -0777 -e '
      my $in = do { local $/; <STDIN> };
      my $s = eval { decode_json($in)->{tool_input}{command} };
      exit 3 unless defined $s;
      $s =~ s/\\\r?\n/ /g;      # bash line continuation
      $s =~ s/`\r?\n/ /g;       # PowerShell line continuation
      # "git <options>", with any path, case and quoting, as it starts a subcommand.
      my $opt = q{-\S+(?:\s+(?:"[^"]*"|\x27[^\x27]*\x27|[^-\s](?:\\\\\s|\S)*))?};
      my $git = qr/(?:^|[^\w.-])(?i:git)(?i:\.exe)?["\x27]?\s+(?:$opt\s+)*["\x27]?/;
      # Any command that mentions commit or push gets the real hooks check, whatever parsing says.
      my $mentions = $s =~ /\b(?:commit|push)\b/i;
      # Inside a git commit or tag only, drop the text of exactly -m, -am or --message. The flag
      # stays, so -nm keeps its -n. Double-quoted text with $(...), a backtick or \" is kept: it can
      # run a command (in PowerShell a backslash does not escape, so "a\" ; git push" runs).
      1 while $s =~ s{(${git}(?i:commit|tag)\b[^;&|\n]*?)(?<![\w-])(-a?m|--message)(\s+|=)(?:"((?:[^"\\]|\\.)*)"|\x27([^\x27]*)\x27)}
        { my ($pre, $flag, $sep, $dq) = ($1, $2, $3, defined $4);
          my $msg = $dq ? $4 : $5;
          ($dq && $msg =~ /\$\(|`|\\"/) ? "$pre$flag$sep\x01$msg\x01" : "$pre$flag${sep}MSG" }e;
      # Anything that would switch off layer 2 or the pre-commit hook. git accepts abbreviated
      # long options, hence --no-veri. Any mention of CLAUDECODE blocks: agents never need it.
      exit 11 if $s =~ /--no-veri/i
        || $s =~ /${git}(?i:commit)\b[^;&|\n]*\s-(?!-)[A-Za-z]*n[A-Za-z]*\b/
        || $s =~ /core\.hooksPath\s*=/i
        || $s =~ /${git}config\b[^;&|\n]*\bcore\.hooksPath["\x27]?\s+(?!\d*[<>]|#)[^\s;&|)<>-]/i
        || $s =~ /(?:--unset\S*|\bunset)\b[^;&|\n]*core\.hooksPath/i
        || $s =~ /(?:--)?(?:remove|rename)-section\b[^;&|\n]*\bcore\b/i
        || $s =~ /CLAUDECODE/i
        || $s =~ /GIT_CONFIG_(?:COUNT|KEY_\d+|PARAMETERS)/i
        || $s =~ /\benv\s+(?:-i\b|--ignore-environment)/
        || $s =~ /alias\.\S*=.*push/i
        || $s =~ /alias\.\S*?[=\s]+["\x27]?!?\s*(?:git\s+)?(?:commit|push)\b/i;
      exit 10 if $s =~ /${git}(?i:push)\b/;
      exit 12 if $mentions;
      exit 42;
    ' <<<"$input" || rc=$?
    case "$rc" in
      42) exit 0 ;;
      10 | 12) ;;
      11)
        echo "QA gate: agents may not skip or disable git hooks (--no-verify, commit -n, core.hooksPath," >&2
        echo "CLAUDECODE, GIT_CONFIG_*, env -i, commit/push aliases). See docs/qa.md → layer 1." >&2
        exit 2 ;;
      *)
        echo "QA gate: couldn't check the command (detector exit $rc); command blocked" >&2
        exit 2 ;;
    esac
    root="${CLAUDE_PROJECT_DIR:-$PWD}"
    # A session can work in a linked worktree of this repo (.claude/worktrees), with its own HEAD and
    # markers. The hook JSON says where the command runs; a folder of any other repo is ignored.
    # Layer 2 still checks the commits really pushed, wherever the command goes from there.
    common_dir() { git -C "$1" rev-parse --path-format=absolute --git-common-dir 2>/dev/null; }
    # $2 as seen from $1. Git reads a relative core.hooksPath from the top of the checkout, so do the same.
    real_dir() { (cd "$1" 2>/dev/null && cd "$2" 2>/dev/null && pwd -P); }
    cwd="$(perl -CO -MJSON::PP -0777 -ne 'my $c = decode_json($_)->{cwd}; print $c if defined $c' <<<"$input")"
    if [[ -n "$cwd" ]] && at="$(common_dir "$cwd")" && [[ "$at" == "$(common_dir "$root")" ]]; then
      root="$(git -C "$cwd" rev-parse --show-toplevel)"
    fi
    # The real state, whatever the command looks like: commits and pushes need the repo's hooks
    # (gitleaks pre-commit, layer 2 pre-push) to be on, and their files to be there.
    top="$(git -C "$root" rev-parse --show-toplevel 2>/dev/null || true)"
    hooks="$(git -C "$root" config --get core.hooksPath 2>/dev/null || true)"
    hooks_dir=""
    if [[ "$hooks" == ".githooks" ]]; then
      hooks_dir="$top/.githooks"
    # Claude Code gives a worktree the full path of the main checkout's hooks: that's "on" too.
    elif [[ -n "$hooks" ]] && main_hooks="$(real_dir "$(common_dir "$root")" ../.githooks)" &&
      [[ "$(real_dir "$top" "$hooks")" == "$main_hooks" ]]; then
      hooks_dir="$main_hooks"
    fi
    if [[ -z "$hooks_dir" ]]; then
      echo "QA gate: the git hooks are off (core.hooksPath is '${hooks:-unset}', not .githooks)." >&2
      echo "Commits and pushes are blocked until the owner runs: git config core.hooksPath .githooks" >&2
      exit 2
    fi
    if [[ -z "$top" || ! -s "$hooks_dir/pre-commit" || ! -s "$hooks_dir/pre-push" ]]; then
      echo "QA gate: .githooks/pre-commit or .githooks/pre-push is missing or empty; command blocked." >&2
      exit 2
    fi
    [[ "$rc" == 12 ]] && exit 0
    sha="$(git -C "$root" rev-parse HEAD 2>/dev/null)" || { echo "QA gate: can't read HEAD in $root; push blocked" >&2; exit 2; }
    gate="$(git -C "$root" rev-parse --absolute-git-dir)/qa-gate"
    if [[ -f "$gate/$sha" ]]; then
      exit 0
    fi
    {
      echo "Push blocked by the QA gate: commit ${sha:0:7} has no passing QA record."
      echo "Run the pre-push-qa skill (.claude/skills/pre-push-qa/SKILL.md): automated checks, the"
      echo "qa-reviewer and code-analyzer agents, fix critical/major findings, ask the owner about"
      echo "minor findings and suggestions (docs/qa.md mode), then 'scripts/qa-gate.sh record <report>'."
    } >&2
    exit 2
    ;;

  record)
    report="${2:?usage: qa-gate.sh record <report.md>}"
    [[ -f "$report" ]] || { echo "report not found: $report" >&2; exit 1; }
    grep -q '^QA RESULT: PASS' "$report" || { echo "report has no 'QA RESULT: PASS' line; not recording" >&2; exit 1; }
    st="$(git status --porcelain --untracked-files=no)" || { echo "git status failed; not recording" >&2; exit 1; }
    if [[ -n "$st" ]]; then
      echo "working tree has uncommitted changes; commit the QA fixes first, then record" >&2
      exit 1
    fi
    sha="$(head_sha)"
    dir="$(gate_dir)"
    mkdir -p "$dir/reports"
    cp "$report" "$dir/reports/$sha.md"
    printf 'passed %s\nreport reports/%s.md\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$sha" > "$dir/$sha"
    echo "QA pass recorded for ${sha:0:7}"
    ;;

  status)
    sha="$(head_sha)"
    if [[ -f "$(gate_dir)/$sha" ]]; then echo "passed ${sha:0:7}"; else echo "not reviewed ${sha:0:7}"; exit 1; fi
    ;;

  classify)
    base="${2:-$(default_base)}"
    files="$(git diff --name-only "$base"..HEAD)"
    if [[ -z "$files" ]]; then echo none; exit 0; fi
    # docs-only = Markdown anywhere, or images under docs/ (docs/qa.md → What runs)
    if grep -Eivq '(\.md$)|(^docs/.*\.(png|jpe?g|gif|svg|webp)$)' <<<"$files"; then echo code; else echo docs; fi
    ;;

  *)
    sed -n '2,12p' "$0" >&2
    exit 1
    ;;
esac
