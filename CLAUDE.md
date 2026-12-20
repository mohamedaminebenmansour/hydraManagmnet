# HYDRA — instructions for Claude

HYDRA is a construction ERP for Tunisian hydraulic-works companies (BTP).
Spring Boot 4.1 / Java 21 / PostgreSQL / Flyway in `backend/`,
Angular 21 + PrimeNG 21 in `frontend/`. Users are French-speaking office and site staff.

## Read these first, and only these
- `AGENTS.md` and `TASKS.md` (root) — how every AI works here, which document wins, and the
  current task board. Read them before anything else; update `TASKS.md` when you stop.
- `docs/modules/<module>/README.md` — start page of the module the task touches (list: `docs/modules/README.md`).
- `docs/MAP.md` — where everything is. Use it instead of exploring folders.
- `docs/rules/README.md` — which rules apply to your kind of work.
- `docs/AI-RULES.md` — rules every change must follow (same rules GLM follows).
- `docs/BORDEREAU-ANALYSIS.md` — only when the task touches bordereau, ouvrages or import.

Do not read other files "to understand the project". Open a file only when the
task names it, the diff touches it, or a test/compile error points to it.

## Your role
Claude Code implements the tasks of `TASKS.md`, one task = one branch.
Foundation F1–F8 and money V1.0–V1.8 are done; `TASKS.md` says what is next. Money decisions:
docs/plan-metier/39-ARGENT-LECONS.md §9.3. UX rules: docs/core/UX-RULES.md.
Role routines (home page content): docs/core/ROLES-ROUTINES.md.
New module or new screen: read docs/product/VISION.md, docs/product/ROLES-AND-ACCESS.md
docs/core/VIEWS-RULES.md and docs/core/DESIGN-RULES.md, and write docs/modules/<module>/spec.md from
docs/product/MODULE-SPEC-TEMPLATE.md before any code.
At the start of a task: read the task, then use plan mode and show the plan
(files, migrations, tests) before writing code.
**Every coding task uses the `hydra-code` skill** (`.claude/skills/hydra-code/SKILL.md`):
rules to read, plan with rule IDs from docs/plan-metier/22-REGLES-INGENIERIE.md and the
click budget per role, tests, PR template. Front simple, complexity in the backend.
Business rules: tools/controle/analyse.py is the reference. The app must give the
same numbers as that script on the same file.
The human merges. Claude never merges and never pushes to main.
No AI inside HYDRA (D160): no LLM, OCR, speech recognition or learned model in the product; money logic is
deterministic algorithms that name their rule (AI-RULES 17). Open questions to the owner: docs/plan-metier/52.

## Contrôle module rules
- Package tn.hydra.controle, route /controle, API /api/controle, tables ctl_*.
- Never touch cash_pot, cash_movement or the /tresorerie route.
- Line ids must stay identical to convert.py (sha1 of sheet|date|e|d|designation).
  Justifications and validations are keyed by these ids.
- Never commit a real .xlsx or a real import .json. Tests build their own small
  Excel file in code.
- Every table: filters, pagination, total of filtered rows, « Exporter Excel ».

## Token rules
- One task per session. Run `/clear` when switching task.
- Reviews read `git diff main...<branch>`, not whole files. Read a whole file only
  if a hunk cannot be understood alone.
- Never read: `node_modules/`, `target/`, `dist/`, `.angular/`, `upload/`,
  `download/`, `scripts/`, `tool-results/`, `backend/data/`, PDFs, images, lock files.
- Large files (`ProcessService.java` 3,300 lines, `CashService.java` 2,200 lines):
  use Grep to find the method, then Read with offset/limit around it.
- Show command output with `| tail -40`, test output with failures only.
- Prefer CI results (GitHub Actions) over running the full test suite locally.

## Commands
- Backend tests: `cd backend && ./mvnw -q test 2>&1 | tail -40`
- One backend test class: `cd backend && ./mvnw -q test -Dtest=ClassName 2>&1 | tail -40`
- Frontend build: `cd frontend && npm run build 2>&1 | grep -E "ERROR|error TS|✘" | head -20`
- The owner's Windows PC may have no JDK 21, Node or PostgreSQL. Do not install
  anything without asking. If a command is missing, rely on the GitHub Actions
  result for the branch instead (`gh run list --branch <branch> --limit 1`, or ask
  the user to open the Actions tab).
- GLM works in its own z.ai sandbox and pushes branches; Claude reviews them here.

## Git
- Work on `feature/<topic>`, `fix/<topic>` or `chore/<topic>`. Push the branch only.
- Never: push to `main`, merge, force-push, `git stash drop`, `git reset --hard`, `git clean`.
- Start every task with: `git switch main`, `git pull`, `git switch -c <type>/<topic>`.
- Before every commit run: `git branch --show-current`. If it prints `main`, stop.
- After every push run: `git log --oneline -1` and `git log --oneline -1 origin/<branch>`,
  paste both. If they differ, the push failed: say so, never report "pushed".
- One-time setup for the human (enables the `.githooks/pre-commit` guard against commits on `main`):
  `git config core.hooksPath .githooks`

# Compact instructions
When compacting, keep: the task, the branch name, files changed, test results,
open problems. Drop file contents already reviewed.
