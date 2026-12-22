---
name: hydra-code
description: The HYDRA coding workflow. Use it EVERY time the user asks to code, implement, build, add, fix or change anything in HYDRA (backend, frontend, database, screen). It applies the project rules (AI-RULES, engineering rules 22, design and views rules) from plan to pull request.
---

# HYDRA coding workflow

Every coding task follows these 8 steps, in order. Skipping a step needs the owner's words in chat.

## 1. Understand the task
- Restate the task in one sentence and name the **role** that gains time and the **page(s)** touched.
- Open `docs/modules/<module>/README.md` of the module first; find other files with `docs/MAP.md`. Do not explore folders.

## 2. Read the rules that apply (only these)
| Always | `docs/AI-RULES.md` · `docs/plan-metier/22-REGLES-INGENIERIE.md` · `docs/plan-metier/04-REGLES-TRANSVERSES.md` |
|---|---|
| A screen is touched | `docs/core/DESIGN-RULES.md` · `docs/core/VIEWS-RULES.md` · `docs/core/UX-RULES.md` · the page's entry in `docs/plan-metier/25-PAGES.md` |
| A new module or a new screen | its spec `docs/modules/<module>/spec.md` (from `docs/product/MODULE-SPEC-TEMPLATE.md`). **No fiche = write it first and get the owner's OK, no code** |
| Money | `docs/modules/cash/README.md`, then `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 (it wins over `15` and `16`, which stay as background) |
| Bordereau / ouvrages / import | `docs/BORDEREAU-ANALYSIS.md` |
| Contrôle module | the « Contrôle module rules » of `CLAUDE.md` |

## 3. Branch
`git switch main`, `git pull`, `git switch -c <feature|fix|chore>/<topic>`. One task = one branch.

## 4. Plan (plan mode) — show it before any code
The plan lists:
- files to create / change (with sizes if > 400 lines: split per BE-04 / FE-08);
- migration name `V<next>__….sql` (next number from `docs/MAP.md`);
- endpoints with their permission; events published / listened;
- for each screen: role, entry point, **click budget** (DS-03), views (DS-10), states (empty, loading, error, offline for Terrain);
- tests: permission 200/403, tenant isolation, idempotency (site input), reference numbers (if an Excel exists), click count;
- the rule IDs from `22` that apply, each with how it is met.
Wait for the owner's OK.

## 5. Implement
- Only the change asked (AI-RULES 1). Front stays simple; **complexity goes to the backend** (calculations, checks, defaults, derived values are computed server-side and returned ready to display).
- Keep the checklist of §4 open and tick it as you go.

## 6. Verify
- `cd backend && ./mvnw -q test 2>&1 | tail -40` and `cd frontend && npm run build 2>&1 | grep -E "ERROR|error TS|✘" | head -20`.
- After the commit, before the push: `python tools/size/size.py` (a big file may not grow, no file passes 800 lines)
  and `python tools/colors/colors.py` (no new colour number in a screen: use the tokens) and `python tools/guards/guards.py` (no new two-way link between modules, no SQL in a controller, no new fixed size).
- If a tool is missing on this PC, push and use the GitHub Actions result; say so.
- Run the app (`run` skill) for any screen change and check the click budget by hand.

## 7. Commit, push, report
- `git branch --show-current` (stop if `main`), commit, push the branch only; paste `git log --oneline -1` and `git log --oneline -1 origin/<branch>`.
- Pull request body = `.github/pull_request_template.md` filled in.
- Update the module's `README.md` (page, table, permission, rule, next step) and `docs/MAP.md` (AI-RULES 16) in the same commit.

## 8. Final report
Files changed · rules applied (IDs) · what was not done · open questions · test output (failures only). Never merge: the owner merges.
