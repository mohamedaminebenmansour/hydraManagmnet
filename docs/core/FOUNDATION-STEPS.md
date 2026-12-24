# FOUNDATION-STEPS — fix and build the foundation, step by step

> **18/12/2026: F1–F8 are done and merged.** This file now serves to read the decisions D129–D136. **What to do next is in
> `TASKS.md`**; the state in §2 and the checklist in §3 are those of 13/12/2026.

Date: 13/12/2026. **Hand-off document.** A new Claude session (on any account) with no
memory of earlier conversations can continue the work from this file alone.
Decisions behind it: `docs/plan-metier/35-FONDATION-V1-V2-V3.md` §10–§12 (D107, D123–D126),
`36-SOCLE-PAR-PILIER.md` (pillars and order S0–S6), `docs/AUDIT-2026-12.md` (the problems).

## 1. For a new session: read this first

1. `AGENTS.md`, then `TASKS.md` (what is next), then `CLAUDE.md` if you are Claude.
2. `docs/modules/<module>/README.md` of the module the task touches.
3. Read only the documents it names.
4. Use the `hydra-code` skill. Enter plan mode and show the plan (files, migrations, tests,
   rule IDs) to the owner **before** writing code.
5. One step = one branch = one pull request. The owner merges. Never push to `main`.
6. When the task is merged, update its status in `TASKS.md` in the next branch.

**Owner's working preferences** (they are not stored anywhere else in the repo):
- Act as an expert who **challenges** ideas: say where an idea fails and why, with the
  reasoning; do not just agree.
- Never edit `docs/AI-RULES.md` unless the owner asks for that file by name.
- The owner is a solo founder, French-speaking, not a senior developer: explain in plain words,
  give click-by-click steps for anything the owner must do in a dashboard.
- Data in docs, tests and mock-ups stays anonymised (SOC-A, PRJ-B, ST-1…): no real names, CIN,
  RIB, tax ids, phone numbers or the real company name.
- Never type passwords or keys into a website; the owner copies secrets between tabs and never
  pastes them in chat.

## 2. State on 13/12/2026

