@AGENTS.md

## Claude Code notes
- The project skills in `.claude/skills/` are available through the Skill tool. Start any feature with `add-feature`.
- Use the PowerShell tool for Windows commands, and Bash for adb screenshots (PowerShell redirection corrupts binary output).
- The architecture and safety rules in AGENTS.md are enforced by the build (`:architecture-tests`). If it fails, fix the code. Never weaken a rule to make it pass without the owner's OK.
- Folder reminders in `.claude/rules/` load by themselves when a matching file is opened. Keep them to a few lines that point to the skill, because the skill holds the full rule.
- Before every push, run the `pre-push-qa` skill. The QA gate hook in `.claude/settings.json` blocks `git push` until it records a pass. The review agents are in `.claude/agents/`.
