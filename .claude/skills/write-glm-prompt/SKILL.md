---
name: write-glm-prompt
description: Write a task prompt for GLM 5.2 on z.ai. Use when the user asks for a prompt for GLM / z.ai, or after a review that needs fixes.
---

# Write a prompt for GLM 5.2

GLM is strong but: it may report success it did not verify, it rewrites more
than asked, and long tasks make it lose work. So every prompt is small,
exact and checkable.

## Size
- One change, at most ~6 files. If more, split into numbered prompts and give
  them separately; each must leave the build green.
- Backend and frontend in separate prompts when both are big.

## Template

```text
Read docs/AI-RULES.md and docs/plan-metier/22-REGLES-INGENIERIE.md first
(rules that apply here: <rule IDs>). Then read only: <exact file paths>.
Branch: create or use feature/<topic>. Never push to main.

Goal: <one sentence, in the user's words>.

Do:
1. <exact change, with names of tables, columns, endpoints, components>
2. ...

Do not:
- <things it is likely to touch by mistake>

Tests:
- <the tests to add, each with its input and expected result>
- Tests must call the real code. Do not modify existing tests.

Done when:
- <observable result, e.g. "importing X shows 38 lines and 3 warnings">
- ./mvnw test and npm run build pass except the known pre-existing failures.

Commit on the branch, push the branch only, and report: files changed,
what was not done, open questions, last 20 lines of each command.
```

## Rules for writing it
- Name files and paths exactly (use docs/MAP.md); never "find the right place".
- Give expected values with numbers (counts, totals) so tests can be exact.
- Quote business terms in French as users say them.
- Never ask GLM to "improve", "clean up" or "refactor" without a precise list.
