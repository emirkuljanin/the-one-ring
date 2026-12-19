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
# Markers live in .git/qa-gate/, so they're never committed. Writing one by hand defeats the
# gate and breaks a non-negotiable (AGENTS.md).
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
    #   42 = no push (allow), 10 = push (check the marker), 11 = would disable the git hooks (block)
    # Any other exit (bad JSON, no command field, perl missing or failing) blocks.
    rc=0
    perl -MJSON::PP -0777 -e '
      my $in = do { local $/; <STDIN> };
      my $s = eval { decode_json($in)->{tool_input}{command} };
      exit 3 unless defined $s;
      $s =~ s/\\\r?\n/ /g;      # bash line continuation
      $s =~ s/`\r?\n/ /g;       # PowerShell line continuation
      # Ignore -m / -am / --message text, unless it can run a command ($(...) or a backtick).
      $s =~ s{(?<![\w-])(?:-[A-Za-z]*m|--message)(?:\s+|=)(?:"((?:[^"\\]|\\.)*)"|\x27([^\x27]*)\x27)}
             { my ($all, $msg) = ($&, $1); (defined $msg && $msg =~ /\$\(|`|\\"/) ? $all : "" }ge;
      # (A \" keeps the text: in PowerShell a backslash doesn\x27t escape, so "a\" ; git push" runs it.)
      # "git <options>", with any path, case and quoting, as it starts a subcommand.
      my $opt = q{-\S+(?:\s+(?:"[^"]*"|\x27[^\x27]*\x27|[^-\s](?:\\\\\s|\S)*))?};
      my $git = qr/(?:^|[^\w.-])(?i:git)(?i:\.exe)?["\x27]?\s+(?:$opt\s+)*["\x27]?/;
      # Anything that would switch off layer 2 or the pre-commit hook. git accepts abbreviated
      # long options, hence --no-veri. Any mention of CLAUDECODE blocks: agents never need it.
      exit 11 if $s =~ /--no-veri/i
        || $s =~ /${git}(?i:commit)\b[^;&|\n]*\s-(?!-)[A-Za-z]*n[A-Za-z]*\b/
        || $s =~ /core\.hooksPath\s*=/i
        || $s =~ /${git}config\b[^;&|\n]*\bcore\.hooksPath["\x27]?\s+(?!\d*[<>]|#)[^\s;&|)<>-]/i
        || $s =~ /(?:--unset\S*|\bunset)\b[^;&|\n]*core\.hooksPath/i
        || $s =~ /(?:--)?(?:remove|rename)-section\b[^;&|\n]*\bcore\b/i
        || $s =~ /CLAUDECODE/i
        || $s =~ /\benv\s+(?:-i\b|--ignore-environment)/
        || $s =~ /alias\.\S*=.*push/i;
      exit 10 if $s =~ /${git}(?i:push)\b/;
      exit 42;
    ' <<<"$input" || rc=$?
    case "$rc" in
      42) exit 0 ;;
      10) ;;
      11)
        echo "QA gate: agents may not skip or disable git hooks (--no-verify, commit -n, core.hooksPath," >&2
        echo "CLAUDECODE, env -i, push aliases). See AGENTS.md → Git workflow." >&2
        exit 2 ;;
      *)
        echo "QA gate: couldn't check the command (detector exit $rc); command blocked" >&2
        exit 2 ;;
    esac
    root="${CLAUDE_PROJECT_DIR:-$PWD}"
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
