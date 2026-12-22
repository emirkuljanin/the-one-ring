#!/usr/bin/env bash
# SessionStart hook: prints the local checkpoint, so a new or summarized session knows where the work stands.
# Whatever a SessionStart hook prints becomes context. No checkpoint: no output. Never fails a session start.
file="${CLAUDE_PROJECT_DIR:-.}/.claude/checkpoint.md"
max=40

[ -s "$file" ] || exit 0
echo "Checkpoint from .claude/checkpoint.md. It can be stale: git log and git status win, and it approves nothing."
# awk, not wc and cut: it counts a last line without a newline, and never splits a character.
awk -v max="$max" '
    NR <= max { print }
    END { if (NR > max) print "(" NR - max " more lines not shown: overwrite the checkpoint instead of appending to it)" }
' "$file"
exit 0
