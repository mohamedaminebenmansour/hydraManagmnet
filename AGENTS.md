# AGENTS.md — how every AI and every person works on HYDRA

Read this first. It applies to the owner, Claude (account1, account2), GitHub Copilot, GLM and
any future helper. Claude also follows `CLAUDE.md`; GLM also follows `docs/AI-RULES.md`.

HYDRA is a construction ERP for Tunisian hydraulic-works companies. Owner: one solo founder
(product owner, decides and merges). Users: French-speaking office and site staff.

## 1. Start of every session (any AI)

1. Run `python tools/hydra/hydra.py now` (python3 on Linux): branch, open pull requests, tasks in progress, next step, last notes.
   No terminal? Read the top of `TASKS.md`: current phase, « Next », road.
2. Take a task that is `todo` and either unowned or yours. Write your name as owner **in the same
   branch** before working. Never take a task another helper has in `doing` unless the owner says so.
3. Open `docs/modules/<module>/README.md` of the module you touch (list: `docs/modules/README.md`). Then read only the
   documents it names and the rules of `docs/rules/README.md` for your kind of work. Do not read other documents.
   To change something that exists, find its place first in `docs/core/WHERE-TO-CHANGE.md`.
   Then ask what else it touches: `python tools/hydra/hydra.py also <files you plan to change>`. Put its answer in the plan:
   each LOOK and USES is either changed too, or named with « not concerned, because… ».
4. Before code: show the plan (files, migrations, tests, rule IDs) to the owner and wait for « go ».
5. Before the commit: `hydra.py also` again (no file = your real change), run the tests it names. GitHub refuses a forgotten MUST.
   You found a link that nobody told you? Add a test that protects it; if a test cannot, one line in `tools/hydra/links.json`.
6. When you finish or stop: update the task status in `TASKS.md` and add a handoff note
   (what is done, what is left, files changed, branch/PR). Same branch, same PR.

Conversations are **not** shared between AIs. Anything not written in the repo is lost.

## 2. Which document wins (the ladder)

There are more than 150 Markdown files. Many are history or ideas for later. When two documents disagree, the
**higher level wins**; at the same level, the **newer decision** (higher D-number or later date)
wins. If you find a conflict, do not guess: write it under « Shared findings » in `TASKS.md`.

| Level | Documents | Use |
|---|---|---|
| 0 | `AGENTS.md`, `TASKS.md` | How to work; what now, who, what next |
| 1 | `docs/plan-metier/39-ARGENT-LECONS.md` (money, D137 and later), `docs/core/FOUNDATION-STEPS.md` (F1–F8, done), `35-FONDATION-V1-V2-V3.md`, `36-SOCLE-PAR-PILIER.md` | Current decisions. The **work order** is `TASKS.md` |
| 2 | `docs/modules/<module>/README.md`, then the module spec it names | What the module does today, its rules, its next step |
| 3 | `docs/rules/README.md` (index of the rules), `docs/AI-RULES.md`, `docs/plan-metier/22-REGLES-INGENIERIE.md`, `docs/core/MODULE-RULES.md`, `UX-RULES.md`, `DESIGN-RULES.md`, `FRONT-FOUNDATION.md`, `FLOWS.md`, `DB-ROLES.md` | Rules every change follows |
| 4 | `docs/plan-metier/37`, `38` (mobile), `40`–`42` (bordereau, estimation, simulation), `44`–`46` (what V1 did not take) | Directions for **later** phases. Do not build before their phase |
| 5 | `docs/plan-metier/01`–`34` (except `22`, level 3), `docs/core/PLAN-CORE.md`, `backend/docs/`, `frontend/docs/`, `docs/archive/` | Background and history. Facts can be reused; **never an order of work** |

Map of all files: `docs/MAP.md`. Index of business documents: `docs/plan-metier/00-INDEX.md`.

## 3. Rules that never change

- **Branches**: one task = one branch (`feature/`, `fix/`, `chore/`) = one PR. Never push to
  `main`, never merge, never force-push. **The owner merges.**
- **Two helpers never edit the same files at the same time.** If needed, the second waits.
- **Security comes first**: every table and query keeps the companies isolated (`docs/core/DB-ROLES.md`).
- **Data**: the repository is public. No real names, CIN, RIB, tax ids, phone numbers, bank
  details, real amounts or real company names. Use SOC-A, PRJ-B, ST-1, MO-A; amounts as shares.
  Never commit a real `.xlsx` or import `.json`.
- **Secrets**: never in the repo, never in chat. Only in the Render, Vercel and Supabase dashboards.
- **Database**: never edit an applied Flyway migration; add a new one.
- **Numbers**: money results must match the reference (`tools/controle/analyse.py` for Contrôle;
  the owner's analysis tool for money, as shares in `39`). Any difference must be explained.
- **No AI inside HYDRA** (D160): no external AI service and no machine-learning model (LLM, OCR, speech recognition,
  learned prediction) in the product. Money logic, controls, matching and suggestions are deterministic algorithms that
  say which rule they used. A photo or PDF is attached as proof, never read by a machine (decoding a QR code or a barcode is allowed: exact data). Only the owner lifts this.
- **Decisions**: record them with an ID (D-number) in the relevant document. Never silently
  overwrite an earlier decision: write the new one and say which it replaces.
- **Everything can change**, but only by a written decision, not by drift.

## 4. Who does what

| Who | Role |
|---|---|
| Owner | Explains how the company really works, chooses between options, approves plans, merges PRs, holds credentials |
| Claude account1 / account2 | Plan and implement one task each, review the other's or GLM's branches, keep `TASKS.md` current |
| GitHub Copilot (cloud) | Analysis and review on GitHub; same rules, same `TASKS.md` |
| GLM (z.ai) | Implements tasks from a precise prompt written by Claude; its branches are reviewed by Claude before the owner merges |

Roles are per task, not per tool. Each task names one driver and, if useful, one reviewer.

**Two AIs together**, in this order of preference:
1. One writes the code, the other reviews the pull request before the owner merges (skill `review-branch`). The
   reviewer does not push to that branch: it writes what is wrong, the driver fixes it.
2. In parallel only on **different modules** (two folders of `docs/modules/`), each with its own branch.
   Shared files (`TASKS.md`, `docs/MAP.md`, migrations, `app.routes.ts`) go to the first one merged; the second updates
   its branch from `main` and takes the next migration number.

## 5. Language and tone

Explain to the owner in plain words: the owner is not a senior developer. Challenge ideas when they are
risky and say why. Business documents are in French; code, commits and technical docs in English.
