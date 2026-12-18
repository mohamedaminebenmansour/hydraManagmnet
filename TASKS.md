# TASKS — what is being done now, by whom, what is next

Shared by the owner, Claude account1, Claude account2, GitHub Copilot and GLM.
How to use it: `AGENTS.md` §1. Status: `todo`, `doing`, `done`, `blocked`.
Update this file **in the same branch** as the work. Newest handoff note first.

**Current phase (18/12/2026): foundation F1–F8 done; money V1 (T12): V1.0 to V1.6 merged; hand-test fixes, V1.7 costs by lot and V1.8 field entries in review.**
`main` is protected: every change goes through a pull request with green `backend` and `frontend` checks.
Work order: `docs/core/FOUNDATION-STEPS.md`, then `docs/plan-metier/39-ARGENT-LECONS.md` §9.3.
One account works on the money code at a time (T12). Free tasks for the other account: T1, then T10.

## Owner tasks (only the owner can do these)

| # | Task | Status | Note |
|---|---|---|---|
| O1 | Merge PR #59 `fix/a0-security-deps` (tests green; 1 conflict in `docs/MAP.md`: keep both sides) | done | Security updates, `render.yaml`, change-impact map |
| O2 | Merge PR #58 `chore/audit-architecture` (clean, tests green) | done | Audit corrections |
| O3 | Merge PR #60 `chore/plan-docs-architecture` (1 conflict in `00-INDEX.md`: keep both, `| 33 |` above `| 34 |`) | done | Doc 33 |
| O4 | Merge `chore/shared-work-board` (this file and `AGENTS.md`) | done | PR #57 |
| O5 | Database backup in Supabase before F1 | skipped | Free plan has no backups; F1 has no effect on the live app (owner role bypasses RLS). Needed before F2 |
| O6 | Written agreement with SOC-A (ownership of HYDRA, the analysis tool, data use) | todo | Before any real data is loaded (`35` §7) |
| O7 | Frankfurt server: copy the 8 secrets to `hydra-api-fra`, or decide to stay on Oregon | todo | Does not block F1 |
| O8 | Decide keep / finish / close: `feature/approval-rules`, `feature/bordereau`, `feature/ouvrages`, `chore/cleanup` | blocked | Waits for T1 |

## Work tasks