| Area | Fact |
|---|---|
| Database | Supabase project `hydra` (eu-west-1). Flyway V1…V58 applied; **next migration: see `docs/MAP.md`** (V59 on 13/12/2026). Never edit an applied migration |
| DB user | The app connects as **`postgres`** (owner, bypasses RLS). Role `hydra_app` **does not exist**. 21 tables have RLS enabled with **0 policies** (they protect nothing while the app is owner) |
| Tenant context | `backend/src/main/java/tn/hydra/tenant/TenantAwareDataSource.java:36` uses `set_config(…, false)` = **session scope**. Safe only with the pooler in session mode (port 5432); leaks between companies in transaction mode (6543). Helpers `hydra_current_org()` / `hydra_current_user()` exist (V58). Role design: `docs/core/DB-ROLES.md` |
| History | `event_log` table + `audit/EventLogService.java` (business events written by hand). No generic trigger; rows can be deleted |
| Third parties | Table `party` (with `supplier` flag), referenced by `purchase_order.supplier_party_id` |
| Front | Menu hard-coded in `frontend/src/app/features/shell/shell.component.ts`; each list built differently |
| Server | Render `hydraManagmnet` (Oregon, free, Docker). New `hydra-api-fra` (Frankfurt) created, waiting for 8 secrets from the owner; `render.yaml` on branch `fix/a0-security-deps` already targets it. Vercel project `hydra-managmnet` proxies `/api` to Render (`frontend/vercel.json`) |
| Mobile | `hydra_v0` (separate repo, Flutter) was frozen by D123. The owner started steps 0 to 4 of its plan on 24/12/2026 (D255); steps 5 to 9 wait for the test on site. Its rules are in its own `docs/` |
| Mock-up | Shell + 5 page types: `docs/core/maquette/socle.html` (reference copy; the clickable version is a private Claude artifact on the owner's first account) |

## 3. Step 0 — tidy up (owner, no code)

| # | Action | Status |
|---|---|---|
| 0.1 | Merge `fix/a0-security-deps` once its GitHub Actions CI is green (security updates, `render.yaml`, change-impact map, `tools/impact/impact.py`) | ⬜ |
| 0.2 | Merge the doc branches: `chore/audit-architecture`, `chore/plan-docs-architecture`, `chore/doc-model-and-extensibility` | ⬜ |
| 0.3 | Decide for each old branch: keep, finish or close — `feature/approval-rules`, `feature/bordereau`, `feature/ouvrages`, `chore/cleanup` (Claude can read them first, read-only). `feature/approval-rules`: close (D135) | 🟡 |
| 0.4 | Copy the 8 secrets to `hydra-api-fra` on Render, or decide to stay on Oregon for now | ⬜ |
| 0.5 | Take a database backup in Supabase before step F1 | ⬜ |

## 3b. The foundation modules — what makes HYDRA a system

Business modules (bordereau, purchases, stock, invoices, cash, subcontracting) only **use** these.
Pillars P1–P8 come from `36`; P9–P14 were added on 13/12/2026 after checking the code.

| # | Foundation module | What it gives every business module | Exists today (main) | Level 1 built in |
|---|---|---|---|---|
| P2 | **Security** | Company isolation, login, permissions by tool × scope, segregation of duties | `role`, `permission`, `incompatible_role_pair`; RLS **without policies** | F1, F2, F5 |
| P3 | **Traceability** | Who changed what, before → after; no hard delete | `event_log`, `domain_event` (by hand) | F3 |
| P1 | **Centralisation** | One record per real thing: companies, groupings, projects, third parties, users | `organization`, `groupement`, `project`, `party`, `app_user` | F4 |
| P9 | **Reference data** *(added)* | Units, TVA rates, withholding tax, stamp duty, currencies — **dated** | none | F4 |
| P6 | **Settings** | What varies by company, dated, frozen into each validated document | `company_profile` only | F4 (minimal), more during V1 |
| P14 | **Shell, navigation, module registry** *(added)* | One menu built from the modules switched on per company (add / remove a feature, `MODULE-RULES.md`) | menu hard-coded | F6 |
| P5 | **Search and filters, shared table, Excel export** | Same filter bar, views, totals and export on every list | built screen by screen | F6 (table), global search during V1 |
| P10 | **Workflow and approvals** *(added)* | Approval circuits (visa), « Mes actions », tasks | `process_*`, `process_step_approval`, `ticket`; branch `feature/approval-rules` not merged | F7 |
| P4 | **Notifications** | Bell + « Mes actions »: only what needs an action | none | F7 |
| P11 | **Numbering** *(added)* | Legal, per company, per document type, per year, without gaps (BC-2027-00042) | `ReferenceGenerator` on one global sequence (`PRJ-00001`) | F8 |
| P12 | **Validation lock and period closing** *(added)* | A validated or paid document is frozen; a correction is a new counter-document; a closed month cannot change | none | F8 |
| P7 | **Documents** | One register, classified by attributes (`34`) | `document`, `doc_folder`, `tag` | during V1 |
| P13 | **Import / export engine** *(added)* | One way to import Excel (preview, errors per line, undo) and export any list | `ctl_import` (Contrôle only) | during V1 (bordereau import first) |
| P8 | **Operations** | Health check, grouped errors, request id in logs, backups and restore test | `/health` on branch `fix/a0-security-deps` | F2 (health), Step 0.5 (backup) |

**Not now, on purpose**: Arabic interface, public API, SSO, SaaS billing and self-service sign-up,
background job scheduler (added the day the first reminder needs it). Reason: no V1 flow needs them.

## 4. Foundation steps (code)

Rules for all steps (D126): **level 1 only**; **no new business feature**; each piece is
**proven on existing code**; time limit **6–8 weeks** for F1–F6, then **2–3 weeks** for F7–F8, which open the V1 money
flow. After that the V1 money flow starts even if the foundation is not perfect.

### F1 — Database roles and RLS policies (S0, part 1) ✅ (PR #71, V59)
- **Branch**: `fix/s0-rls-policies`
- **Goal**: the database itself refuses cross-company reads and writes.
- **Read**: `docs/core/DB-ROLES.md`, `36` §P2, `AUDIT-2026-12.md` A-01b.
- **Do**:
  - Migration V59+: create role `hydra_app` (login, not owner, no BYPASSRLS) with grants on
    the app tables; the password is **not** in the migration (the owner sets it in Supabase).
  - A policy on **every** table that has `org_id`: `org_id = hydra_current_org()` for select,
    insert, update, delete; `FORCE ROW LEVEL SECURITY`. Tables without `org_id`: list them and
    decide one by one (reference data, or add `org_id`).
  - Flyway keeps running as the owner (`spring.flyway.user`), the app runs as `hydra_app`.
- **Tests**: an isolation test that **discovers all tables with `org_id` from the catalogue**
  and checks, for each, that company A cannot see or change company B's rows. A new table
  without a policy makes the test fail.
- **Done when**: the isolation test is green on 100 % of tenant tables in CI.
- **Decision D129 (F1)**: the 13 child tables without `org_id` get a policy **through their parent row**
  (no Java change). Adding `org_id` to them (DB-01) is left for later. `hydra_app` is created by V59 with
  **no login**: the owner enables login and sets the password in F2. Pre-login writes (password-reset
  tokens, events without a user) need SECURITY DEFINER functions in F2.

### F2 — Transaction-scoped tenant context and switch to `hydra_app` (S0, part 2) ✅ (PR #72, live as `hydra_app` since 17/12/2026)
- **Branch**: `fix/s0-tenant-context`
- **Goal**: no company context can leak from one request to the next.
- **Do**: replace `set_config(…, false)` by a context set **inside each transaction**
  (`set_config(…, true)`), so it disappears at commit/rollback; requests that touch the
  database without a transaction must get one or fail loudly. Then the owner changes
  `DB_USER` / `DB_PASSWORD` on Render to `hydra_app` (click-by-click guide in the PR).
- **Tests**: two requests from two companies on the same pooled connection; a request with
  no context sees nothing; the existing test suite stays green.
- **Done when**: production runs as `hydra_app`, checked in the Render logs and with one
  query in Supabase (`select current_user` from the app's health endpoint or logs).
- **Decision D130 (F2)**: the switch to `hydra_app` is done now; the move to transaction-scoped
  `set_config(…, true)` is **deferred** to step **F2b**, required **before any switch to the transaction
  pooler (port 6543)** (rule DB-11). Session scope + reset on return + eviction on failure is safe with
  Hikari on the session connection (port 5432). F2 fixes what ran before a company is known: login,
  failed-login audit, forgot/reset password, « email already used » (V60 SECURITY DEFINER functions), and
  moves the `spring_session*` tables into Flyway (V60). Proof: `AppRoleFlowsTest` runs as `hydra_app` in CI.
- **Done 17/12/2026**: Render runs with `DB_USER=hydra_app.<ref>` and `FLYWAY_USER=postgres.<ref>`
  (Flyway migrates with the owner role, the app pool connects as `hydra_app`), checked in `pg_stat_activity`.
  Follow-up fix `fix/session-duplicate-key`: session attributes are upserted (`SessionConfig`), because the
  parallel first requests after login each inserted `HYDRA_TENANT` and all but one answered 500 (bug older than F2).

### F3 — History of every change (S1) ✅ (PR #80, V61)
- **Branch**: `feature/s1-history`
- **Read**: `36` §P3 (TRA-01…06).
- **Do**: one generic trigger writing an **append-only** change table (who, when, table, id,
  before → after, origin: API / import / SQL); keep `event_log` for business events (hybrid,
  TRA rules). Block `UPDATE`/`DELETE` on the history table for `hydra_app`. Business tables
  stop being hard-deleted (archive flag) where V1 needs it.
- **Proven on**: purchase orders — a « Historique » tab on the purchase-order page.
- **Tests**: one change by API, one by import, one by direct SQL → three history rows with the
  right origin; `hydra_app` cannot delete a history row.
- **Decision D131 (F3)**: the history trigger is on **every table** (owner's choice, 17/12/2026), except a
  written list (`hydra_history_excluded()`, V61: journals, sessions, password tokens, the Contrôle Excel archive
  rebuilt in bulk at each import). `HistoryCoverageTest` fails for a new table without a decision. `change_log.org_id`
  is nullable: a direct SQL change with no company set is still recorded, visible only to the owner role. Origin
  comes from `app.origin` (`API`/`SYSTEM` set on borrow by `TenantAwareDataSource`, `IMPORT` set per transaction by
  `ChangeContext`, nothing = `SQL`). Not in F3: TRA-02 (domain event carries the history row id) → F7; TRA-04
  replacement of the remaining hard deletes (BC/BL/facture line deletes are DRAFT-only, allowed) → V1; TRA-06
  (project archive) → later.

### F4 — One list of companies, third parties and projects (S2) ✅ (PR #81, V62)
- **Branch**: `feature/s2-referentials`
- **Read**: `36` §P1 (CEN-01…06).
- **Do**: normalised name + tax id per company; creating a third party that looks like an
  existing one **proposes** the existing one; a merge tool for existing duplicates (keeps
  history). Groupings with dated shares only if V1 needs them; otherwise note it for later.
- **Proven on**: existing `party` rows (suppliers): a report of likely duplicates, merged by
  the owner.
- **Tests**: duplicate proposed on create; merge moves all references; nothing lost.
- **Decision D132 (F4)**: scope = `party` only. The company's own tax id already exists (`company_profile`, V54);
  groupements with dated shares wait until a V1 flow needs them; projects unchanged. Same company = same tax id
  (refused, cannot be forced) or same / close normalised name (proposed; « créer quand même » needs a reason, kept in
  the history). Name rule: lower case, no accents, no punctuation, legal forms and small words removed
  (`PartyIdentity.nameKey` = SQL `hydra_party_name_key`). A merge is owner-only, needs a reason, moves every column
  that references `party` (read from the catalogue) and keeps the merged record as an inactive alias (`merged_into`),
  never deleted. Exception: `stock_move` is append-only (V30 trigger), so its rows keep pointing to the merged record,
  which resolves to the kept one through `merged_into`. Delete of a used party (any table) = deactivate.

### F5 — Permissions by tool and scope (S3) ✅ (PR #82, V63)
- **Branch**: `feature/s3-permissions`
- **Read**: `docs/product/ROLES-AND-ACCESS.md`, `36` §P2 (SEC rules).
- **Do**: permission = tool × action × scope (company or project); role templates (DAF,
  buyer, site manager, accountant, owner); checked in the backend on every endpoint, the
  front only hides what is not allowed. MFA for finance roles is level 2: later.
- **Proven on**: existing roles and endpoints.
- **Tests**: for each role, a table of endpoints → expected 200 / 403, including a user of
  project A calling project B.
- **Decision D133 (F5)**: the **role's scope decides** who sees a chantier: a role « Toute la société » (`scope_type`
  ALL) gives its permissions on every chantier, a role « Chantiers affectés » (ASSIGNED) only where the person is a
  member; the owner sees everything. One rule = SQL `hydra_sees_project(project, user, permission)` (V63), used by
  every module (caisse, BC, BL, factures, stock, signalements, processus, chantiers). A chantier the person may not see
  answers 404 (its existence is not revealed); a tool the person may not use answers 403. No check by role name
  (BE-12): `hasRole('OWNER')` → permissions `PROCESS_ADMIN` (circuits) and `PARTY_ADMIN` (doublons, fusion), given
  to OWNER; every endpoint has a `@PreAuthorize` except login / password reset / health (`EndpointPermissionTest`).
  Direction → ALL. New template « Comptable externe » (ALL, read and download only). Backend first: the
  « Aucun / Lecture / Standard / Admin » view per tool in the roles screen comes with F6. Who **acts** on a process
  step, folder rights and the project MANAGER/ADMIN role are unchanged (they are about acting, not seeing).

### F6 — Page shell and shared table (front) ✅ (PR #83)
- **Branch**: `feature/front-shell-grid`
- **Read**: `docs/core/FRONT-FOUNDATION.md`, `docs/core/MODULE-RULES.md`, `UX-RULES.md`,
  `DESIGN-RULES.md`, the mock-up `docs/core/maquette/socle.html`.
- **Do**: menu built from a module registry (not hard-coded in `shell.component.ts`), menu
  items hidden by permission (F5); one shared list component with the common filter bar
  (FB-01…07): filters in the URL, removable chips, saved views, total of filtered rows,
  pagination on the server, « Exporter Excel ».
- **Proven on**: the purchase-order list is replaced by the shared component, as in the mock-up.
- **Tests**: filter in URL survives reload; export gives the filtered rows; `npm run build` green.
- **Decision D134 (F6)**: the menu registry is front-only for now: each module has `features/<module>/<module>.manifest.ts`
  (entries, icon, permission, order, group), listed once in `app.modules.ts`; the shell builds the menu with
  `buildMenu` and the user's permissions. Per-company activation (`org_module`, MOD-04) comes later. The shared list
  = `shared/list/`: `hydra-filter-bar` (search with 300 ms wait, 3–5 promoted filters, count per status, chips,
  « Tout effacer », total, « Exporter Excel ») + `hydra-grid` (server sort and pages) + URL state (`list-query.ts`).
  Saved views: HYDRA ships default views per list; personal views are kept **in the browser** (localStorage) —
  views shared with a role need a table and wait for a V1 need. The server receives a filter object, never SQL; the
  sort comes from an allow-list; the export uses the same WHERE as the page, so it gives exactly the filtered rows
  (max 10,000). Proven on « Commandes » (`/stock/commandes`).

### F7 — Approvals, « Mes actions » and the bell (P10, P4) ✅ (PR #84, V64)
- **Branch**: `feature/f7-approvals-actions`
- **Read**: `36` §P4, `docs/core/ROLES-ROUTINES.md`; read branch `feature/approval-rules` first
  (step 0.3) and reuse the existing `process_*` engine instead of writing a new one.
- **Do**: one approval mechanism for every document type (circuit by amount and type, approver
  by role and project, refusal with a reason, owner override traced); « Mes actions » = the
  filtered list of what waits for me (uses F6 shared table); the bell counts it. In-app only.
- **Proven on**: purchase-order approval (the « Viser / Refuser » of the mock-up).
- **Tests**: a BC above the threshold needs two approvals; the approver sees it in « Mes actions »;
  an approver cannot approve their own request (`incompatible_role_pair`).
- **Decision D135 (F7, owner 17/12/2026)**: a BC needs a visa only from **5 000 TND** (system rule
  `PURCHASE_ORDER_APPROVAL`, `amount_min` 5000, changeable per chantier with `amount_threshold_override` or per company
  with its own rule): chef de projet, then Direction; below, « Confirmer » confirms as before. While waiting the BC is
  `PENDING_APPROVAL` (« En visa »); refused → back to DRAFT with the reason; cancelled → its visa stops.
  **Own request**: whoever started a visa cannot approve it (checked on `process_instance.created_by` in
  `completeStep`, for every document, payments included; the steps `DRAFT` / `POST` are not visas); the owner may,
  recorded as `STEP_OWNER_OVERRIDE` with `ownRequest:true`. This replaces the `incompatible_role_pair` idea for visas.
  What a document becomes when its visa ends is its module's `ProcessSubjectHandler` (BC first; cash and ticket keep
  their older hooks). « Mes actions » = `GET /api/my-actions` (À faire / En retard / Fait, server page and counts);
  the bell shows the « À faire » count and opens it. Step 0.3: `feature/approval-rules` is closed, not merged — its
  useful parts (owner override, active approvers only, V41) are already in `main`.

### F8 — Numbering and validation lock (P11, P12) ✅ (PR #85, V65)
- **Branch**: `feature/f8-numbering-lock`
- **Do**: a numbering table per company × document type × year, taken **inside** the
  validation transaction (no gap on rollback); format set per company. Validated or paid
  documents refuse updates in the backend and the database; correction = counter-document
  linked to the original; month closing per company and project.
- **Proven on**: purchase orders (number given at validation, then frozen).
- **Tests**: 100 parallel validations → 100 consecutive numbers, no gap, no duplicate; update of
  a validated BC refused (API and SQL); a closed month refuses a new entry dated in it.
- **Decision D136 (F8, owner 17/12/2026)**: BC number `BC-2026-0001` — per company, document type and year (year of
  the BC date), given when the BC becomes CONFIRMED (direct, or after its last visa), inside that transaction
  (`hydra_next_number` locks the counter row: no gap, no duplicate; a rollback gives the number back). The typed
  reference stays as « Réf. fournisseur ». Out of draft, a BC is frozen by trigger (number, chantier, supplier, date,
  reference, lines; no delete); expected date, notes, document and status moves stay allowed. Correction =
  « Corriger »: the BC is cancelled with a reason and a new linked draft (`replaces_id`) is created; refused after a
  reception. Month closing `period_close` per company or chantier: Direction closes (`PERIOD_CLOSE`), only the gérant
  re-opens (`PERIOD_REOPEN`, reason required, history kept). `hydra_month_closed` guards BCs now (create, validate,
  change; CONFIRMED → CLOSED and a visa refusal still pass); caisse joins in V1 with its counting and PV steps.
  Trigger refusals are « HYDRA:CODE:message » and become a 409 in French.

## 5. After the foundation (not to start before F1–F8)

> **Before any money work, open `docs/plan-metier/39-ARGENT-LECONS.md`** (lessons from the lab
> company's finance data, rules R1–R16, expert adjustments A1–A8, how to reopen it). Everything in it
> can change: re-check it with the finance team and the accountant first.

1. **Order of the money V1: `39` §9.3 (D137, 17/12/2026)** — V1.0 cumulative visa threshold (D138), V1.1 ledger
   core, V1.2 bank import and matching, V1.3 invoice → payment, V1.4 cash box. Then the
   **V1 money flow** on one real SOC-A project, run beside Excel for one month: purchase order
   → reception → invoice → payment, by article with the cost key (`35` §2–§4, `FLOWS.md`).
   Built **with** the « Saisies de terrain à vérifier » inbox (`35` §11, SAI-01…06) and,
   during it, level 1 of search (S4), « Mes actions » + bell (S5), document register (S6).
2. **M0** sync API for mobile (`37` §6), then **M1–M3** mobile client by GLM from prompts
   written by Claude (`37` §7, `38`), at the latest 3 months after the office work began (D125).

## 6. Prompt to start a new session

Paste this in a new session, with any AI, opened on this repository:

> Read AGENTS.md and TASKS.md. Take the first task that is todo and free. Open the README of its module in docs/modules/.
> Show me the plan (files, migrations, tests, rule IDs) before any code. Explain it to me in simple words.

## 7. What a new account does not have

| Missing | What to do |
|---|---|
| Earlier conversations and this PC's Claude memory | Not needed: everything decided is in `docs/plan-metier/35…38`, `36`, this file |
| Connectors (Supabase, Render, Vercel, GitHub) | Connect them in the new account's settings; Claude uses them read-only unless the owner asks |
| The clickable mock-up | The repo copy `docs/core/maquette/socle.html`, or share the artifact from the first account |
| Secrets | Only in Render, Vercel and Supabase dashboards; never in the repo or the chat |
