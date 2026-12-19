# QA process

Every push from an AI agent goes through the **pre-push QA** first (`.claude/skills/pre-push-qa/SKILL.md`, ADR 0008):
1. automated checks
2. two independent review agents
3. fixes for whatever blocks
4. the owner's decision on the rest

Agent pushes are refused by two layers until the commit has a passing QA record:
1. **A Claude Code hook** (`.claude/settings.json` → `scripts/qa-gate.sh hook`) stops push commands before they run.
   - It also blocks the common ways to switch off layer 2 or the pre-commit hook: `--no-verify` (and its abbreviations), `commit -n`, setting, unsetting or removing `core.hooksPath`, any mention of `CLAUDECODE` or `GIT_CONFIG_*`, `env -i`, and aliases for commit or push.
   - It also checks the real state. Any command that mentions "commit" or "push" is blocked unless the repo's `core.hooksPath` is `.githooks` and `.githooks/pre-commit` and `.githooks/pre-push` exist. So in a clone where the owner hasn't enabled the hooks, agents can't commit at all.
   - A block list can't be complete. The real-state check, layer 2 and the review agents are the backstop, and deliberately getting around the gate breaks a non-negotiable.
   - Every error path blocks.
   - `bash scripts/qa-gate-test.sh` is the regression table for both layers.
2. **The git `pre-push` hook** (`.githooks/pre-push`) checks the commits actually being pushed. It blocks when `CLAUDECODE=1`, which Claude Code sets in its shells.
   - It's active once per clone, after `git config core.hooksPath .githooks`, the same step that enables the pre-commit hook.
   - The pre-push-qa skill checks this.

The owner's own pushes only get a warning.

The first layer reads the whole command text and fails closed. So a shell command can be blocked even if it does nothing wrong. For example, when its text contains:
- "git" followed by "push", outside the `-m`/`-am`/`--message "…"` text of a git commit or tag
- `--no-veri…`, `CLAUDECODE` or `GIT_CONFIG_…`
- `core.hooksPath` with a value, unset or remove-section of `core`, `env -i`, or an `alias.` definition

The full list is the `exit 11` rules in `scripts/qa-gate.sh`. This includes heredoc commit bodies and searches. Write such commit messages to a file with the file-edit tools and commit with `git commit -F <file>`. Search for those words with the Grep tool, not shell `grep`.

## Current handling of minor findings and suggestions
**Mode: `ask`.** Before pushing, the agent lists every minor finding and suggestion with its recommendation, and the owner decides for each one: fix now, defer, or drop.

> The owner will switch this to **`issues`** once the app works end to end. In `issues` mode, minors and suggestions become GitHub issues (labels `qa:minor` / `qa:suggestion`), the push goes ahead, and agents pick them up only when the owner asks. To switch, change the mode line above. Nothing else changes.

## Severity rubric (shared by both review agents)

| Severity | Meaning | Examples in this project | Before pushing |
|---|---|---|---|
| **Critical** | Harms the owner, the ring, or the repo, or breaks the app | A tier 2/3 ring command without approval. The auth key logged, stored outside `KeyVault`, or committed. Real health data in git. A crash on launch. Data loss or a corrupted `ring.db`. A broken build or CI. A security hole | **Must be fixed.** The agent fixes it automatically |
| **Major** | Wrong behaviour, or a clear violation of our guidelines | Logic bugs, wrong units or main-sleep selection. Missing error, empty or loading states. Blocking FFI on Main. Coroutine or resource leaks. Layering violations the rules missed. Public logic without tests. A spec (`product.md`) not followed. Docs that the Definition of done requires but are missing | **Must be fixed.** The agent fixes it automatically |
| **Minor** | Correct but worse than it should be | Unclear naming, small duplication, a weak test assertion, a missing edge-case test, slightly stale docs, an accessibility gap | **Mode `ask`:** the owner decides. **Mode `issues`:** a GitHub issue |
| **Suggestion** | Optional improvement | A refactor idea, a nicer API, a performance idea, a future test | Same as Minor |

Rules for findings:
- Every finding cites `path:line`, gives **evidence** (a quote or the exact behaviour), explains **why** it matters against a named rule or spec, proposes a **fix**, and says **how to verify** it.
- A finding without evidence is dropped.
- Don't report what a tool already enforces and passed. Do report tool output that failed, and triage tool *warnings*.
- When in doubt between two severities, pick the lower one and say why. Ring safety and key handling are the exception: when in doubt, rate them **Critical**.

## What runs
| Step | Docs-only push | Code push |
|---|---|---|
| Automated checks: `spotlessCheck`, `detekt`, Android Lint, `cargo fmt`/`clippy`/`test`, unit tests, UI + screenshot tests (`verifyRoborazziDebug`), `assembleDebug` (+ architecture tests), gitleaks | gitleaks + architecture tests | All |
| `qa-reviewer` agent (behaviour, tests, specs, safety, docs) | Light docs pass | Full |
| `code-analyzer` agent (code quality, KMP, architecture, performance, security) | — | Full |

**Docs-only** means the changed files are only `*.md`, images under `docs/` (png, jpg, gif, svg, webp), or `.claude/` playbooks (Markdown). Anything else counts as code.

## Records
- Each run writes its report to `.git/qa-gate/reports/<sha>.md` and a pass marker `.git/qa-gate/<sha>`. They live inside `.git/`, so they're never committed.
- The pass marker is written **only** by `scripts/qa-gate.sh record`, and only after a PASS verdict with every critical and major finding resolved, and (in `ask` mode) the owner's answers applied.
- Writing a marker by hand, or bypassing the hook, breaks a non-negotiable.
