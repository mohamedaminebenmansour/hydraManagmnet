---
name: review-branch
description: Review a branch pushed by GLM against main and give a verdict plus a fix prompt. Use when the user says "review <branch>" or pastes a GLM report.
---

# Review a GLM branch

Goal: decide MERGE / FIX / REJECT with the fewest tokens. Never trust the GLM
report; check the diff.

## Steps
1. `git fetch origin <branch> main`
2. `git diff --stat origin/main...origin/<branch> | tail -40`
   - Flag at once: files outside the task, anything under `upload/`, `download/`,
     `scripts/`, `tool-results/`, PDFs, `.env`, passwords or tokens, edited old
     Flyway migrations (V1…Vn already on main), changed `angular.json` budgets.
3. Read the diff per file: `git diff origin/main...origin/<branch> -- <file>`.
   Read the whole file only if a hunk cannot be understood alone.
4. Check against `docs/AI-RULES.md` and the original task prompt:
   - every requirement of the prompt is done (list them, mark each yes/no);
   - money = `numeric(18,3)` / `BigDecimal`; every new table has `org_id`; every query filters by `org_id`;
   - French UI text, labels on icons;
   - tests: new tests exist for the new rules; no existing test was weakened
     (compare assertions removed vs added); tests call the real code, not a copy
     of the logic inside the test;
   - no "fire-and-forget" multi-step writes; one transaction for one user action;
   - the rules of `docs/plan-metier/22-REGLES-INGENIERIE.md` that the diff touches (PERF, BE, DB,
     FE, DS): paginated lists, no N+1, no SQL in a controller (BE-03), `org_id` first in indexes, OnPush,
     click budget of the page in `docs/plan-metier/25-PAGES.md`.
5. Tests: if GitHub Actions ran on the branch, use its result
   (`gh run list --branch <branch> --limit 1`; only a branch with a pull request is checked, `docs/core/CHECKS.md`). Otherwise run only the test
   classes the diff touches.
6. Answer in this format, short:

```
VERDICT: MERGE | FIX | REJECT
Requirements: n/m done (list the missing ones)
Problems (most serious first): file:line — problem — why it matters
Manual check for the human (max 5 browser steps)
```

7. If FIX: write the fix prompt for GLM with the `write-glm-prompt` skill. Only
   the problems found, nothing new.
