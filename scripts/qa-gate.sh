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
    # which checks the commits actually being pushed.
    input="$(cat)"
    # Look only at tool_input.command, not the description. If the JSON can't be parsed, match
    # the raw input, which fails closed.
    cmdline="$(perl -MJSON::PP -0777 -e 'binmode STDOUT, ":encoding(UTF-8)"; my $in = do { local $/; <STDIN> };
      my $c = eval { decode_json($in)->{tool_input}{command} }; print defined $c ? $c : $in' <<<"$input")" \
      || cmdline="$input"
    # A git push anywhere: on any line, after any separator, via any git path (/usr/bin/git,
    # "C:\...\git.exe"), after options such as -C <dir> or -c k=v. The text of -m messages is
    # ignored. Other mentions of "git push" inside strings block (fail closed), so keep it out of
    # heredoc commit messages.
    if ! perl -0777 -e 'my $s = do { local $/; <STDIN> };
      $s =~ s/(?:-m|--message)(?:\s+|=)(?:"(?:[^"\\]|\\.)*"|\x27[^\x27]*\x27)//g;
      exit($s =~ /(?:^|[^\w.-])git(?:\.exe)?["\x27]?\s+(?:-\S+(?:\s+(?:"[^"]*"|\x27[^\x27]*\x27|[^-\s]\S*))?\s+)*push\b/ ? 0 : 1)' \
      <<<"$cmdline"; then
      exit 0
    fi
    # From here on, any failure blocks: only exit code 2 stops the tool call.
    trap 'echo "QA gate: internal error; push blocked" >&2; exit 2' ERR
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
    if git status --porcelain --untracked-files=no | grep -q .; then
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
    if grep -Evq '(\.md$)|(^docs/images/)' <<<"$files"; then echo code; else echo docs; fi
    ;;

  *)
    sed -n '2,12p' "$0" >&2
    exit 1
    ;;
esac