| # | Task | Owner | Status | Branch / PR | Depends on |
|---|---|---|---|---|---|
| T1 | Read the 4 old branches (read-only) and give a keep / finish / close verdict for each | — | todo | none (report in this file) | — |
| T2 | **F1** Database roles and RLS policies | account2 | done | `fix/s0-rls-policies` (PR #71) | O1 |
| T3 | **F2** Switch to `hydra_app` (+ replace all secrets, pre-login SECURITY DEFINER functions); transaction scope deferred to F2b (D130) | account2 | done | `fix/s0-tenant-context` | T2 |
| T4 | **F3** History of every change (trigger on every table, « Historique » tab on BC) | account2 | done | `feature/s1-history` (PR #80) | T3 |
| T5 | F4 One record per third party (tax id, duplicate check, merge) | account2 | done (PR #81) | `feature/s2-referentials` | T4 |
| T6 | **F5** Permissions by tool and scope | account2 | done (PR #82) | `feature/s3-permissions` | T5 |
| T7 | **F6** Page shell, module registry, shared table | account2 | done (PR #83) | `feature/front-shell-grid` | T6 |
| T8 | **F7** Approvals, « Mes actions », bell | account2 | done (PR #84) | `feature/f7-approvals-actions` | T7, O8 |
| T9 | **F8** Numbering and validation lock | account2 | done (PR #85) | `feature/f8-numbering-lock` | T8 |
| T10 | Review docs 40–42 against `35` (are they consistent with the V1 scope? which phase?) | — | todo | docs only | — |
| T11 | Upgrade Angular 18 → 22 (one major version at a time, `ng update`), then remove the Angular ignore rule in `.github/dependabot.yml` | — | todo | `chore/angular-upgrade` | T3 |
| T12 | **Money V1**, in the order of `39` §9.3 (D137): V1.0 cumulative visa threshold, V1.1 ledger core, V1.2 bank import, V1.3 invoice → payment, V1.4 cash box | account2 | V1.0–V1.6 done (PR #86, #87, #90 to #94); review: fixes of the hand test (PR #95), then V1.7 costs by lot (PR #96), then V1.8 field entries | `fix/money-screens-hand-test`, `feature/v1-7-couts-par-lot`, `feature/v1-8-field-entries` | T9 |

Mobile (`hydra_v0`) is **frozen** until the money V1 works (`35` D123). Money V1 starts after T9
and begins by reopening `docs/plan-metier/39-ARGENT-LECONS.md` §8.

## Shared findings

- 16/12 — The repo is **public**: keep every example anonymised (AGENTS.md §3).
- 16/12 — Copilot review (unverified, to check in F1): about 190 of 456 SQL queries may lack a
  company filter; some tables with `org_id` have no protection; some tables have no `org_id`.
  F1's isolation test must discover these by itself.
- 16/12 — CI runs the tests as the PostgreSQL superuser, which bypasses RLS. F1–F2 tests must run
  as `hydra_app`, otherwise they prove nothing.
- 13/12 — Live database: the app connects as `postgres`; `hydra_app` does not exist; 21 tables
  have RLS enabled with 0 policies; latest migration V58, next is V59.
- 13/12 — Mobile `hydra_v0`: direct Supabase access, role chosen at build time (`USER_ROLE`), no
  login. Its Supabase project was inactive on 13/12. Never connect it to real data; it moves behind
  the HYDRA API at step M1.
- Docs 40–42 (bordereau → estimation, lot 2 site analysis, reusable stock and probabilistic
  simulation) were added on 15/12 by another session. Level 4 in the ladder: later phase.

## Handoff notes

- 18/12/2026 — account2 — **V1.8 « Saisies de terrain » coded** on `feature/v1-8-field-entries`, on top of PR #96: merge #95, #96, then
  this one. Fiche `docs/modules/saisies-terrain.md`, choices D148 (`39` §9.3). Migration V76, next V77. New: `field/`, front
  `features/field/`, route `/terrain`. Tried by hand with invented data. After the update, people must sign in again.
  Next in T12: one real project run beside Excel for a month (needs the owner, task O6 first).
- 18/12/2026 — account2 — **V1.7 « Coûts par lot » coded** on `feature/v1-7-couts-par-lot`, on top of PR #95: merge #95 first. Fiche
  `docs/modules/couts.md`, choices D147 (`39` §9.3). Migration V75, next V76. New: `cost/`, front `features/costs/`. Tried by hand
  (steps 1 to 7 of the fiche) with invented data. After the update, people must sign in again to get the new permissions.
- 18/12/2026 — account2 — **Hand test of the money screens** (steps 1 to 15 of `docs/modules/tresorerie.md` §12, invented data,
  empty local database) on `fix/money-screens-hand-test`. All 15 steps pass after the fixes. Main fixes: first login from `/login`,
  « Reçu » button missing, finance steps not sent to the treasurer (V74 `hydra_holds_role`), treasurer could not propose a RIB, sign of
  a transfer seen from the box that receives it, approval steps in French (V73), amounts with 3 decimals, menu as a drawer on a phone. Next migration V75.
  Left for the owner: a site manager with `CASH_READ` sees the bank account and its balance; a month can be closed before it ends.
- 18/12/2026 — account2 — **V1.6 « Valider le mois » coded** on `feature/v1-6-month-review`, on top of V1.5. Merge in this order:
  #92, #93, then this one. Rules T21–T22, choices D146. No migration (next V73). New: `period/MonthChecks`,
  `period/MonthReviewService`, front `month-review.component`. Screens not tried by hand: steps 7–15 of `tresorerie.md` §12.
- 18/12/2026 — account2 — **V1.5 supplier RIB coded** on `feature/v1-5-supplier-rib`, built on top of V1.4: merge PR #92 first.
  Rules T19–T20, choices D145. Migration V72, next V73. New: `cash/rib/`, front `features/cash/rib/`. Screens not tried by hand.
- 18/12/2026 — account2 — **V1.4 cash box coded** on `feature/v1-4-cash-count` (PR to merge by the owner). V1.3 merged (PR #91).
  Rules T15–T18 of `docs/modules/tresorerie.md`, choices D144 (`39` §9.3), taken while the owner was away. Migration V71, next
  V72. New: `cash/count/`, front `features/cash/count/`. Database tests run in CI only; screens not tried by hand.
- 18/12/2026 — account2 — **V1.3 invoice → payment coded** on `feature/v1-3-invoice-payment` (PR to merge by the owner). Guards
  merged before (PR #90). Rules T12–T14 of `docs/modules/tresorerie.md`, decisions D143. Migration V70, next V71. New:
  `cash/payable/`, `purchase/FactureRules`, `purchase/FactureQuery`, front `features/cash/payable/`. Fixed on the way: the
  « Factures » list was always empty, the invoice form had no supplier nor due date, a payment in approval could still be
  edited. Database tests run in CI only. Left out: one payment for several invoices on screen, BC/BL price matching, computed
  withholding tax. Next: V1.4 cash box count (open: who pays a transit gap).
- 18/12/2026 — account2 — **Holes of `47` closed** on `fix/money-v1-guards` (PR to merge before V1.3). A, B, C, M1–M6 were
  checked in the code, all true, fixed with one test each (V69, `LedgerRules.checkCorrection` / `isReversed`,
  `CashService.voidMovement`, `PurchaseOrderApproval.lockCumul`, `PeriodCloseService` TRANSIT_OPEN; front: « Écart de
  transit », « Annuler l'envoi », « Clôturer quand même »). Left for the owner: M7 (box without holder), who pays a
  transit gap (V1.4), D-BP / D-FA / D-IM of `44`–`46`. Next: plan of V1.3.
- 18/12/2026 — account1 (Claude, project thread) — **Docs only, no code.** Added `docs/plan-metier/44` (payment voucher,
  chain BC → BL → invoice → voucher → payment → bank line, hybrid validation lanes that reuse the D141 modes, who signs per
  payment means, one-page « Valider le mois »), `45` (invoices received / issued, El Fatoora, TEJ, proposed module M25),
  `46` (cost key: project or company « Siège », bordereau article suggested from resource + ouvrage, redesigned voucher)
  and `47` (review of the money code V1.0 + V1.1: 4 outside findings checked + 7 more holes, still open on `b0baf1e`).
  Pointer notes added in 03, 09, 15, 16, 19, 20, 35, 39, 40, `core/FLOWS.md`, `modules/tresorerie.md`.
  **For V1.3**: read `47` first (fix void after reversal, void balance check, reversal two-person rule, transit gap, DB lock),
  then `44` §4 and `46` §3–4. All D-BP / D-FA / D-IM decisions are proposals waiting for the owner.
- 18/12/2026 — account2 — **V1.2 merged (PR #87, all checks green, database tests included).** Last migration V68,
  next V69. **Next: V1.3 invoice → payment** (plan first, owner's OK before code). What exists already:
  `FactureService` / `FactureController` (`/api/factures`, V34: DRAFT → VALIDATED / CANCELLED, lines, link to BC and BL),
  `cash_movement.facture_id` + `bc_id` (V35), `PaymentFacade.submitPayment` takes a `factureId`.
  To check or build: paid / left to pay per invoice, refuse paying more than what is left, same supplier reference
  twice, « à payer » list by due date, invoice endpoints use STOCK_VIEW / STOCK_MOVE (finance may lack them), an OUT
  payment is always « Argent réel » (loan repayment must choose its type).
  Owner test still to do by hand: `docs/modules/tresorerie.md` §12, steps 1–6.
  Free for the other account: T1 (read-only verdict on the old branches), then T10 (docs only). Not T12.
- 17/12/2026 — account2 — **V1.0 + V1.1 merged (PR #86). V1.2 coded** on `feature/v1-2-bank-import` (PR to open).
  V67 (`bank_import_profile`, `bank_statement`, `bank_line`, BANK_RECONCILE); `cash/bank/*` (reader Excel/CSV,
  import with overlap / same file / running balance / opening gap checks, sure auto-match, match / unmatch /
  create movement, list + export + per-account summary); month close blocked by unexplained bank lines (D140);
  « Mes actions » > 90 days. Front: import dialog with column picker, bank card on the account, page « À expliquer ».
  D141 added on the same PR: « Règles de la trésorerie » (limit + control NONE / REVIEW default / APPROVAL, V68,
  `CashSettingsService`, « Banque à vérifier » / « Banque à valider » in « Mes actions »).
  Compiled here, Karma 11/11; DB tests in CI. Not here: splitting a bank line, 1:N matching, cheques (V2).
  Next: V1.3 invoice → payment.
- 17/12/2026 — account2 — **Money V1.0 + V1.1 coded** on `feature/v1-ledger-core` (PR to open, owner merges).
  V1.0: BC visa on the 30-day total per supplier and chantier (`PurchaseOrderApproval.cumulative`, D138).
  V1.1: V66 (bank pots, type of money, transit, lock, closed month, OP numbers, `cash_pot_leg`), `cash/ledger/*`,
  `MoneyKind`, `RibKey`, « Mes actions » « Argent à réceptionner », party merge flag; front: balance cards, bank
  account dialog, holder, « Reçu » / « Reçu en partie » / « Contre-passer », type of money on IN, BC hint.
  Compiled here (`mvnd test-compile`, `npm run build`, Karma 7/7); DB tests run in CI only.
  Known limit: an OUT payment (submit-payment) is always « Argent réel »; choose the type of a loan repayment in
  V1.3. Next: V1.2 bank import (`39` §9.3).
- 17/12/2026 — account2 — **F8 merged (PR #85). Money V1 (T12) started** on `feature/v1-ledger-core`.
  Owner research on money read and recorded in `39` §9 (findings, what we do not take, build order D137,
  cumulative threshold D138); `15` §2 cash-deductibility line marked « to confirm with the accountant ».
  Next: the module fiche and the plan for V1.0 + V1.1, waiting for the owner's OK before code.
- 17/12/2026 — account2 — **F8 (T9) coded**, branch `feature/f8-numbering-lock`, waits for CI and the owner's merge.
  Owner decisions (D136): number `BC-2026-0001` per company and year, given at validation; Direction closes a month,
  only the gérant re-opens (reason required); closed months guard BCs now, caisse in V1.
  Files: `V65__numbering_lock.sql` (`doc_number_series` + `hydra_next_number`, `purchase_order.number` / `replaces_id`,
  `period_close` + `hydra_month_closed`, triggers `hydra_po_guard` / `hydra_po_line_guard`, permissions PERIOD_CLOSE /
  PERIOD_REOPEN); `common/numbering/DocumentNumbering`; `PurchaseOrderService` (number at direct confirm, month checks,
  `correct`), `PurchaseOrderApproval.onApproved` (number after visas); `period/PeriodCloseService` + `PeriodController`
  (`/api/periods`, `/close`, `/reopen`); `GlobalExceptionHandler.hydraRule` (trigger « HYDRA:CODE:msg » → 409);
  list / export: « N° » column (last in Excel). Front: BC number, « Corriger », lock note; page « Clôtures »
  (`/clotures`). Tests: `purchase/BcNumberingLockTest`, `period/PeriodCloseTest` (CI only), `periods.component.spec.ts`
  (3 pass locally). Left: numbers for BL / factures (same function), company prefix screen, caisse under the month lock.

- 17/12/2026 — account2 — **F7 (T8) coded**, branch `feature/f7-approvals-actions`, waits for CI and the owner's merge.
  Owner decisions (D135): BC visa only from 5 000 TND (chef de projet, then Direction); below, confirmed directly;
  nobody approves their own request, the gérant may (recorded `STEP_OWNER_OVERRIDE`, `ownRequest:true`).
  Files: `V64__approvals_bc.sql` (BC status `PENDING_APPROVAL`, system rule `PURCHASE_ORDER_APPROVAL`);
  `process/ProcessSubjectHandler` (what a document becomes when its visa ends; BC is the first, cash and ticket keep
  their old hooks); `purchase/PurchaseOrderApproval` (submit / approve / refuse → DRAFT / withdraw on cancel);
  `ProcessService` (own-request rule in `completeStep`, handler calls, `startByTemplateId(..., visibilityPermission)`);
  `process/MyActionsService` + `MyActionsController` (`GET /api/my-actions?tab=TODO|LATE|DONE`, `/count`).
  Front: `features/process/my-actions.component` (`/mes-actions`, `/mes-taches` redirects), bell links to it,
  BC « En visa » in model / list / detail. Tests: `purchase/BcApprovalTest` (CI only), `my-actions.component.spec.ts`
  (3 pass locally). Left for later: the approval desk only handles payments, so a BC line opens the visa page
  (`/processes/:id`, Viser / Rejeter); old `my-tasks.component` is unused (delete in a cleanup);
  notification switch per type (NOT-E) and mail (NOT-C) not done. Step 0.3: close `feature/approval-rules`.

- 17/12/2026 — account2 — **F6 (T7) coded**, branch `feature/front-shell-grid`, **stacked on F5** (`feature/s3-permissions`,
  PR #82): merge #82 first. Files: front `core/modules/menu.ts` + `app.modules.ts` + one `features/<module>/<module>.manifest.ts`
  per module (the shell menu is built from them and the permissions; `shell.component.ts` lists no page any more),
  `shared/list/` (`list-query.ts`, `filter-bar.component.ts`, `grid.component.ts`), `stock/bc-list` rewritten on them,
  `purchase.service.ts` (`searchBcs`, `exportBcs`; `loadBcs` now reads the `{items}` page the API answers — the BC
  list and the BC pickers in caisse / BL were empty before), `permissions.ts` (PROCESS_ADMIN, PARTY_ADMIN);
  back `purchase/PurchaseOrderListService` + 2 endpoints in `PurchaseOrderController`. Tests: `list-query.spec`,
  `menu.spec` (run locally: 7/7 green), `BcFilterTest` (no DB), `BcListExportTest` (as hydra_app, CI).
  Decision D134. Not done: views shared with a role (FB-04 second half: needs a table), company / project selectors
  in the top bar (SH-02), `org_module` (MOD-04), other lists on the shared component (one by one during V1).

- 17/12/2026 — account2 — **F5 (T6) coded (backend)**, branch `feature/s3-permissions`, waits for CI and the owner's merge.
  Files: `V63__permission_scope.sql` (function `hydra_sees_project(project, user, permission)`, permissions
  `PROCESS_ADMIN` + `PARTY_ADMIN` for OWNER, Direction → ALL, template `COMPTABLE_EXT`); module scope checks switched to
  that function in `CashService`, `PurchaseOrderService`, `BonLivraisonService`, `FactureService`, `StockService`,
  `TicketService`, `ProcessService` (`requireProjectAccess` + `requireOwner` → PROCESS_ADMIN), `ProjectService.companyWide`
  (PROJECT_READ only through an ALL role); every `hasRole('OWNER')` replaced by a permission; endpoints without a check
  annotated (`AuthController`, `MyProfileController`, `ProcessController`, `CompanyProfileController`,
  `GroupementController`, `UserController` absence, `/api/events`, `/api/system/storage`); `PartyDuplicateService`
  → PARTY_ADMIN. Tests `security/EndpointPermissionTest` (no DB; checked locally on the compiled classes: 216
  endpoints, only the 7 public ones without a check) and `security/RoleMatrixTest` (as hydra_app, CI).
  Decision D133. Behaviour change: chef de projet / conducteur / ingénieur / QA no longer see every chantier (only
  their own); Finance, Direction, Achat… (ALL roles) now see every chantier for their permissions.

- 17/12/2026 — account2 — **F4 (T5) coded**, branch `feature/s2-referentials`, waits for CI and the owner's merge.
  Files: `V62__party_identity.sql`, `cash/PartyIdentity`, `cash/PartyDuplicateService`, `cash/PartyService`
  (tax id, duplicate check, delete checks every reference), `cash/PartyController` (3 endpoints), tests
  `PartyIdentityTest` + `PartyDuplicateTest`; front `party-list` (matricule field, duplicate warning),
  new `party-merge-dialog`, `party-detail` (matricule, « Fusionné dans »), `cash.model.ts`, `party.service.ts`.
  Decision D132. Local: frontend build green, backend compiles, name rule checked with jshell; DB tests → CI.
  After merge, owner: open Sous-traitants → « Doublons probables » and merge the real duplicates.

- 17/12/2026 — account2 — **F3 (T4) coded**, branch `feature/s1-history`, waits for CI and the owner's merge.
  Files: `V61__change_history.sql` (table `change_log`, trigger `hydra_history` on every table except
  `hydra_history_excluded()`, helper `hydra_enable_history`), `history/ChangeContext`, `history/ChangeHistoryService`,
  `TenantAwareDataSource` (sets `app.origin`), `PurchaseOrderController/Service` (`GET /{id}/history`),
  `BordereauImportService` + `ControleImportService` (`asImport()`), tests `ChangeHistoryTest` + `HistoryCoverageTest`,
  front `shared/history-timeline.component.ts`, `stock/bc-detail` (tabs Détails | Historique), `history.model.ts`.
  Decision D131 in FOUNDATION-STEPS. Local: frontend build green, backend compiles; tests need PostgreSQL → CI.
  Left for later: TRA-02 (F7), other hard deletes (V1), « Historique » on other pages (one component, one endpoint each).
  **Rule for every next migration**: a new table calls `select hydra_enable_history('t');`.

- 17/12/2026 — account2 — **F2 live.** Production switched: Render has `DB_USER=hydra_app.<ref>`,
  `FLYWAY_USER`/`FLYWAY_PASSWORD` = owner role; `pg_stat_activity` shows the app pool as `hydra_app`. Owner
  tested login, projects, caisse, tâches, users with a test account. Branch `fix/session-duplicate-key`:
  `SessionConfig` (PostgreSQL upsert for session attributes) + `SessionConfigTest`. Still open (owner):
  rotate the `postgres` password (then `FLYWAY_PASSWORD`), new S3 keys, `OWNER_PASSWORD` in Render.

- 17/12/2026 — account2 — **F2 (T3) coded**, branch `fix/s0-tenant-context`. Files: `V60__app_role_prelogin.sql`,
  `AuthController` (login runs inside the user's company), `PasswordTokenService` + `PasswordResetController`
  (token/email lookup through SECURITY DEFINER, then one transaction inside the company), `EventLogService`
  (org-less events through `hydra_log_event_without_org`), `UserService` (email check across companies),
  `application.properties` (`initialize-schema=never`), `ci.yml` (creates `hydra_app` with LOGIN), new
  `AppRoleFlowsTest`. Decision D130: transaction-scoped context deferred to F2b (needed only before port 6543).
  Manual backup taken 17/12 (owner's Documents folder, 64 tables). The production switch is the owner's
  step, guide in the PR; undo = put the old `DB_USER`/`DB_PASSWORD` back in Render.

- 17/12/2026 — account2 — **F1 (T2) coded**, PR from `fix/s0-rls-policies`. Files: `V59__rls_policies.sql`,
  `TenantIsolationTest.java`, `docs/core/DB-ROLES.md`, `docs/MAP.md`, `docs/core/FOUNDATION-STEPS.md` (D129).
  Live check before coding: Supabase `postgres` has BYPASSRLS and owns all 64 tables, so V59 changes nothing
  for the live app until F2 switches to `hydra_app`. For F2: (1) the DB and storage secrets and the owner
  password were exposed in a chat on 16/12: replace them all in F2; (2) password reset (`password_token`)
  and events written without a user run before any org is known: give them SECURITY DEFINER functions like
  `hydra_login_lookup`; (3) run the whole suite as `hydra_app`; (4) take a manual `pg_dump` first (no backups on free plan).
- 16/12/2026 — account2 — Live Supabase cleaned: all Contrôle data (an import that looked like real company
  cash books) and all document records deleted on the owner's request; projects, users, cash and tickets kept
  (test data). The 21 stored files remain (owner checked: random test images). Rule: fake data only in HYDRA until F2.

- 16/12/2026 — account2 — Closed the 6 Dependabot PRs (#64–#69): each jumped the Angular build
  tools 18 → 22 and failed the frontend build. Added `.github/dependabot.yml` (security updates only,
  Angular major jumps ignored until T11) and task T11. The 6 alerts stay visible in the Security tab;
  build-time tools only. Unpushed-work search: nothing unpushed in HYDRA, `hydra_v0` or `hydra-etudes`.

- 16/12/2026 — account2 — GitHub set up with the owner's `gh` login: PRs #58, #59, #60 opened
  (tests green; #59 and #60 have a doc conflict the owner resolves in the web editor; Claude's
  local merge was refused by permission). Settings on: Dependabot alerts and security updates,
  secret scanning with push protection, CodeQL default setup, allow auto-merge, « update branch »
  button, ruleset `protect-main` (PR required, checks `backend` and `frontend` required, no force
  push, no deletion). Local commit guard on (`core.hooksPath .githooks`). Next: owner merges
  #58 → #59 → #60, then O5 backup and the port check (`TASKS` O5, setup step 6).

- 16/12/2026 — account2 — Created `AGENTS.md` (how every AI works, which document wins) and this
  `TASKS.md` from the real state of `main` (`2b21c19`). Merged since 13/12: foundation modules
  (#54), money lessons (#55), docs 40–42 (#56). Still unmerged: O1–O3. Next: owner does O1–O5,
  then any Claude account takes T2 (F1) in plan mode. Files: `AGENTS.md`, `TASKS.md`, `CLAUDE.md`
  (one line). Branch: `chore/shared-work-board`.
