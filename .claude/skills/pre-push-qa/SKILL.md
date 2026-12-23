---
name: pre-push-qa
description: Mandatory QA before every push to GitHub in The One Ring. Runs the automated checks, then the qa-reviewer and code-analyzer agents in parallel; fixes CRITICAL/MAJOR findings automatically and re-reviews; handles MINOR/SUGGESTION per docs/qa.md (currently: ask the owner); then records the pass that unlocks the push. Use it whenever you are about to push, including to fix a failing CI build.
---

# Pre-push QA

The rubric, modes and records are in [`docs/qa.md`](../../../docs/qa.md), and the decision is ADR 0008. The Claude Code hook blocks the push until step 7 records a pass. **Never bypass it**: no hand-written marker, no `--no-verify`, no pushing from another tool.

## 0. Commit first
Everything to push must be committed in house style (AGENTS.md → Git workflow). QA reviews the committed range.
- **In a linked worktree** (`.claude/worktrees`), fetch and merge the newest `origin/main` into the branch before you start. QA must cover the commit that will land on `main`.
- The gate blocks commits too while the git hooks are off. If a commit is refused with "the git hooks are off", stop and ask the owner to run `git config core.hooksPath .githooks` once for this clone.
- If it's refused with ".githooks/pre-commit or .githooks/pre-push is missing or empty", restore the file from git (`git checkout -- .githooks/<name>`). In a worktree whose hooks path is the main checkout's, the file is missing there, not in the worktree. If it was changed on purpose, stop and ask the owner.
- Write commit messages to a file and use `git commit -F <file>`. A heredoc that mentions the gate's trigger words is blocked (docs/qa.md).

## 1. Scope
```bash
# Must print .githooks or, in a linked worktree (.claude/worktrees), the full path of the main checkout's
# .githooks. Anything else: STOP and ask the owner to enable the hooks once per clone (the gate blocks
# agents from changing core.hooksPath). Without them, commits and pushes are blocked.
git config --get core.hooksPath
```
Run that line on its own: with another git command under it, the gate reads it as an attempt to change the setting.
```bash
git fetch -q origin
bash scripts/qa-gate.sh classify      # none | docs | code, for merge-base(origin/main)..HEAD
git diff --stat origin/main..HEAD
```
If the result is `none`, there's nothing to push. If it's `docs`, use the docs path below.

### Docs check (every push, small fixes too)
The public repo shows these files, so they must match what is being pushed. Read them against the diff, and commit what needs changing before step 2:
- `README.md`: features, status, roadmap ticks, instructions, and the screenshots in `docs/images/` (retake them in demo mode when a screen they show has changed)
- `docs/`: `status.md`, plus the files that AGENTS.md → "Definition of done" lists for this kind of change
- `AGENTS.md` and the skills, when a rule, command or path changed

Search the docs for old names and texts too (`git grep`). If nothing needs changing, say so in the report.

## 2. Automated checks (stop and fix on the first failure, then rerun)
Code path (PowerShell, from the repo root):
```powershell
$env:Path = "$env:USERPROFILE\.cargo\bin;$env:Path"
cd rust; cargo fmt --check; cargo clippy --all-targets -- -D warnings; cargo test; cd ..
.\gradlew.bat spotlessCheck detekt :androidApp:lintDebug :core:testDebugUnitTest :androidApp:testDebugUnitTest :composeApp:verifyRoborazziDebug :androidApp:assembleDebug --continue
gitleaks git --staged; gitleaks dir . --redact
```
- A failing check is at least **MAJOR**. Fix it before involving the agents. Use `spotlessApply` for formatting.
- If a screenshot verify fails **because the UI was meant to change**, re-record with `:composeApp:recordRoborazziDebug`, look at the new PNGs, and commit them. Say so in the report.
- Reports the agents read:
  - `build/reports/detekt/detekt.md`
  - `androidApp/build/reports/lint-results-debug.txt`
  - `composeApp/build/test-results/`
  - `composeApp/build/outputs/roborazzi/` (diffs)

Docs path: `.\gradlew.bat :architecture-tests:test` plus gitleaks only.

## 3. Review (agents in parallel, one message, two Agent calls)
- **Code path:** `qa-reviewer` (mode `full`) **and** `code-analyzer`.
- **Docs path:** `qa-reviewer` (mode `docs`) only.
- If those agent types aren't registered in the session yet, use `general-purpose` with the prompt "Act as the agent defined in `.claude/agents/<name>.md`; follow it exactly" plus the inputs below.

Give each agent:
- the range (`origin/main..HEAD`)
- the changed files
- the report paths from step 2
- one line on what the change is meant to do

## 4. Triage (you, not the agents)
1. Merge the findings and remove duplicates. Keep the higher severity.
2. **Verify every CRITICAL and MAJOR finding yourself** by reading the code. Downgrade or drop false positives, with a one-line reason in the report.
3. Re-rate where the agents disagree with `docs/qa.md`. Ring safety and the auth key always stay critical when in doubt.

## 5. Fix CRITICAL and MAJOR (automatic)
1. Fix each one.
2. Commit the fixes. The title is `Fix QA findings: <summary>`, and the bullets list the finding ids.
3. Rerun step 2.
4. Re-run the agent(s) **only on the fix range** (`<previous HEAD>..HEAD`).

Repeat at most 3 rounds. If critical or major findings remain after round 3, **stop and report to the owner**; don't push.

## 6. MINOR and SUGGESTION: follow the mode in docs/qa.md
- **`ask` (current):**
  1. Show the owner one compact table: id · severity · where · finding · your recommendation (fix now / defer / drop).
  2. Ask once, for all of them. Use `AskUserQuestion` with multi-select "fix now" items, or plain text if there are many.
  3. Apply the "fix now" items as in step 5, and list the deferred ones in the report.
- **`issues` (later):**
  1. For each item: `gh issue create --title "<title>" --body "<where/evidence/why/fix/verify>" --label qa:minor` (or `qa:suggestion`).
  2. Create the labels once if they're missing.
  3. Put the issue links in the report, and don't ask.

## 7. Report, record and push
Write the report to the session scratchpad as `qa-report.md`:
```
# QA report <short sha>  (<range>, <code|docs>)
Checks: <each check: pass/fail → fixed>
Docs: <what was updated, or "checked, nothing to change">
Findings: <table of every finding: id, severity, status = fixed | deferred | dropped (reason) | issue #n>
Owner decisions: <what the owner chose, if mode ask>
QA RESULT: PASS
```
`QA RESULT: PASS` is allowed only when no critical or major finding is open, the checks pass, and the step 6 decisions are applied. Then:
```bash
bash scripts/qa-gate.sh record "<scratchpad>/qa-report.md"
git push
```
Run `record` and the push as **two separate commands**. The gate checks HEAD before a command runs, so a push in the same command as `record` is still blocked.

**In a linked worktree**, a plain `git push` fails, because the branch has no upstream. Record the pass there and use `git push origin HEAD:main`. If GitHub rejects it because `main` moved meanwhile, start over from the merge in step 0.

After pushing, watch CI (`gh run list`, `gh run watch <id>`). Fixing a red build goes through this same skill.

## Reply to the owner
Include:
- the checks run
- findings by severity, and what was fixed
- what you deferred or dropped, and why
- the CI status

Keep it short; the full report is in `.git/qa-gate/reports/<sha>.md` (in a worktree: docs/qa.md → Records).
