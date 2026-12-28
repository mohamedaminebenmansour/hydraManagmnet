# HYDRA — map of the code

Use this file to find where things are. Open only the files a task needs.
Sizes are approximate line counts; files over 1,000 lines must be read by
section (grep the method, then read around it).


**Start here:** `AGENTS.md` (how to work, which document wins) and `TASKS.md` (what now, who, what next), both at the repository root.
**To change something that exists:** `docs/core/WHERE-TO-CHANGE.md` (rule → file, setting, test; checked by `tools/where/where.py`); then `python tools/hydra/hydra.py also <files>`: what else it touches.
## Backend — `backend/src/main/java/tn/hydra/`

| Package | Main files | What it does |
|---------|-----------|--------------|
| `project` | `ProjectService` (~670), `ProjectController`, `OuvrageService`, `OuvrageController`, `OuvrageType`, `BordereauService` (~650), `BordereauController`, `BordereauImportService` (~835 — read by section), `BordereauSheetReader` (T323: the header, the rows, an article on two rows; test `PriceListLayoutTest`) | Chantiers, their ouvrages, bordereau versions. `BordereauImportService.importExcel` imports an Excel bordereau (multi-sheet, warnings, specs, ouvrage suggestion — réservoir by `capacite_m3`, brise-charge by `sous_type`, other types only if exactly one — fourniture ↔ pose pairs saved both ways in `paired_line_id`, one fourniture per pose). The Excel file is kept as ONE document "Bordereau des prix" (ETUDE) in folder `02_TECH.BORDEREAUX` (via `FolderFilingService`), one revision per import, via `DocumentService.upload` / `RevisionService.uploadNewRevision`; storage failure cancels the import. `PUT /api/projects/{id}/bordereau/versions/{vid}/lines/ouvrage` = `BordereauService.assignOuvrage` (bulk ouvrage on DRAFT lines) |
| `cash` | `CashService` (the door, one-line calls), `cash/movement/` (T14: `CashAccess` who may see or write, `CashAccounts` boxes and balances, `CashText`, `MovementReads` one movement and the lists, `StatementReads` statement and export, `MovementRows`, `MovementInput` what may be typed, `MovementWriter` drafts, `MovementPosting` validate and cancel, `MovementApproval` called by the circuit), `CashController`, `PaymentFacade`, `PartyService`, `PartyMoneyQuery` (paid to and received from one third party, T126), `PartyIdentity` (F4: name key + similarity, pure Java), `PartyDuplicateService` (F4: candidates, duplicate report, merge), `PaymentMode`, `MovementNature`, V1.1 `MoneyKind` (R2) and `cash/ledger/` (`LedgerRules`: self-post limit, transit, OP numbers; `TransitService` « Reçu »; `CorrectionService` « Contre-passer »; `BankPotService`; `CashLedgerController`), V1.2 `cash/bank/` (`BankFileReader` Excel/CSV, `BankImportService`, `BankMatcher`, `BankReconcileService`, `BankLineQuery`, `BankController` /api/bank), V1.3 `cash/payable/` (`AllocationService`: payment ↔ invoice, never more than what is left; `PayableService`, `PayableController` /api/payables), V1.4 `cash/count/` (`CashCountService` blind count, surprise, signature; `CashGapService` gap decision; `CashCountRules` handover, feeding, month close; `CashCountQuery` lists; `CashCountController`), V1.5 `cash/rib/` (`PartyRibService` proposal and approval, `PartyRibRules` warnings before a transfer, `PartyRibController`) | Caisses, cash movements, parties (fournisseurs, sous-traitants), payment submission. F4: `GET /api/parties/duplicates/check` (PARTY_MANAGE), `GET /api/parties/duplicates` and `POST /api/parties/{id}/merge` (owner); create refuses a likely duplicate without `forceReason` (409 `PARTY_DUPLICATE`) and a used tax id always (409 `PARTY_TAX_ID_USED`); merge moves every column referencing `party` (catalogue) except append-only `stock_move`. `PaymentFacade.submitPayment` asks `ApprovalRuleService` which rule applies and keeps the withholding; reached only by `/api/cash/operations` and by a site ticket (T291b). `cash/UsualAmounts`: « Vouliez-vous dire 20 TND ? » (T338) |
| `process` | `ProcessService` (the door, one-line calls), `process/template/` (the models), `process/run/` (T14: `RequestStart`, `StepApproval`, `StepRefusal`, `StepAssignee` who receives, `StepRights` who may act, `StepReassign`, `RoleAssignees`, `RolesNeeded`, `RequestReads`, `ApprovalDesk`, `MyTasks`), `ProcessController`, `ApprovalRuleService` (~210), `RuleMatcher` (~225, pure Java) | Approval engine: templates (= rules with conditions, priority), steps (ANY/ALL, due days), instances, approval desk, my-tasks, per-chantier rules (opt-out), role assignees with substitute, absences. F7: `ProcessSubjectHandler` (what a document becomes when its visa ends), own-request rule in `completeStep`, `MyActionsService` + `MyActionsController` (`GET /api/my-actions`, `/count`) |
| `home` | `HomeController` (`GET /api/home`), `HomeQuery` (lines: asks the query of each list), `HomeMoneyQuery` (totals) | Home page (T19, D155) |
| `purchase` | `PurchaseOrderService` (~890), `PurchaseOrderListService` (F6: one filter → page, count per status, Excel export; sort allow-list), `PurchaseOrderApproval` (F7: BC visa, `ProcessSubjectHandler`; F8: number after the last visa), F8 `correct` (« Corriger »), `BonLivraisonService` (~780), `FactureService` (~700) + `match/` (T23, D157: `Gaps`, `InvoiceMatch`, `LineStateQuery`, `MatchRule`, `MatchController`), domain/, repository/ | BC → BL → facture, comparison, « Rapprochement ». F6: `GET /api/purchase-orders/search` and `/export` (STOCK_VIEW) |
| `stock` | `StockService` (~1,130), `StockController` + domain/, repository/ | Items, locations, moves, balances, reversals |
| `document` | service/`DocumentService`, `FolderFilingService`, `LocalFileStorage`, `S3FileStorage`, controller/, domain/, dto/ | Documents, revisions, folders, file storage. Folders = 2 levels by stable code (`02_TECH`, `02_TECH.BORDEREAUX`); `FolderFilingService.folderFor(projectId, code)` finds or creates a chantier folder from the template. `GET /api/system/storage` (owner, `StorageStatusService`) = storage type + persistent (shell shows a red banner when not) |
| `mail` | `MailService` (interface), `MailServiceSmtp`, `MailServiceDisabled`, `MailConfig` | Optional email: SMTP when `HYDRA_MAIL_HOST` + `HYDRA_MAIL_FROM` set, disabled otherwise. `sendAfterCommit` defers to after-commit. `deliver` says if it left. 4 templates (reset/invite/changed/morning). |
| `notice` | `NoticeClock` (the only `@Scheduled`), `NoticeJob`, `NoticeLetter`, `NoticeWords`, `NoticeService`, `NoticeController` | T81: the morning e-mail (`docs/modules/platform/mail-du-matin.md`) |
| `security` | `SiteDoor` (T188: permission and chantier, for every address that names a chantier; tests `security/WrongPersonTest`, `support/Addresses`, `support/OneOfEach`, files `backend/src/test/resources/wrong-person/`; `docs/modules/platform/mauvaise-personne.md`), `PermissionService`, `FolderAccessService`, `ToxicPairService`, `HydraUserDetailsService`, `SessionRevoker`, `PasswordPolicy` (U1), `TemporaryPasswordGenerator` (U1), `PasswordChangeRequiredFilter` (U1), `SessionRules` (T16: new session number, 1 h / 12 h limits) | Permissions, folder ACL, segregation of duties, password policy (min 12, blocklist, personal info), temp password generation, forced change at first login |
| `audit` | `EventLogService`, `AuditService`, `AuditController`, `JournalQuery` (pages, total, Excel), `JournalWords` (copy of the words, `python tools/audit/words.py`) | Append-only event log. Its words on the screen: `frontend/src/app/features/audit/audit-words.ts` (~180), checked by `AuditWordsTest` |
| `event` | `DomainEventService`, `EventType`, `DomainEventController` | Domain events (table domain_event, V47): one row per business action, written in the action's transaction by `DomainEventService.publish` (payment submitted, cash posted, step completed, BC created, BL received, facture recorded, bordereau imported / activated, document uploaded). Nothing consumes them yet. `GET /api/events` (owner) feeds the "Journal des événements" page. Not the audit log |
| `organization` | `TunisianIds` (pure Java MF/RIB validators), `CompanyProfileService`, `CompanyProfileController`, `GroupementService`, `GroupementController` | Company profile (legal identity, bank, logo) + groupements (joint ventures with members and shares). `GET/PUT /api/company`, `POST/GET/DELETE /api/company/logo`, `GET/POST/PUT /api/company/groupements`. Permission `ORG_SETTINGS` (OWNER only). Migration V54. |
| `controle` | `ControleImportFile` (records matching convert.py JSON), `ControleImportService` (~430), `ControleImportController` (~80), `ControleExcelReader` (~780, Java port of `tools/controle/convert.py`: .xlsx → `ImportFile`, same ids), `ControleNames` + `ControleNamesConfig` (names of the company's Excel, read from a private file: `docs/controle/NOMS-PRIVES.md`), `ControleArticleRules` (pure Java port of analyse.py plain/article/piece), `ControleRubriques` (pure Java: article → recap rubrique → famille), `ControleArticleService` + `ControleArticleController` | Archive of the company's cash Excel. `POST /api/controle/import` (PERM_CTL_IMPORT, multipart part "file", 20 MB max) parses + validates + persists a convert.py JSON export in ONE transaction (deletes the previous import's rows for the org, then re-inserts; NEVER touches `ctl_justification` / `ctl_validation`). `GET /api/controle/imports` (PERM_CTL_READ) — last 10 imports of my org. **Never touches `cash_pot` / `cash_movement`.** Tables: `ctl_import`, `ctl_account`, `ctl_line`, `ctl_st_account`, `ctl_st_line`, `ctl_justification` (no FK to `ctl_line` on purpose — a justification must survive a re-import), `ctl_validation`. Permissions `CTL_READ`, `CTL_JUSTIFY`, `CTL_IMPORT` (OWNER only). Migration V55. Articles (V56): at import every ctl_line gets raw_key = plain(cat), article = org alias (`ctl_article_alias`) or the analyse.py rule, piece = rule; `GET /api/controle/articles` (PERM_CTL_READ), `PUT /api/controle/articles/aliases` {rawKey, article, version} (PERM_CTL_JUSTIFY, 409 STALE, updates ctl_line.article in the same transaction). Tests: `ControleImportServiceTest` (CI-01..CI-08), `ControleExcelReaderTest` (CX-01..CX-08, builds a fake workbook in code), `ControleArticleRulesTest` (CA-01, CA-02, CA-07), `ControleArticleServiceTest` (CA-03..CA-06), `ControleRubriquesTest` (CB-01, CB-02), `ControleRecapReaderTest` (CB-03, CB-04), `ControleRecapServiceTest` (CB-05). Phase 2b (V57): optional sheets « Caisse à échéance » (account `caisse-echeance`, kind `echeance`, lines added after all others) and « Récap T.d.B dépenses » (JSON `recap`, table `ctl_recap`); every ctl_line gets rubrique + famille, recomputed when an alias changes. |
| `ticket` | `TicketService` (~1050), `TicketAccess` (who may read a ticket: asked by its pages, its photos and the papers linked to it), `TicketController` (~260), `TicketPhotoService` (~340, photos + deliverable files), `TicketType`, `TicketCatalog` (the types for the screens; `offered` = in the choice of a new one), `TicketWorkflow` | Signalements: 5 types (PROBLEME/RESERVE/DEMANDE/TACHE/VISA_DOCUMENT), categories, origine (RESERVE), ouvrage/party links; universal lifecycle OPEN→IN_PROGRESS→RESOLVED→CLOSED (+CANCELLED) for the first four; VISA keeps DRAFT→…→AS_BUILT. TACHE = office task, project optional (null = « Bureau »), is_private (creator+assignee only). Central visibility rule `canRead` + `readVisibilityFragment` (A4) used by get/list/search/summary/actions/timeline/comments/photos/files. Deliverable files (POST /{id}/files, phase DELIVERABLE) filed by category. `GET /api/tickets/catalog` / `/search` / `/summary` / `/{id}/actions` / `/{id}/timeline` / `/{id}/photos` / `/{id}/files`. |
| `user`, `role`, `auth` | `UserService` (~870), `UserController`, `MyProfileController` (U1, `/api/me`), `RoleService` (~320), `RoleScope` (T154: « Toute la société » or « Chantiers affectés »), `RoleController`, `AuthController` (login + last_login_at/first_login_at + password-policy + mail-status), `PasswordTokenService` (U2), `PasswordResetController` (U2), `ForgotPasswordRateLimiter` (U2) | Users (incl. absence, phone, job_title, last_login_at, password_changed_at, first_login_at), roles (with userCount + moduleKeys + confirm-impact + duplicate), login, my profile, forgotten password + invitation tokens. See `backend/docs/users.md`. |
| `history` | `ChangeContext` (`asImport()`, `reason(…)`: transaction-local `app.origin` / `app.reason`) | F3 (V61): who changes what, written by the database for every table. Imports (`BordereauImportService`, `ControleImportService`) call `asImport()`. Tests: `ChangeHistoryTest` (as `hydra_app`: API / IMPORT / SQL origins, append-only, isolation), `HistoryCoverageTest` (every table has the trigger or is excluded) |
| `imports` | (every Excel is opened by `common/ExcelFile`, T188) `ImportService` (read, show, confirm), `ListImport` (one class per kind of list: `PartyImport`, `ItemImport`), `ImportFile` (finds the titles) | Suppliers and articles from Excel (T82), front `features/imports/`; spec `docs/modules/platform/import-excel.md` |
| `timeline` | `ChangeHistoryService` (reads `change_log`, one entry per save), `RecordKind` (the tables of each record), `RecordGate` (who may read it: asks the module of the record), `HistoryWords` + `resources/timeline/words.txt` (French words, hidden columns), `RecordNames`, `ValueWriter`, `HistoryController` | T83 (V106): « Historique » on every page. `GET /api/history/{kind}?id=&page=`, with the right of the page. Spec `docs/modules/platform/historique.md`. It reads the other modules, no module reads it. Tests: `RecordHistoryTest` (rights, names, pages), `HistoryWordsTest` (every column and code has its word) |
| `tenant` | `TenantContext` (ThreadLocal org/user, `runAs`/`callAs`), `TenantContextFilter` (security chain, after auth; ids cached in session `HYDRA_TENANT`), `TenantAwareDataSource` (primary DataSource: `set_config('app.org_id'/'app.user_id'/'app.origin')` on borrow, reset on close) | Core 1a: tenant on every DB connection (JPA + JdbcTemplate, transactional or autocommit). RLS policies since V59 (F1), active once the app runs as `hydra_app` (F2). See `docs/core/DB-ROLES.md` |
| `config` | `CompanyTimeZone` (T154, D272: « today » is the day of the company), `DataSourceConfig` (primary tenant-aware DataSource + JdbcTemplate; `systemDataSource` / `@Qualifier("system") JdbcTemplate` with Flyway owner credentials, BootstrapRunner only), `SecurityConfig`, `CorsConfig`, `BootstrapRunner`, `DemoDataRunner` (off by default since T9), `DevDataSeedRunner`, `config/demo/` (`DemoScenarioRunner`, `DemoTachesScenario`, `DemoArgentScenario` (money, `HYDRA_DEMO_MONEY=true`), `DemoScenario`, `InMemoryMultipartFile`) | Security, CORS, seeding. `@Profile("demo")` demo pack creates the « HYDRA Démo » company + 9 users + 1 chantier + 11 signalements; never touches the real company. See `docs/DEMO.md`. |
| `common`, `exception` | `GlobalExceptionHandler` (F8: trigger « HYDRA:CODE:msg » → 409), `BusinessRuleException`, F8 `common/numbering/DocumentNumbering`, V1.1 `RibKey` (RIB key modulo 97, mask) | Errors → HTTP; legal numbers |
| `period` | F8 `PeriodCloseService`, `PeriodController` (`/api/periods`, `/close`, `/reopen`), V1.6 `MonthChecks` (blocks and warnings, used by the close too), `MonthReviewService` (`/review`, `/review/export`: « Valider le mois », overrides, Excel pack) | Month closing per company or chantier |

Migrations: `backend/src/main/resources/db/migration/`, last = **V78__rights_per_job.sql**.
Never edit an existing migration; the next one is the last number + 1. A new table must call `select hydra_enable_history('t');`
(or be added to `hydra_history_excluded()`), otherwise `HistoryCoverageTest` fails.
Recent ones: V38 rule columns · V39 FINANCE_ONLY rule · V40 step approvals (ALL mode) ·
V41 project_member default · V42 role substitute · V43 opt-out seed · V44 absences ·
V45 bordereau_version.source_document_id / source_revision · V46 two-level folder tree
(doc_folder_template.parent_code, sub-folder codes '<main>.<KEY>', 08_SST, backfill function
`hydra_backfill_folder_tree()`, unique (project_id, code) when no duplicates) · V47 domain_event ·
V48 ticket types (type/category/origin/location_text/ouvrage_id/responsible_party_id/
resolution_note/closed_at/closed_by/cancel_reason; type-conditional status check;
indexes on org+project+type+status, org+assignee+status, org+due_at) ·
V49 ticket_attachment (photos: ticket_id/document_id/phase BEFORE|AFTER|OTHER,
unique(ticket_id, document_id), on delete cascade, index org+ticket) ·
V50 ticket_comment (timeline: author_id/kind COMMENT|STATUS_CHANGE|SYSTEM/body/from_status/to_status;
index org+ticket+created_at) ·
V51 ticket TACHE type (type+status check add TACHE; is_private boolean;
ticket_attachment phase DELIVERABLE; project_id already nullable — no change) ·
V52 password_token (id/org_id/user_id/purpose RESET|INVITE/token_hash unique/expires_at/used_at/created_ip;
index user_id+purpose where used_at is null) ·
V53 user_profile_security (app_user: phone, job_title, last_login_at, password_changed_at, first_login_at) ·
V54 company_profile (company_profile: legal identity, bank, logo; groupement + groupement_member with shares;
ORG_SETTINGS permission granted to OWNER; RLS enabled on all 3 tables) ·
V55 controle_tresorerie (ctl_import / ctl_account / ctl_line / ctl_st_account / ctl_st_line /
ctl_justification / ctl_validation; archive of the company's cash Excel; never touches
cash_pot / cash_movement; CTL_READ / CTL_JUSTIFY / CTL_IMPORT permissions granted to OWNER;
RLS enabled on all 7 tables) ·
V56 controle_articles (ctl_line: article / piece / raw_key + index org+raw_key;
ctl_article_alias (org_id, raw_key) → article with version; RLS enabled) ·
V57 controle_recap (ctl_account.kind += 'echeance'; ctl_line: rubrique / famille;
ctl_recap (org_id, project, rubrique, amount) = Excel « Récap des dépenses par projet », replaced at each import; RLS enabled) ·
V58 tenant_context (functions `hydra_current_org()` / `hydra_current_user()` from `app.org_id` / `app.user_id`;
`hydra_login_lookup(email)` SECURITY DEFINER for login, execute revoked from public/anon/authenticated; no role, no policy) ·
V59 rls_policies (F1: role `hydra_app` NOLOGIN + grants; forced RLS policy on `hydra_current_org()` for every
table with `org_id`; child tables follow their parent; `security_invoker` on views. Guard: `TenantIsolationTest`) ·
V60 app_role_prelogin (F2: `spring_session*` tables in Flyway, `spring.session.jdbc.initialize-schema=never`;
SECURITY DEFINER `hydra_token_owner(hash)` and `hydra_log_event_without_org(…)`. Guard: `AppRoleFlowsTest` as `hydra_app`) ·
V61 change_history (F3: table `change_log`, append-only for `hydra_app` (select only, RLS by company); trigger
`hydra_history` → SECURITY DEFINER `hydra_record_change()` on every table except `hydra_history_excluded()`;
UPDATE keeps only changed columns, ignores `updated_at`/`version`/login timestamps, masks `password_hash`/`token_hash`;
origin API / IMPORT / SYSTEM / SQL from `app.origin`; helper `hydra_enable_history(table, parent_col)`) ·
V62 party_identity (F4: `party.tax_id` unique per company among non-merged, `name_key` set by trigger from
`hydra_party_name_key(name)` = `PartyIdentity.nameKey`, `merged_into` / `merge_reason`: a merged party is an inactive alias) ·
V63 permission_scope (F5: `hydra_sees_project(project, user, permission)` = owner, or the permission through a role with
scope ALL, or member of the chantier — the one chantier-visibility rule of every module; permissions `PROCESS_ADMIN`,
`PARTY_ADMIN`; Direction → ALL; template `COMPTABLE_EXT`). Every endpoint has a permission check
(`security/EndpointPermissionTest`); `security/RoleMatrixTest` = role × chantier A/B → OK / 403 / 404. ·
V64 approvals_bc (F7: BC status `PENDING_APPROVAL` « En visa »; system rule `PURCHASE_ORDER_APPROVAL` from 5 000 TND:
chef de projet then Direction; test `purchase/BcApprovalTest`). ·
V65 numbering_lock (F8: `doc_number_series` + `hydra_next_number` = BC-2026-0001 per company and year at validation;
`purchase_order.number` / `replaces_id`; `period_close` + `hydra_month_closed`; triggers `hydra_po_guard` /
`hydra_po_line_guard` freeze a BC out of draft and a closed month; permissions PERIOD_CLOSE / PERIOD_REOPEN; tests
`purchase/BcNumberingLockTest`, `period/PeriodCloseTest`).
V66 money_ledger_core (V1.1, D139: `cash_pot` type BANK + `bank_name` / `rib` / `holder_id`; `cash_movement.money_kind`
(R2), status IN_TRANSIT + `received_*` (R3), `reverses_id` (A3), `number` OP-2026-00001; view `cash_pot_leg` = every
balance; trigger `hydra_cash_guard` freezes posted rows and closed months; `hydra_po_guard` lets a party merge pass
(`hydra.party_merge`); `company_profile.cash_self_post_limit`; permission CASH_POT_MANAGE; tests
`cash/ledger/CashLedgerV1Test`, `purchase/BcCumulThresholdTest`, `common/RibKeyTest`).
V67 bank_statement (V1.2, D140: `bank_import_profile`, `bank_statement`, `bank_line` with a unique key per account;
permission BANK_RECONCILE; month close refused while a bank line is unexplained; tests `cash/bank/BankFileReaderTest`,
`cash/bank/BankReconcileTest`).
V68 bank_create_control (D141: `company_profile.bank_create_control` NONE / REVIEW / APPROVAL; review and proposal
columns on `bank_line`; `cash/ledger/CashSettingsService` GET/PUT /api/cash/settings; test `cash/bank/BankControlModesTest`).
V69 money_guards (D142, `47`: `hydra_cash_guard` freezes every field after validation and limits the state changes;
test `cash/ledger/MoneyGuardsTest`).
V70 invoice_payment (D143: `payment_allocation`, views `payment_allocation_state` and `facture_balance`, `project.kind` with
one « Siège » per company (`hydra_ensure_head_office`), `facture.withheld_amount`, locks on validated invoices,
`cash_movement.no_invoice_reason`; `purchase/FactureRules`, `purchase/FactureQuery` (lists « Factures » and « À payer »);
front `features/cash/payable/`; test `cash/payable/InvoicePaymentTest`).
V71 cash_count (D144: `cash_count` the signed count « PV », `cash_gap` missing or surplus money until decided, `cash_pot`
float and frequency, `company_profile.cash_gap_tolerance`, nature ECART_CAISSE, permission CASH_GAP_DECIDE; front
`features/cash/count/`; Excel helper `common/ExcelTable`; test `cash/count/CashCountTest`).
V97 current_account (D180: `cash_pot.type` CURRENT, `current_of`; `cash/ledger/CurrentAccounts`, front `current-account-dialog`; test
`cash/ledger/CurrentAccountTest`).
V72 party_rib (D145: `party_rib` one approved and one waiting RIB per third party, `cash_movement.party_rib_id` stamped by
trigger when a transfer is posted, `company_profile.require_rib`, permission RIB_APPROVE; front `features/cash/rib/`; test
`cash/rib/PartyRibTest`).
T37 A11 (D179, no migration): what a leaving person holds: `cash/count/HeldMoney`, `user/DepartureService`, front `features/users/leave-dialog`. T336: the tickets and approvals that wait: `process/run/WorkLeft`, `/api/work-left/{person}`, front `features/users/work-left`; a ticket is given with `features/tickets/ticket-give`.
V75 cost_key (D147: `cost_key` the shares of an order, invoice or payment, views `bordereau_article`, `cost_document`,
`cost_part`, permissions COST_READ / COST_ASSIGN; back `cost/`, front `features/costs/`; test `cost/CostKeyTest`).
V76 site_entry (D148: `site_entry` what was seen on site and its one decision, `site_media` its photos, function
`hydra_can_check_entry`, view `site_work_done`, permissions FIELD_CREATE / FIELD_CHECK; back `field/`, front `features/field/`,
route `/terrain`; test `field/SiteEntryTest`; T68, T99: `MyBoxQuery`, `MyBoxDesk`, `my-box`, route `/ma-caisse`).
V77 payment_voucher (D150: `payment_mode_def` the payment modes of a company, `payment_voucher_setting` the look of the bon,
`payment_voucher` one numbered bon per payment request, view `payment_voucher_state`, document type BON_PAIEMENT; back
`cash/voucher/`, front `features/cash/voucher/`, pages `/tresorerie/bons` and `/tresorerie/reglages-paiement`; tests
`cash/voucher/VoucherTest`, `VoucherPdfTest`).
V78 rights_per_job (D151, `docs/core/ACCESS-MATRIX.md`: permissions PURCHASE_READ / PURCHASE_WRITE / INVOICE_READ / INVOICE_WRITE /
BANK_READ, functions `hydra_has_permission`, `hydra_sees_project_any`, `hydra_sees_pot`, `hydra_sees_money`, `hydra_sees_process`,
readers of the folders 01, 03, 05 to 08; tests `security/AccessMatrixTest`, front `app.routes.spec.ts`).
V79 before_trial (D154: `bank_line_part` one bank line for several payments, view `bank_seen`, one link per movement and per account;
back `cash/bank/BankGroupFinder`, `BankUnseenQuery`, `cash/count/BalanceVisibility`; page `/tresorerie/non-vues`; tests
`cash/BeforeTrialTest`, `cash/bank/BankGroupFinderTest`).
V80 one_money_form (D156: a draft can be given up, DRAFT → VOID in `hydra_cash_guard()`; `cash_operation_key` one key per sending; back
`cash/operation/`, front `features/cash/operation/`; test `cash/operation/OperationTest`).
V81 invoice_match (D157: view `purchase_line_state`; rule of the company in `company_profile.invoice_*`; reason of an accepted gap in `facture.match_*`;
back `purchase/match/`, front `features/stock/invoice/`; tests `purchase/match/GapsTest`, `InvoiceMatchTest`). T124 (D253, no migration): `purchase/match/InvoiceMonth` says an invoice dated in a closed month, `GET /api/factures/month-check`.
V82 money_flow (D158: views `money_flow`, one row per part of a movement, and `money_road`, money that left and has not arrived; no table;
back `cash/insight/` (`FlowFilter`, `FlowTree`, `FlowQuery`, `FlowLines`, `FlowPath`), front `features/cash/flow/`; who sees which line `cash/ledger/MoneySight`; tests `cash/insight/FlowTreeTest`, `MoneyTreeTest`, `cash/ledger/MoneySightTest`).
V83 money_alerts (D159: `money_alert_setting`, what a company changed; `money_alert_snooze`, alerts postponed; the alerts are calculated;
back `cash/alert/` (`AlertKind`, `AlertRules`, `AccountStateQuery`, `AlertQuery`, `AlertSnooze`), front `features/cash/state/`, home card `features/home/watch-card.component.ts`; test `cash/alert/MoneyAlertTest`).
V84 money_seen_by_project (index `cash_movement (org_id, project_id)`: « Où va l'argent » checks the rights once per chantier, not once per row (T28 fix); back `cash/insight/FlowQuery.seesAll`).
V85 site_cash_alert (D161: the `code` check of `money_alert_setting` accepts `SITE_CASH`, « Chantier : payé plus qu'encaissé »; no table; dashboards T30:
back `cash/dashboard/` (`CompanyDashboardQuery`, `SiteDashboardQuery`, `DashboardWords`, `MondayPdf`, `ClientMargin` T43 with `market/MarketPosition`), `cash/insight/SiteMoney`, front `features/cash/dashboard/`
(`/tableau-de-bord`, first tab of `/projects/:id`); spec `docs/modules/cash/tableaux-de-bord.md`; test `cash/dashboard/DashboardTest`).
V86 cash_forecast (D162: tables `cash_forecast_item` (lines typed by a person) and `tax_calendar_item` (the tax dates of a company); alert codes `FORECAST_LOW`, `TAX_DUE`;
13-week forecast T31: back `cash/forecast/`, front `features/cash/forecast/` (`/tresorerie/prevision`); trial of another date T66: `ForecastTrial` (pure), `forecast-chart.component`; spec `docs/modules/cash/prevision-13-semaines.md`; test `cash/forecast/ForecastTest`).
V100 starting_position (T55, D190: columns `sub_attachment.opening*`, `mkt_decompte.opening*`; functions `hydra_sub_covered`, `hydra_mkt_covered`: is this payment inside
the starting position?; back `subcontract/OpeningService`, `market/MarketOpeningService`; front `opening-form.component.ts` in both features; spec
`docs/modules/subcontract/situation-de-depart.md`; test `subcontract/StartingPositionTest`).
V101 payment_source (T57, D191: table `payment_reason`, function `hydra_on_sub_account`, view `payment_source`, columns `money_flow.source`, `source_reason`: the document each payment pays, or a reason;
back `cash/source/`, front `features/cash/source/`; spec `docs/modules/cash/source-du-paiement.md`; test `cash/source/PaymentSourceTest`).
T79 « someone else changed this » (D212, no migration): back `history/Editions`, front `core/edition.ts`; spec `docs/core/CHANGED-BY-OTHER.md`; tests `history/EditionsTest`, `core/edition.spec.ts`.
V105 article_identity (T87, D210: table `project_article`; `bordereau_line.article_id`; `article_key` of `cost_key`, `site_entry`, `mkt_decompte_line` = id of the article; `sub_contract_line.article_id`; view
`project_article_use`; back `project/article/`, front `features/projects/bordereau-articles.component.ts`; spec `docs/modules/project/identite-article.md`; tests `project/article/ArticleRulesTest`, `ArticleIdentityTest`).
V102 sub_advance_alert (T24d, D207: the `code` check of `money_alert_setting` accepts `SUB_ADVANCE`; no table; back `cash/alert/AlertQuery.subAdvances` reads `subcontract/AccountQuery`; test `subcontract/SubAdvanceAlertTest`).
V103 morning_mail (T81, D208: tables `notice_setting`, `notice_refusal`, `notice_sent`; back `notice/`, front `features/entreprise/notice-settings.component.ts`, `features/account/notice-choice.component.ts`;
spec `docs/modules/platform/mail-du-matin.md`; tests `notice/NoticeTest`, `notice/NoticeWordsTest`).
V104 monday_mail (T61, D209: column `notice_setting.monday_on`, table `notice_reader`; back `notice/`, `mail/MailFile`; same spec §4 and test `notice/NoticeTest`).
V107 client_bill_life (T88, D213: tables `mkt_bill_step`, `mkt_receipt_place`, columns `mkt_market.accept_days`, `pay_days`; back `market/BillLife` (pure), `MarketBills`, `MarketLifeService`, `MarketLifeController`;
front `features/market/bill-life`, `receipt-places`, `client-delays`; spec `docs/modules/market/vie-du-decompte.md`; tests `market/BillLifeTest`, `MarketLifeTest`, `bill-life.spec.ts`).
V106 history_everywhere (T83, D211: no table; `hydra_record_change` names a member of a chantier, the lines of 18 tables learn their parent record, also in the changes already recorded; back `timeline/`).
V108 site_start_file (T62, D214: `project_start_skip`, what a person said is not needed; back `project/start/`, front `features/projects/site-start.component.ts` + `site-start-words.ts`; spec
`docs/modules/project/dossier-de-depart.md`; test `project/start/SiteStartTest`).
V109 dated_rates (T85, D216: tables `tax_rate`, `tax_rate_use`; back `tax/` (`TaxRates` reads, `TaxRateService` writes, `/api/tax-rates`), front `features/entreprise/tax-rates.component.ts` + `rate-form.component.ts`,
`core/services/tax-rate.service.ts`; spec `docs/modules/platform/taux-dates.md`).
V110 client_money_to_come (T65, D217: tables `mkt_expected_date`, `mkt_retention_back`, `mkt_caution`, columns `mkt_market.final_acceptance_on`, `retention_on`; back `market/ExpectedMoney` (pure), `MarketComing`, `MarketComingService`,
`MarketComingController`, read by `cash/forecast/ForecastQuery`; front `features/market/money-to-come.component.ts` + `coming.api.ts`; spec `docs/modules/market/argent-attendu.md`).
V111 articles_by_hand (T91, D218: columns `bordereau_line.provisional`, `add_reason`, `project_article.stopped_at`, `stopped_by`, `stop_reason`, `project.amendment_alert_rate`; view `bordereau_article`; back `project/article/ArticleHand*`,
`ArticlePaste`, `ArticleNumbers`, `project/BordereauLineWriter`; front `features/projects/bordereau-hand.component.ts`, `article-add`, `article-card`, `article-hand.api.ts`; spec `docs/modules/project/articles-a-la-main.md`; tests `ArticleHandTest`, `ArticlePasteTest`).
V112 supplier_profile (T92, D219: roles, terms and blocking on `party`, `company_profile.buyers_create_party`; back `cash/PartyTerms*`, `PartyCreationRight`, `PartyMoneyQuery`, `purchase/OrderSupplier`; front `shared/party/supplier-pick.component.ts`,
`features/cash/party/party-terms-card.component.ts`; spec `docs/modules/cash/fournisseur-rapide.md`; test `cash/QuickSupplierTest`).
V119 controls_and_billing_proofs (T96, D229: tables `control_rule`, `control_pass`, `company_list_item`, `article_test_need`, `quality_test`, `mkt_signed`, `mkt_signed_line`; back `guard/` (`Control` = the list, `ControlGate`, `/api/controls`), `quality/`
(`/api/quality`), `market/BillingProofs`, `SignedAttachment`; front `features/entreprise/controls.component.ts`, `shared/control-points.component.ts`, `features/market/tests*`, `signed-paper*`, `proofs.api.ts`; specs `docs/modules/platform/controles.md`,
`docs/modules/market/preuves-avant-facturation.md`; test `guard/BillingProofTest`).
V120 subcontract_checks (T97, D230: tables `sub_contract_check`, `sub_contract_clause`; back `subcontract/ContractProofs`, `ContractProofService`; front `features/subcontract/contract-proofs.component.ts`; spec `docs/modules/subcontract/contrat-signe.md`;
test `guard/SignedContractTest`).
V121 order_checks (T103, D231: tables `number_format`, `item_need`; back `purchase/OrderChecks`, `ItemNeeds`, `common/numbering/NumberFormats`; front `features/stock/order/order-checks*`, `item-needs*`; spec `docs/modules/purchase/controles-commande.md`;
test `guard/OrderCheckTest`).
V115 closed_months_and_subcontract_cost (T98, D220, D221: function `hydra_month_closed` covers the older months; views `cost_document`, `cost_part` rewritten, new view `sub_cost`, function `hydra_sub_vat`; back
`purchase/DeliveryRules` (D222), `cash/operation/SubcontractorDue` (D223), `period/MonthChecks`; test `scenario/ScenarioFaultsTest`).
V114 purchase_taxes (T93, D225: tables `purchase_tax`, `purchase_tax_value`, `facture_tax`; back `purchase/tax/` (`PurchaseTaxes` reads the list of a day, `PurchaseTaxService` changes it, `InvoiceTaxes` = taxes of one invoice, `/api/purchase-taxes`);
front `features/entreprise/purchase-taxes.component.ts` + `purchase-tax-form.component.ts`, `features/stock/invoice/invoice-taxes*.ts`, `core/services/purchase-tax.service.ts`; spec `docs/modules/purchase/taxes-achat.md`; test `purchase/tax/InvoiceTaxTest`).
V122 contract_delay (T94, D232: tables `mkt_delay_setting`, `mkt_stop_cause`, `mkt_contract_card`, `mkt_stop`, `mkt_stop_file`, `mkt_service_order`, right `STOP_DECLARE`; back `market/delay/` (`DelayClock`, `StopRules` pure; `/api/stops`,
`/api/markets/{id}/delay`), `document/service/PaperFiles` (attach a file to any record); front `features/market/delay/`; spec `docs/modules/market/delai-et-arrets.md`; tests `market/delay/*Test`, base of server tests `support/ServerTest`).
V123 letter_register (T95, D233: tables `let_setting`, `let_model`, `let_letter`, `let_file`, trigger `hydra_letter_guard`, rights `LETTER_READ`, `LETTER_WRITE`; back `letter/`, `/api/letters`, `common/PdfFonts`; front `features/letter/`;
start page `docs/modules/letter/README.md`; tests `letter/*Test`).
V124 money_to_claim (T104, D234: tables `mkt_claim_setting`, `mkt_interest_rate`, `mkt_claim`, columns `mkt_contract_card.offer_on`, `advance_percent`, `let_letter.claim_id`; back `market/claim/`, `/api/claims`; front `features/market/claim/`,
page `/a-reclamer`; spec `docs/modules/market/argent-a-reclamer.md`; tests `market/claim/*Test`).
V125 every_job_can_work (T110 to T113, D236 to D239: rights `CLIENT_PRICE_READ`, `QUALITY_WRITE`, roles `MAGASIN`, `METREUR`; back `project/ClientPrices`, `ticket/TicketFilter`; front `features/market/tests-page.component.ts`,
route `/essais`; test `security/JobRightsTest`).
V126 site_day (T59, T114, T115, D240 to D242: tables `site_day`, `site_day_line`, `site_resource`, `site_resource_rate`, columns `site_entry.asked_article_id`, `contract_id`, right `SITE_DAY_READ`; back `field/SiteDay*`, `field/SiteResourceService`,
`subcontract/SiteWorkQuery`, `article/ArticlePageQuery`; front `features/field/day*`, `features/projects/article-page.component.ts`, routes `/heures` (T170, `field/WorkforceQuery`, `field/workforce.component`), `/fiches`, `/fiches/:projectId/:day`, `/projects/:id/articles/:articleId`; test `field/SiteDayTest`).
V127 machines_and_conditions (T116, D243: tables `site_condition`, `site_day_condition`, columns `site_resource.origin`, `supplier_id`, `site_day_line.fuel_litres`, `contract_id`; back `field/SiteConditionService`; front `field/day-conditions`; spec `docs/modules/field/feuille-du-jour.md` FJ12 to FJ16)
V128 request_keeps_its_circuit (T106 step 1, D244: tables `process_version`, `process_version_step`, column `process_instance.version_id`, function `hydra_circuit_version`, trigger `hydra_request_circuit`; spec `docs/modules/process/circuits-configurables.md` §2; test `process/RequestCircuitTest`)
V129 stock_exit (T117, D245: tables `stock_exit`, `stock_exit_line`, `stock_exit_photo`, column `stock_move.reverses_id`, list `LOSS_CAUSE`; back `stock/StockExitService`, `StockExitQuery`, `StockExitController` `/api/stock/exits`; front `features/stock/exit/`, pages `/stock/sorties`, `/stock/sorties/new`; spec `docs/modules/stock/sortie.md`; test `stock/StockExitTest`)
V130 starting_check (T118, D246: table `starting_check`; back `opening/StartingBalanceQuery`, `StartingCheckService`, `StartingBalanceController` `/api/starting-balances`; front `features/depart/`, page `/soldes-de-depart`, mark `<app-start-mark>` on the contract, the market, the box, the dashboard; spec `docs/modules/platform/soldes-de-depart.md`)
V131 folder_access_per_company (T119, D247: table `folder_access_default`; back `security/FolderDefaults`, `FolderDefaultsController`; front `features/entreprise/folder-defaults.component.ts`). To merge after V130.
V132 cancel_delivery_and_bill (T120, D248, D249: columns `bon_livraison.cancel_reason`, `cancelled_by`, `cancelled_at`, `mkt_decompte.cancel_reason`, guard `hydra_mkt_guard`; back `purchase/DeliveryCancel`, `stock/MoveByHand`, `field/SiteEntryChecks`, `cash/operation/PayChecks`; spec `docs/modules/purchase/annuler-reception.md`, `docs/modules/platform/controles.md`; test `guard/RealMistakesTest`)
V133 second_step (T121, D250: tables `second_step_setting`, `second_step`, `second_step_code`, `known_device`; back `auth/SignIn`, `auth/second/`, `/api/auth/login/code`, `/api/me/second-step`, `/api/second-step/rule`; front `features/login/`, `features/account/second-step*`, page `/deux-etapes`, tab « Connexion » of « Entreprise »; spec `docs/modules/user/connexion-deux-etapes.md`; tests `auth/second/`)
V134 extra_work (T122, D251: tables `extra_work_setting`, `extra_work`, `extra_work_file`, list `EXTRA_CAUSE`, claim kind `EXTRA_WORK`; back `market/extra/`, `/api/extra-works`; front `features/market/extra/`, page `/travaux-en-plus`; spec `docs/modules/market/travaux-en-plus.md`; tests `market/extra/*Test`)
V135 site_test (T123, D252: tables `site_test_setting`, `site_test_rule`, `site_test_measure`, `site_test`, `site_test_value`, `site_test_file`; back `quality/site/`, `/api/site-tests`; front `features/market/site-test/`, page `/essais-chantier`; spec `docs/modules/market/essais-chantier.md`; tests `quality/site/*Test`)
T127 (D254, no migration): site pages on a phone; front `shared/forms/photos.component.ts`, `features/home/home-acts.ts` (`siteTiles`, `rareActs`), `features/stock/{bl-form.component,reception.api}.ts`; back `purchase/ReceptionQuery` (`/api/receptions/orders`, `/left`), `ticket/TicketPhotoService` (id of the phone).
V146 phone_silence (T146: `mobile_setting.silent_days`; back `auth/phone/PhoneSilence`, `/api/phones/silence`, line `PHONE_SILENT` of `home/HomeQuery`; spec `docs/modules/user/connexion-telephone.md` TP11),
V145 item_catalogue (T136, D259: tables `item_family`, `item_trait`, `item_code_counter`, `item_old_code`, list `BRAND_REASON`, right `ITEM_WRITE`; back `stock/catalogue/`, `/api/items`, `/api/item-settings/families`; front `features/stock/catalogue/`, pages `/stock/articles`, `/stock/articles/reglages`; spec `docs/modules/stock/catalogue.md`; tests `stock/catalogue/`)
V144 supplier_quotes (T135, D258: tables `price_request`, `price_request_line`, `supplier_quote`, `supplier_quote_line`, `supplier_item_name`; back `purchase/quote/`, `/api/quotes`, `/api/price-requests`; front `features/stock/quote/`, pages `/stock/devis`, `/stock/a-comparer`; spec `docs/modules/purchase/devis.md`; tests `purchase/quote/QuoteRulesTest`, `QuoteTest`). V137 and V138 belong to PR 252: merge it first.
V147 paper_becomes (T148, D268: column `site_entry.facture_id`, trigger `hydra_paper_back`, right `PAPER_SEND`, seven foreign keys to `document`; back `field/PaperBecomes`, `/api/field-entries/{id}/paper-kind`, `/of-invoice/{id}`; front `features/field/paper-choices.component.ts`, `shared/entry-media.component.ts`, `features/stock/facture-form.component.ts`; spec `docs/modules/field/papiers.md`; test `field/PaperToInvoiceTest`).
V148 subcontractor_invoice (T155, D273: table `facture_situation`, columns `facture.sub_contract_id`, `sub_other`, functions `hydra_sub_counted`, `hydra_sub_work`, `hydra_sub_left`, `hydra_sub_invoice_left`, view `facture_balance` reads the account for a joined invoice; back `subcontract/SubInvoices`, `SubInvoiceController`; front `features/stock/invoice/sub-answer.component.ts`, `sub-invoice-card.component.ts`; test `subcontract/SubInvoiceTest`; other tests of money can extend `support/WebCompany`)
V149 payment_circuit (T156, D274: columns `company_profile.pay_circuit`, `pay_finance_upto`, `pay_owner_above`; back `cash/circuit/`, `/api/cash/pay-circuit`, step key `SERVICE` in `process/run/`; front `features/entreprise/pay-circuit.component.ts`; spec `docs/modules/cash/demander-un-paiement.md`)
V150 payable (T149, D275: view `payable`; back `cash/payable/PayableQuery`, `market/MarketOwed`, `/api/payables?kind`, `/api/markets/owed`; front `features/cash/payable/`; spec `docs/modules/cash/a-payer.md`; test `cash/payable/PayableTest`)
V151 site_team (T162, D276: role `TEAM_LEAD`, `site_team`, `site_team_line`, `site_day.team_id`; back `field/SiteTeams`, `/api/site-teams`; front `features/field/site-teams`, `features/projects/site-places`; spec `docs/modules/field/equipe.md`; test `field/SiteTeamTest`)
V152 circuit_by_size (T163, D277: `process_template.way`, `decide_upto`, `process_step_instance.note` and `late_stage`, `company_profile.company_size`; back `process/chain/`, `/api/size-circuit`; front `features/entreprise/size-circuit`, `circuit-try`; spec `docs/modules/process/circuit-par-taille.md`; tests `process/chain/ApprovalChainTest`, `SizeCircuitTest`)
V153 site_request (T164, D278: `site_request`, `site_request_photo`, `site_request_act`, view `site_request_now`, `hydra_serves_request`, `hydra_request_turn`, `hydra_sees_request`; back `need/`, `/api/site-requests`; front `features/need/`, `/besoins`; spec `docs/modules/field/besoin.md`)
V154 company_start (T157, D279: `company_start_mark`; back `start/`, `/api/company-start`, `cash/bank/BankOpeningService`; front `features/start/`, `/mise-en-route`; spec `docs/modules/platform/mise-en-route.md`; test `start/CompanyStartTest`)
V155 contract_supply (T165, D280: `sub_supply_term`, `sub_contract_check.supply_frozen_at`; back `subcontract/SupplyTerms`, `SupplyTermService`, `/api/subcontracts/supply`; front `features/subcontract/supply-table.component`; spec `docs/modules/subcontract/qui-apporte-quoi.md`; test `subcontract/SupplyTermTest`)
V156 contract_papers (T166, D281: `sub_guarantee`, `sub_wage_word`, `hydra_sub_open_situations`; back `subcontract/LawPaperService`, `cash/operation/SubcontractorPapers`; front `features/subcontract/law-papers.component`; spec `docs/modules/subcontract/papiers-du-sous-traitant.md`; test `subcontract/LawPaperTest`)
V157 sub_invoices_once (T174, D282: `hydra_sub_works`, `hydra_sub_lefts`: the account of a contract calculated once for all its invoices; back `cash/circuit/WorkProof`, `process/run/StepProof`)
V158 advance_repaid (T167, D283: `sub_contract.advance_way`, `advance_share`, `advance_fixed`, `sub_attachment.opening_advance`, `sub_advance_word`, `hydra_sub_advance`; back `subcontract/AdvanceService`, `/api/subcontracts/{id}/advance`; front `features/subcontract/advance.component.ts`)
V159 lent_to_the_subcontractor (T168, D284: `site_day_line.lent_contract_id`, `sub_charge` source LENT, views `sub_lent`, `sub_lent_open`; back `subcontract/ChargeService`, `POST /api/subcontracts/{id}/charges/ready`)
V160 true_delivery (T143, D285: `bon_livraison_line.on_paper`, `refused`; `bon_livraison_share`; `bon_livraison.signer`, `confirmed_at`, `claimed_at`; `stock_location` HOLDER; `item_family.to_count`; right `STOCK_CONFIRM`; back `purchase/delivery`, front `features/stock/delivery`)
V161 in_his_hands (T144, D286: `holder_act`; views `sub_hands`, `sub_handed`; `hydra_handed_qty`; `stock_balance_org` without holders; back `stock/holder`, `subcontract/ContractHandsController`; front `features/stock/holder`, `contract-hands`; test `HolderAccountTest`)
V162 his_answer (T169, D287: `sub_statement_answer`, `sub_dispute`; `hydra_sub_due`, `hydra_sub_left` starts from it; back `StatementAnswers`; front `statement-answer`; test `StatementAnswerTest`)
V163 month_compare (T160, D288: `month_compare`; back `period/MonthCompare`; front `periods/month-compare`; test `MonthCompareTest`)
V164 machines (T171, D290: `machine_breakdown`, `machine_paper`, role `MECHANIC`, `MACHINE_READ`, `MACHINE_REPAIR`; back `machine/`; front `features/machine/`; routes `/engins`, `/engins/:id`; test `MachineTest`)
V165 the view `stock_balance_org` reads with the rights of the person again (a view written again with `create or replace` must repeat `with (security_invoker = true)`; test `TenantIsolationTest`)
V166 site_message (T176, D293: `voice_setting`, `site_message`, `site_message_part`, `site_message_link`, view `site_message_now`, `hydra_listens`, `hydra_message_turn`, `hydra_sees_message`, right `VOICE_LISTEN`; back `voice/`, `/api/voices`; front `features/voice/`, `/a-ecouter`, `core/shared-files.ts`, `public/share-worker.js`, `public/manifest.webmanifest`; spec `docs/modules/field/a-ecouter.md`; test `voice/SiteMessageTest`)
T158 quantities (D291, no migration: back `article/QuantitiesQuery`, `article/QuantityGaps`, `subcontract/DueQuantities`, `GET /api/projects/{id}/quantities`; front `projects/quantities.component`, `article-gaps.component`, tab `?onglet=quantites`; test `QuantitiesTest`)
T159 dossier (D292, no migration: back `dossier/` (`DossierLinks`, `DossierQuery`, `DossierPdf`, `MonthToSee`), `/api/dossiers`; front `features/dossier/`, `/dossier/:kind/:id`, `/a-regarder`, button `shared/chain/dossier-link.component`; test `DossierTest`)
T131 (no migration): page of one signalement in `features/tickets/{ticket-detail,ticket-photos,ticket-resolve}.component.ts`, page of one delivery `features/stock/bl-detail.component.ts`; `AskService` `min`, `written`.
T203 (no migration): list « Signalements » `features/tickets/{tickets.component,ticket-list}.ts`, server `ticket/{TicketFilter,TicketExport}`.
V167 speed (T187, D296: no table; the questions of rights `hydra_sees_…`, `hydra_…_turn` keep their plan, `hydra_request_turns` and `hydra_message_turns` answer for a whole chantier; tests `security/SpeedTest`, `cash/MovementPagesTest`, data `test/resources/speed/big-company.sql`; front `app.pages.ts`, `core/theme-parts.ts`, `shared/ui/corner.component.ts`, `features/cash/operation-list.ts`, `tools/preload.mjs`; check `tools/speed/`; spec `docs/modules/platform/vitesse.md`).
V168 fast listener (T185, D297: `site_message.given_by/given_at/given_word`, a name together with a subcontractor, `hydra_speaker`, `voice_phone` outside the history, `voice_setting.again_days`; back `voice/VoiceHelp`, `VoiceDesk.give`, `need/SiteRequestAnswers.twins`; front `features/voice/voice-queue.ts`; test `voice/FastListenerTest`)
V169 « Dire » from the phone (T183, D298: `site_message_phone`, `site_message_part.phone_entry_id`; back `voice/VoicePhone`, `VoiceMine`, `mobile/MobileIntake`, `MobileFiles`, `MobileMine`, `MobileStart`; front `voice-panel`, `voice-queue`; app `hydra_v0`: `features/say/`, `core/capture/shared_sound.dart`, `ShareReceiver.kt`; `docs/modules/field/dire-telephone.md`)
V170 the view `cost_part` without a join to the chantier (T183: 35 seconds → 0,05 in a database with hundreds of companies; `docs/modules/platform/vitesse.md` VI-6).
V171 « Prévenu tout de suite » (T184, D299: `push_device`, `notice_setting.push_*`, `notice_sent.item`, `hydra_push_free`; back `notice/push/`, `process/WaitingFor` (T339, D353: every step, « C'est à vous », « Votre demande a une réponse », `TurnNoticeTest`); front `core/push-start.ts`, `core/push-device.ts`, `features/account/push-choice`, `features/entreprise/push-settings`, `public/share-worker.js`; `docs/modules/platform/prevenu.md`)
V172 sounds in files (T186, D300: `site_message_part.storage_key/size_bytes/hidden_*/erased_*/playable`, trigger `hydra_sound_guard`, `sound_heard`, `voice_setting.erase_months/erase_from`, `hydra_old_sounds`; back `answer/SoundStore`, `voice/VoicePrivate`, `SoundJob`, `SoundClock`; front `features/voice/voice-private`, `voice-heard`, `voice-keep`; `deploy/real/hydra` compares the sounds; `docs/modules/field/sons-gardes.md`)
V173 the facts of a subcontract (T177, D301: `sub_contract_fact` guarded by `hydra_sub_fact_guard`, `sub_day_added`, `sub_contract_check.start_order_on`, `sub_amendment.document_id`, `sub_charge` source `LATE`; back `subcontract/FactService`, `FactController`, `ContractFacts`, `ContractClock`, `ContractDays`, `SubDues` = the only calculation of his day of payment, `ContractAsks`; front `features/subcontract/contract-facts.component.ts`, `fact-row`, `contract-days`, `facts.api.ts`).
V174 the clock of material (T178, D302: `sub_day_added.request_id` and `idle_people`; back `subcontract/MaterialClock` = the only calculation of « who waits for whom », `WaitService`, `WaitController`; `clock` on each request; front `features/subcontract/material-waits.component.ts`, `waits.api.ts`).
V175 the trial kit (T189, D303: `trouble`, `trial_setting`, function `hydra_next_work_day`; back `trial/` = `TrialQuery` (measures of one chantier, never by person), `TroubleService`, `SupportText`; front `features/trial/`: `/essai`, `/soucis`, `/fiches-de-role`, `/fiche-de-role/:role`, « Un souci sur cette page ? » in the shell; pictures `public/fiches/`)
V176 voice first (T197, D304: `answer_voice.erased_at`, function `hydra_old_answers`: which voices of refusals, requests and soucis the delay may delete; `site_message_part.move_tries`, `move_next`, `stuck_at`, `voice_setting.stuck_seen_at`: a sound that cannot move to a file; `TrialQuery.Doors`)
V177 remind by letter (T191, D307: `let_letter.about_kind`, `about_id`, `lang`, `sent_on`, `sent_by`, `let_model.subject_ar`, `body_ar`, `let_setting.remind_days`, `silent_days`, `remind_lang`; back `letter/Remind*`, `/api/reminders`, `market/LateBills`,
`subcontract/LateWorks`; front `features/letter/remind.component.ts`; `docs/modules/letter/relancer.md`; tests `RemindTest`, `RemindRulesTest`, story `191`);
V178 contract models (T179, D308: `sub_model`, `sub_model_version`, `sub_contract_text`, `sub_text_setting`; back `subcontract/ContractModels`, `ContractTextService`, `ContractPlaces`, `ContractPdf`,
`StartingTexts`, `common/TextFill`, `common/AmountInArabic`, `/api/contract-models`, `/api/subcontracts/{id}/text`; front `contract-text.component.ts`, `contract-models.component.ts`; `docs/modules/subcontract/modele-de-contrat.md`;
tests `ContractTextTest`, `ContractPlacesTest`, `AmountInArabicTest`, story `179-contract-models.mjs`)
V179 given against laid, and the fuel (T41, D309: `fuel_word`, `item_family.tolerance_pct`, `item_family.fuel`, `site_resource.litres_per_hour`; back `stock/holder/HandsWorks`, `machine/FuelQuery`, `FuelService`,
`/api/machines/fuel`, `/api/machines/{id}/burns`, control `FUEL_GAP`; front `machine/fuel*.ts`, page `/engins/gasoil`; `docs/modules/stock/donne-et-pose.md`; tests `FuelTest`, `HolderAccountTest`, story `41-given-against-laid.mjs`)
No migration: margin per price (T39, D310: back `cash/dashboard/PriceMargin`, `market/SoldByArticle`, `/api/projects/{id}/margin`; front `costs/price-margin*.ts`, page `/couts/marge`;
`docs/modules/market/marge-par-prix.md`; tests `PriceMarginTest`)
V180 takeout and support (T201, D311: `data_takeout`, `support_access`, `support_view`, `app_user.is_support`; back `takeout/`, `resources/takeout/lists.txt`, `auth/support/`, `/api/company/takeout`,
V181 simple_menu (T207, D312: `company_start_mark` accepts `MENU_ALL`; `simpleMenu` in `/api/auth/me` and `/api/company-start`; front `core/modules/simple-menu.ts`, `features/start/start.component.ts`; tests `start/CompanyStartTest`, `simple-menu.spec.ts`)
V182 crew_names (T215, T216, D313: `crew_setting`, `site_worker`, `site_worker_name` without history, `site_day_worker`, `site_day_line.named`; back `field/crew/CrewNames`, `CrewSheet`; document `docs/modules/field/pointage.md` PT-5 to PT-13)
V183 crew_week (T218: `crew_week_check`; back `field/crew/CrewWeeks`, and `CrewPersons` for the month of each person; PT-14 to PT-16)
V185 site_meeting (T229, D315: `site_meeting`, `site_meeting_decision`; back `field/meeting/`, `/api/site-meetings`; front `features/field/meeting/`, page `/reunion`; document `docs/modules/field/reunion.md`; test `MeetingTest`)
V186 market_closing (T236, D316: `mkt_market.provisional_acceptance_on`, `warranty_months`; back `market/MarketClosing.java`, `/api/markets/{id}/closing`; front `features/market/closing.component.ts`, tab « Fin de chantier » of `/marches/:id`; document `docs/modules/market/fin-de-chantier.md`; test `MarketComingTest`)
V187 material_approval (T237, D317: `material_approval`; back `purchase/agreement/`, `/api/material-approvals`; front `features/stock/agreement/`, page `/stock/agrements`; control `ORDER_NOT_AGREED`; document `docs/modules/purchase/agrements.md`; test `OrderCheckTest`)
V188 dated_paper (T238, D318: `dated_paper`; back `letter/dated/`, `/api/dated-papers`; front `features/letter/dated/`, page `/papiers`; line `PAPER_ENDS` of « À faire »; document `docs/modules/letter/papiers.md`; test `DatedPaperTest`)
T230 words in Arabic (D319, no migration: front `core/arabic-words.ts`, `core/arabic.service.ts`, `shared/ui/arabic.component.ts`; switch in `features/shell/account-menu.component.ts`; document `docs/core/arabe.md`; test `core/arabic.spec.ts`)
R5 T242, T243 search everywhere (D320, no migration: back `find/`, `/api/find`; front `features/shell/page-finder.component.ts`, `core/recent-pages.ts`; document `docs/modules/platform/chercher-partout.md`; test `RecordFinderTest`)
R5 T244 what the chantier leaves at the end, forecast (D321, TB13; `ClientMargin.atEnd`; test `ForecastAtEndTest`)
R5 T145 material not laid on 31/12 (D322, no migration: back `purchase/unlaid/`, page `/stock/non-pose`; document `docs/modules/stock/non-pose.md`; test `UnlaidTest`)
R5 T246 the paper joined to agreements and dated papers (D323, V189 `material_approval.document_id`, `dated_paper.document_id`; front `hydra-paper`; test `PaperOfALineTest`)
R6 `place` (T249 to T258, D329 to D334, ROAD-6): V190 `place_setting`, `ticket_spot`, `project.lat/lng`; V191 `lin_line`, `lin_point`, `lin_seen`, `lin_measure`, list `LINE_STEP`; V192 `pce_plan`, `pce_piece`, `pce_step`; back `place/`, `/api/places`, `ticket/TicketPlaces`;
front `features/place/`, pages `/ce-soir`, `/avancement`, cards on « Accueil »; documents `docs/modules/place/`, `docs/product/ROAD-6.md`, `docs/product/SITE-TO-MONEY.md`; tests `PlaceTest`, `PlaceMathTest`, `place-words.spec.ts`
R7 `place` (T265 to T275, D335 to D340, ROAD-7): V193 `lin_special`, `lin_special_need`, `plc_problem`, `lin_seen.implied_by`/`why`, `company_list_item.nature`, `place_setting` rules, lists `JUMP_REASON`, `PROBLEM_KIND`, `SPECIAL_KIND`; back `place/` (`StepOrder`, `SpecialPlaces`, `LineAlerts`, `PlaceStory`, `SiteProblems`), `ticket/TicketProblems`, `/api/places/problems`;
front `features/place/`, `/avancement?vue=problemes`, `/ce-soir?vue=carte`; documents `docs/modules/place/suite.md`, `problemes.md`, `carte.md`, `hors-ligne.md`, `docs/product/ROAD-7.md`; tests `LineOrderTest`, `SiteProblemTest`, `map-layers.spec.ts`
R7 bis `place` (T259, T276, T277, D341 to D343): V194 `plc_problem.piece_id`, `lin_special.piece_id`, `pce_step.entry_id`, `ticket_heard`; back `place/PhonePlaces`, `place/PhoneWork`, `mobile/MobilePlacesController` (`/api/mobile/places`), `ticket/TicketVoices` (`/api/tickets/{id}/voice`, `/heard`); front `shared/ticket-voice.component.ts`; `docs/modules/place/voix-carte.md`; tests `PieceProblemTest`, `MobilePlacesTest`; examples `contract/mobile/examples/places-*.json`
R8 `proof` (T285 to T289, D344 to D347): V195 `paper_proof`, `sub_attachment.proofs_at`, `mkt_decompte.proofs_at`; back `proof/`, `place/EntryPlaces`, `dossier/` (kind BILL), `process/MyActions*` (kind PROBLEM, families, export);
front `shared/proof/`, `features/process/my-actions`; documents `docs/modules/proof/README.md`, `docs/modules/process/une-seule-boite.md`; tests `PaperProofTest`, `InboxTest`, `proof.spec.ts`, `my-actions-families.spec.ts`. 
V196 who_names_the_approver (D351: `project_role_assignee.named_by`, `stopped_at`, view `project_role_named`, `process_instance.asked_amount`, `asked_party_id`; back `process/run/Naming`, `cash/movement/ApprovalOfPayment`, `project/MemberRules`; front tab « Règles »; `docs/modules/process/README.md` §3; tests `GerantStepTest`, `CircuitChosenByHydraTest`, `ApprovalOfThisPaymentTest`)
V197 request_ordered_is_not_finished (T335: view `site_request_now` again, with `stage` and `delivered_on`; `docs/modules/field/besoin.md` BE-9; test `SiteRequestTest`), V198 close_empty_requests (T337: requests about no paper are closed with a reason; test `FewerWrongDoorsTest`). V199 folders_that_match_the_work (T303, D352: `organization.folder_edition`, `folder_edition_said_at`; `security/FolderDefaults.ALSO`, `docs/modules/document/acces-dossiers.md` AD9, AD10; test `FolderEditionTest`), V200 real_amounts (T348, D354: functions `hydra_order_amount`, `hydra_partner_above`, `company_profile.partner_transfer_limit`; back `purchase/OrderPrices`, `cash/ledger/PartnerTransfers`, `cash/movement/CashAccess.requireUse`; `docs/modules/purchase/README.md` §3, `docs/modules/cash/compte-courant.md` CC7; tests `OrderRealAmountTest`, `PartnerTransferTest`, `DraftOfMyChantierTest`, `PayTotalAheadTest`), V201 order_amount_same_unit (T348: an invoice in another unit; `hydra_order_amount` again).
V202 market_dates_and_proofs (T349, D355: the réception provisoire only on `mkt_market`, `mkt_contract_card.finished_on` removed; `mkt_service_order.no_reserve_at`; `site_test.lab_on`; control `BILL_AFTER_ACCEPTANCE`; tests `DelayTest`, `MarketTest`, `SiteTestTest`).
V203 money_given_back (T295, D357: view `money_given_back`, function `hydra_sub_given_back`; `hydra_sub_left`, `hydra_sub_advance(s)`, `cost_document`, `cost_part` again; `docs/modules/cash/argent-rendu.md`; test `MoneyGivenBackTest`)
V204 receipt_gives_its_entry_back (T293: `hydra_paper_back` and `hydra_site_entry_guard` for a RECEPTION too; back `field/EntryPapers`; PA9, PA10; test `EntryPapersTest`)
V205 delivery_above_the_order (T316, D358: table `delivery_surplus`, view `delivery_surplus_now`, functions `hydra_line_received`, `hydra_line_surplus`, `hydra_delivery_line_due`, column `bon_livraison.above_order`; `purchase_line_state`, `hydra_order_amount`, `cost_document`, `sub_handed` again; back `purchase/delivery/AboveOrder`, `SurplusDecision`; `docs/modules/purchase/livre-en-trop.md`; test `AboveOrderTest`)
V206 a_store_goes_with_its_site (T341: `stock_location.project_id` on delete cascade; a store with a movement still stops it). 
V207 cancel_a_quantity (T292: `site_entry.cancels`, a new entry of zero; view `site_work_done` without it; function `hydra_entry_cancelled`; `field/EntryCancel`; test `PaperProofTest`) · V208 one_checker_of_the_work (T315: function `hydra_work_turn(project)`, the one person who checks the work; place `WORK_CHECK` of `project_role_assignee`; screen `projects/site-checker.component`; test `WorkCheckerTest`) · V209 a_second_person_looks (T350, D361: table `bank_check`, `company_profile.cash_small_gap_total`, functions `hydra_line_checks`, `hydra_may_check_own`, `hydra_work_turn(project, author)`; `cash/count/SmallGaps`, `dossier/CircuitChanges`; tests `BankMarkTest`, `OwnEntryTest`, `SmallGapsTest`, `CircuitChangesTest`). Next migration: V210
R11 T352, T353 a subcontractor on the chantier (no migration: `subcontract/ContractSite`, `/api/subcontracts/{id}/site`, `field/OtherTeams`; document `docs/modules/subcontract/sur-le-chantier.md`; tests `ContractSiteTest`, `OtherTeamsTest`)
R11 T354, T355 his people and the machines from the phone (no migration: `mobile/MobileStart`, `MobileTeam`; `docs/modules/terrain-mobile.md`; examples `contract/mobile/examples/team-*.json`; test `MobileOtherTeamsTest`; app: hydra_v0 `feature/subcontractor-team`)
R5 T239 file of the works for the client (D324, no migration: `market/ClientFile`, `/api/markets/{id}/client-file`; document `docs/modules/market/dossier-client.md`; test `ClientFileTest`)
R5 T245 report of the month of a chantier (D325, no migration: `field/SiteMonth`, `GET /api/site-days/month`, page `/rapport/<chantier>/<mois>`; document `docs/modules/field/rapport-du-mois.md`; test `SiteMonthTest`)
R5 T247 what our suppliers really do (D326, no migration: back `purchase/supplier/`, page `/stock/fournisseurs`; document `docs/modules/purchase/fournisseurs.md`; test `SupplierTest`)
R5 T240 the price of the same work on the other chantiers (D327, no migration: `article/PriceElsewhere`, `/api/projects/{id}/articles/{articleId}/prices-elsewhere`; document `docs/modules/project/prix-ailleurs.md`; test `PriceElsewhereTest`)
R5 T248 Arabic words for problems, the week, the box and the stops (D328, front only: `core/arabic-words.ts`; document `docs/core/arabe.md`)
V184 site_week (T228, T234, T235, D314: `site_week_task`, list `WEEK_CAUSE`; back `field/plan/`, `/api/site-week`; front `features/field/week/`, page `/semaine`; document `docs/modules/field/semaine.md`; test `WeekPlanTest`)
`/api/company/support`, `/api/support/sign-in`; front `entreprise/takeout.component.ts`, `support-access.component.ts`, `features/support/`; `docs/modules/platform/partir-et-support.md`; tests `TakeoutTest`, `TakeoutListsTest`, `SupportAccessTest`)
V136 phone_sign_in (T128, D255: tables `mobile_setting`, `mobile_phone`; back `auth/phone/`, `mobile/MobileStart`, `/api/mobile/sign-in`, `/api/mobile/sign-out`, `/api/mobile/start`, `/api/phones`; second chain in `config/SecurityConfig`; front « Entreprise », « Connexion », `features/entreprise/phones.component.ts`; spec `docs/modules/user/connexion-telephone.md`),
V137 phone_entries (T129, D256: `site_entry` kind `PAPER`, `paper_kind`, `phone_id`, `files_expected`; `site_media.kind`; tables `site_problem`, `site_problem_media`; `mobile_setting` voice, Wi-Fi, reminder; back `mobile/`, `field/SiteEntryIntake`, `field/SiteEntryFiles`, `/api/mobile/entries`, `/api/mobile/media/{id}`; examples `contract/mobile/examples/`),
V138 money_request (T130, D257: tables `money_request`, `site_day_phone`; back `cash/request/`, `mobile/MobileTeam`, `mobile/MobileMoney`, `/api/cash/money-requests`, `/api/mobile/money`; front `features/cash/request/`, page `/tresorerie/demandes`; spec `docs/modules/cash/demande-argent.md`; test `mobile/MobileTeamAndMoneyTest`),
V141 phone_pictures (T140, D262: `site_resource.picture`, `name_ar`, `name_en`, `project_article.picture`; back `field/WorkPictures`, `project/article/ArticlePicture`, `tradeLooks` in `mobile/MobileStart`; front `shared/phone-picture.component.ts`, `shared/ui/picture.component.ts`, `public/pictures/`; spec `docs/modules/field/images-telephone.md`),
V142 refusal_words (T141, D263: `refuse_code` of `site_entry` and `money_request`, table `answer_voice`; back `answer/`, `/api/mobile/answers/{id}/voice`; front `shared/refusal.component.ts`, `shared/voice-recorder.component.ts`; spec `docs/modules/field/refus.md`),
V143 phone_code (T142, D264: table `phone_code`; back `auth/phone/PhoneCodes`, `common/QrSquares`, `/api/me/phone-code`, `/api/phones/codes`; front `shared/phone-code.component.ts`, `shared/ui/qr.component.ts`; spec `docs/modules/user/connexion-telephone.md` TP7 to TP10),
V116 withholding (T100 to T102, D226 to D228: `purchase_tax` kind `WITHHOLDING` with `from_amount`/`below_amount`, rule on `party`, tables `payment_withholding`, `withholding_settlement`, `withholding_certificate`, view `payment_withholding_state`;
back `withholding/` (`Withholding` = the calculation, `PaymentWithholding` writes it on a payment, `WithholdingQuery` reads debt and certificates, `/api/withholdings`), `market/ClientCertificates` (`/api/market-certificates`);
front `features/cash/withholding/` (page `/tresorerie/retenues`), `features/cash/operation/operation-withholding.component.ts`; spec `docs/modules/cash/retenue-a-la-source.md`; tests `withholding/WithholdingTest`, `market/ClientCertificateTest`).
V92 party_address (T35 S1, D170: columns `party.address`, `city`, `rne`; back `cash/PartyAddressService`, `market/InvoiceMentions`, `common/AmountInWords`;
front `features/cash/party-address-card.component.ts`; tests `market/InvoiceMentionsTest`, `market/MarketTest`).
V91 client_market (D167: tables `mkt_market`, `mkt_decompte`, `mkt_decompte_line`; rights `MARKET_*`; trigger `hydra_mkt_guard`; client market and décompte T27:
back `market/`, front `features/market/` (`/marches`); spec `docs/modules/market/spec.md`; tests `market/DecompteTest`, `market/MarketTest`; quantity checks T40 `MarketChecks`, `MarketChecksTest`, work already billed T86 `WorkDone`, `WorkDoneTest`, `MarketVersionTest`, demo `config/demo/DemoMarcheScenario`, D168).
V93 delivery_price (T37 A8, D171: columns `bon_livraison_line.unit_price`, `priced_by`, `priced_at`; « À valoriser »: back `purchase/price/`,
front `features/stock/price/` (`/stock/a-valoriser`); spec `docs/modules/purchase/a-valoriser.md`; test `purchase/price/ToPriceTest`).
V90 subcontract_pay_for (D166: column `cash_movement.for_party_id` (« Pour qui ? », frozen once validated, moved by the party merge), columns
`sub_contract.retention_release_basis`, `retention_release_ref`; T24c: back `cash/operation/OperationService` (writes it), `subcontract/ChargeService.payments`;
test `subcontract/SubcontractPayForTest`).
T37 A2 (D175, no migration): the open advance said before a payment: back `cash/batch/OpenAdvance`; spec `docs/modules/cash/avance-avant-paiement.md`;
tests `cash/batch/OpenAdvanceTest`, `cash/operation/DeliveryRefsTest`.
T37 A9 (D172, no migration): the price a supplier already gave: back `purchase/price/KnownPriceQuery`, front `features/stock/order/` (order form, order table);
spec `docs/modules/purchase/prix-fournisseur.md`; test `purchase/price/KnownPriceTest`.
« Modifier » a draft order (no migration): back `purchase/DraftOrderService`, front `features/stock/bc-form.component.ts`; spec `docs/modules/purchase/modifier-brouillon.md`; test `purchase/DraftOrderTest`.
V89 subcontract_amendment (D165: tables `sub_amendment`, `sub_amendment_line`, column `sub_contract_line.amendment_id`, index `idx_stock_move_given`;
avenant, « Remis à » on stock exits and home lines T24b: back `subcontract/AmendmentService`, `SubcontractHome`; test `subcontract/SubcontractAmendmentTest`).
V99 delivery_refs_everywhere (D182: columns `cash_batch_line.delivery_refs`, `bank_line.proposed_delivery_refs`, functions `hydra_party_by_name`, `hydra_delivery_party`; T37 A4 second part:
back `cash/batch/TicketDeliveries`, front `features/cash/bank/bank-create.component.ts`; tests `cash/batch/CashBatchTest`, `cash/bank/BankControlModesTest`).
V94 payment_delivery_refs (D173: column `cash_movement.delivery_refs`, function `hydra_bl_key`, view `facture_delivery_ref`; delivery notes on a payment T37 A4: back `cash/operation/DeliveryRefs`,
front `features/cash/voucher/deliveries.component.ts` and the money form; spec `docs/modules/cash/bon-de-livraison.md`; test `cash/operation/DeliveryRefsTest`).
V98 check_month (T38 S3, D181: table `check_month`, column `check_setting.blocks_month`; back `check/CheckMonth`, front `features/periods/month-proofs.component.ts`; test `check/CheckMonthTest`).
V95 check_decision (T38 S2: tables `check_setting`, `check_decision`; decisions, settings, `TWO_PERSONS`, `ADVANCE_CAP`; test `check/CheckTest`).
V96 voucher_replaces (T37 A6, D178: `payment_voucher.replaces_id`, `replace_reason`; amount of a payment with a bon frozen; back `cash/voucher/VoucherReplace`; spec `docs/modules/cash/bon-remplace.md`).
T38 S1 (D174, no migration): « Deux preuves »: back `check/`, front `features/check/` (`/deux-preuves`); spec `docs/modules/check/spec.md`; tests `check/CheckTest`, `check/DeliveryGroupsTest`.
V87 subcontract_account (D163: tables `sub_contract`, `sub_contract_line`, `sub_attachment`, `sub_attachment_line`, `sub_charge`; rights `SUBCONTRACT_*`;
subcontractor account T24: back `subcontract/`, front `features/subcontract/` (`/sous-traitants`); spec `docs/modules/subcontract/spec.md`; test `subcontract/SubcontractTest`).
V88 cash_batch (D164: tables `cash_batch`, `cash_batch_line`, `cash_batch_document`, setting `company_profile.cash_ticket_cap`, view `money_flow` re-created: a ticket of a relevé
is not a « to do »; relevés de caisse and open advances T25: back `cash/batch/`, front `features/cash/batch/` (`/tresorerie/releves`, `/tresorerie/avances`);
spec `docs/modules/cash/caisse-chantier.md`; test `cash/batch/CashBatchTest`).
V73 French names of the payment approval steps. V74 `hydra_holds_role(project, user, role)`: who may act on an approval step
(member of the chantier, or a role that covers the whole company).

Key behaviours to remember:
- A rule is enabled on a chantier unless `project_process_template.enabled = false` (opt-out).
- The last unconditional payment rule of a chantier can be neither disabled nor given a threshold.
- A role's substitute acts when the main person is inactive or absent (`absent_until >= today`).

Tests: `backend/src/test/java/tn/hydra/<package>/`. Test DB: `hydra_test` on
127.0.0.1:5432 (see `backend/src/test/resources/application.properties`). On a PC, and why a class may run zero tests: `docs/core/TESTS-ON-A-PC.md`. After a large merge: `docs/core/EVERYTHING-TOGETHER.md` (T198).

## Frontend — `frontend/src/app/`

| Folder | Main files | What it does |
|--------|-----------|--------------|
| `core/models/` | `project.model.ts`, `ouvrage.model.ts`, `cash.model.ts` (~560), `stock.model.ts` (~740), `process.model.ts` (~490) | TypeScript types + mappers |
| `core/services/` | one service per backend module (`project`, `cash`, `stock`, `purchase`, `process`, `document`, …) | HTTP calls |
| `core/` | `auth.service.ts`, `perm.guard.ts`, `permissions.ts`, `api.interceptor.ts` | Auth, permission constants and guards |
| `core/modules/` + `app.modules.ts` + `features/<module>/<module>.manifest.ts` | `menu.ts` (`MenuEntry`, `ModuleManifest`, `buildMenu` (old, one column), token `MODULE_MANIFESTS`), `places.ts` (`buildPlaces`: six places with tabs, `groupsOf`: three groups of « Argent », `locate`, `searchPages`) | F6 (SH-01): each module declares its menu entries and their permission; the shell builds the menu from them; `tab` says in which place and under which name. Add / remove a module = one line in `app.modules.ts` |
| `core/theme.ts` + `src/styles/` | `HydraPreset`, `_tokens.scss` (`--hy-…`), `_fonts.scss` | T18: the only place where a colour is a number; the main colour is one line, `$brand` (T49) |
| `shared/ui/` | `hydra-page`, `-button`, `-status`, `-money`, `-list-row`, `-empty`, `-error`, `-panel`, `-tabs`, `-icon`, `-next`, `-alert`, `-peek`, `-bar`, `-loading`, `-picture` (drawings of `public/pictures/`), `messages.service` (how long each message stays, T138), `icons.ts` (icons by meaning) | T18: pieces of every new screen. Seen together on `/modeles` (`features/modeles/`, development only) |
| `shared/forms/` | `hydra-field`, `-money-input`, `-pick`, `-choice`, `-file-input`, `leave.guard`, `money-text`, `hydra-number-input` + `number-text` (quantity, dot or comma), `hydra-date-input` + `date-text` (date always jj/mm/aaaa, value ISO) | T21: fields of every new form; look in `styles/_forms.scss` |
| `shared/approval/` | `decisions` (« À décider »), `decision-row`, `decision-words`; server `process/DecisionQuery`, `DecisionService`, `cash/decision/PaymentLooks` | T69: decide in the line, on the home page and « Mes actions » |
| `shared/chain/`, `shared/ui/chain` | `record-chain`, `chain-words`; server `cash/chain/ChainQuery` | T71: order → delivery → invoice → visa → payment → bank |
| `shared/list/` | `list-query.ts` (URL ⇄ query, FB-05), `filter-bar.component.ts` (`hydra-filter-bar`: search, promoted filters with count per status, chips, « Tout effacer », saved views in the browser, total, « Exporter Excel »), `grid.component.ts` (`hydra-grid`: server sort and pages, empty / loading shape / error, « Effacer les filtres », `totals` footer of the filtered rows given by the server, `selectable` with « Sélection : n lignes » sum) | F6 shared « Liste » page. First user: `features/stock/bc-list` |
| `features/projects/` | `sites.component` (T73: the list, `GET /api/sites`), `site-form.component` (creation and change, in steps), `site-page.component` (T72: title and tabs; one file per tab: `site-folders`, `site-team` + `member-panel`, `site-processes`, `site-cash`; first tab `cash/dashboard/site`), `ouvrages-tab.component`, `bordereau-tab.component` (~390: Excel import + preview, Ouvrage column: dropdown + "Affecter à…" while DRAFT, read-only name otherwise), `project-rules-tab.component` (~415: rôles + remplaçants + absences, règles actives, en attente), `project-role-assignees` (read-only), `folder-access-dialog` | Chantiers |
| `features/cash/` | `operation/` (T21, the one money form: page, panel « Payer la facture », state, options; `draft-post`: « Valider » or why not, T126), `movement-detail`, `party-detail` (paid and received, T126), `pot-list` (the one page of balances: total, `waiting-payments`, `period-export`, T223), pots, parties (`party/parties (T75), party/party-create`: duplicate warning on create, `party-merge-dialog`: « Doublons probables », owner), V1.1 `pot-ledger-panel` (Écrit · non réel · Réel · En transit, holder), `bank-pot-dialog`, V1.2 `bank/` (`bank-import-dialog`, `bank-account-card`, `bank-lines` = /tresorerie/a-expliquer) | Trésorerie |
| `features/field/meeting/` | `/reunion` (T229): `meeting` (page), `decisions`, `decide` | Terrain |
| `features/field/week/` | `/semaine` (T228): `week` (page), `week-task` (panel), `today-card` (« Prévu aujourd'hui » on Accueil) | Terrain |
| `features/field/crew/` | `/pointage` (T214): `crew-month` (page, list of days on a phone), `crew-grid` (trades × days); back `field/crew/`. `crew-names`: panel « Nos gens »; `crew-people`: the names in the sheet of the day (T215, T216); `crew-persons`, `crew-weeks`: the month of each person, the week that is checked (T217, T218). `/api/crew/yesterday`: the card « Hier sur vos chantiers » of Accueil (`home/yesterday-card`, T219) |
| `features/controle/` | `controle-layout` (tabs), `lines-table` (~210, columns Article / Pièce), `controle-articles` (« Regroupement des articles », `/controle/articles-regroupement`, CTL_JUSTIFY), `controle-synthese` (~370, « Synthèse », `/controle/synthese?g=&p=&tab=`: cards per account by source, « Dépenses par famille » tree, comparison with the Excel recap; partners read from the imported accounts in `controle-groups.ts`), import, comptes, projets, sous-traitants, justificatifs; behaviour reference in `docs/controle/prototype.html` | Contrôle de trésorerie — archive of the company's cash Excel |
| `features/stock/` | `move-form` (~420), `stock-list` (« En stock »), `stock-moves` (« Mouvements »), both on `list/stock-list.api` (T209, back `stock/list/StockListQuery`, `/api/stock/lists/**`), BC / BL / facture list-form-detail, `match-overview`, `invoice/` (form, lines, comparison, rule) | Stock and achats |
| `features/periods/` | F8 `periods.component` (« Clôtures », `/clotures`: 12 months, company or chantier, Clôturer / Rouvrir with reason), V1.6 `month-review.component` (`/clotures/:month`) | Month closing |
| `features/process/` | `process-builder` (~360: 4-screen rule builder Quoi/Quand/Qui/Aperçu), `process-hub` ("Modèles prêts"), `my-actions` (F7 « Mes actions », `/mes-actions`, the bell opens it), `blockers` + `blocked-items` + `blockers-words` (T60 « Qui bloque quoi », `/qui-bloque`, gérant only), `approval-desk`, `process-timeline`. No page starts a circuit by hand (T337): each paper starts its own | Rules and approvals |
| `features/home/` | `home.component`, `home-lines` (line → words, icon, page), `home-acts` (`homeTiles`: four big buttons by right and what is under them, T138; « Bon de caisse » T67), `money-card`, `tickets-card` (T56), `shortcuts`, `home.api` | « À faire aujourd'hui » (T19) |
| `features/events/` | `events.component` | "Journal des événements" (owner only, `/evenements`) |
| `features/shell/` | `shell.component`, `side-nav` (narrow or open, T67), `bottom-bar` (phone), `page-finder` (« Ctrl K »), `account-menu` | Frame of every page: places, tabs of the place, search, account |
| `features/login/` | `login.component` | Sign-in page |
| `shared/` | `hydra-design.ts`, `chantier-visual.ts`, `document-file-actions.component.ts`, `empty-state.component.ts`, `history/history.component.ts` (`hydra-history`, T83: « Historique » at the bottom of every page) | Design system and shared components |
| root | `app.routes.ts`, `app.config.ts` | Routes and providers |

## Docs — `docs/`
- `modules/README.md` — **one folder per module**: start page of each module (code, tables, rules, next step)
- `rules/README.md` — **which rules apply** to backend, database, frontend, design, performance
- `archive/` — old reports, research and handoff notes: history, never instructions
- `AI-RULES.md` — rules for every change
- `product/MOBILE-APP.md` — the phone app for every role: icon + word, no typing, never block, never lose, resumable sync, phone vs web split, contract-first build; steps M1–M7
- `modules/terrain-mobile.md` — **§0: what the server must offer to the phone app (SV1 to SV10)**; the plan and the rules of the app itself are in the repository `hydra_v0` (`AGENTS.md`, `docs/`). Older text: plan to connect the Flutter site app hydra_v0 to the backend (mobile login, append-only site entries, change feed) and remove Supabase; steps S0–S8
- `MAP.md` — this file (update it when a module or big file is added)
- `BORDEREAU-ANALYSIS.md` — bordereau structure and import rules
- `SECURITY.md` — what is protected and the owner's security checklist
- `AUDIT-2026-12.md` — technical audit of backend, database, Angular and mobile (13/12/2026): problems P0–P3 and fix order A0–A7
- `core/DB-ROLES.md` — app role `hydra_app` vs owner (Flyway/system), SQL for the owner, system JdbcTemplate allow-list

- `backend/docs/users.md` — user accounts: password policy, statuses, endpoints
- `DEMO.md` — how to switch on the « HYDRA Démo » company + scenario pack
- `TEST-CONTROLE.md` — manual test script for the Contrôle de trésorerie module
- `controle/PLAN-V2.md` — Contrôle v2 plan: business rules, screens, phases
- `controle/NOMS-PRIVES.md` — the private file of real names the Excel import needs, never in the repo (D235)
- `controle/prototype.html`, `controle/sample.json` — Contrôle UI prototype and FAKE import sample
- `modules/check/spec.md` — controls engine « Deux preuves » (T38, D174): spec only, no code yet
- `core/PLAN-CORE.md` — HYDRA core plan: invariants, soft controls, layers, wave 1/2 steps
- `core/UX-RULES.md` — UX rules for every screen (icons + words, grids, side panel, alerts)
- `modules/sales/spec.md` — invoices issued and avoirs (T35, D170): S1 built (V92); the invoice itself waits for the accountant (`52` K-07 to K-14)
- `core/FIELD-LESSONS.md` — lessons from real records, invented names: A cash and subcontractors, B invoices issued, C public tenders (bordereau in Word); each linked to its task
- `core/ROLES-ROUTINES.md` — what each role does daily to yearly (finance + technical roles); drives the home page « Mes actions »
- `core/FRONT-V2.md` — plan of the new front: menu in 6 places, look, Angular architecture, performance, order of the steps (D151)
- `core/DESIGN-PLAN.md` — **design plan** (T172, approved D266; wins over the other design documents): five levels, 56 menu pages become 32, rules DP-01 to DP-32 with their check, words, what is configurable, order; model `core/maquette/plan-design.html`
- `core/MONEY-PLAN.md` — **money plan** (T173, approved D267): five books, one door for papers, one list of what is due, the part of each role; model `core/maquette/plan-argent.html`
- `docs/product/ROAD.md`: the twenty steps to real use (T153, D269): order, two lanes, what finished means, how any AI continues.
- `docs/product/ROAD-2.md`: the review by every expert and steps 21 to 40, from « built » to « used » (T196); its §8 is the prompt for an account.
- **`docs/product/ROAD-11.md`: the order of work since 28/12/2026** (thirty steps, T231 after step 22; what is missing for the people of a subcontractor; ideas for later). `ROAD-10.md`: detail of its steps 11 to 20, now inside it.
- `docs/product/ROAD-9.md`: detail of its tasks, their decisions and the gate (repair, then one real month): waves, lanes, gate, D348 to D350. From five reviews: `docs/product/SECOND-OPINION-2026-12-27.md`, `docs/product/REVIEW-DAILY-WORK-2026-12-27.md`, `docs/product/ERP-COMPARISON-2026-12-27.md`, `docs/modules/project/REVUE-2026-12-27.md`; tests `DocumentOfTheChantierTest`, `OneTruckOnceTest`, `PaymentStaysAPaymentTest`.
- `docs/product/voice-and-contracts-2026-12/README.md`: what the real papers teach on the voice, the material and the contracts (T175, study, not approved): « À écouter », facts of a contract, clock of material, models.
- `docs/modules/subcontract/argent-du-sous-traitant.md`: all the money of a subcontractor, workers, machines, requests that climb, company sizes, the law (T161, study).
- `core/CHECKS.md` — which checks GitHub runs, when, and what to do when `main` is red
- `modules/purchase/devis.md` — supplier quotes, comparison, draft order (T134): step 1 built (T135)
- `modules/stock/catalogue.md` — materials, characteristics, our code, names of the suppliers (T136): step C1 built
- `core/EXCEL-PROBLEMS.md` — the mistakes of a company that lives in Excel, played on HYDRA: stopped, said, and six gaps (`ExcelProblemsTest`)
- `core/FULL-STORY.md` — one chantier played by every role, from the bordereau to the client's money: `FullStoryTest`, the figures that must be equal
- `core/SCREEN-TESTS.md` — the robot that opens every page of the menu on GitHub (Playwright, job `screens`), and where its pictures are
- `product/SCENARIOS-2.md` — every scenario of ROAD-2 played in the real application; programs in `frontend/e2e/stories/` (`lib.mjs` makes the invented company)
- `product/TRY-BY-HAND.md` — for the owner: what only a person can prove, in order (T202)
- `product/INVENTED-MONTH.md` — one company, two chantiers, 30 days, 38 mistakes, beside an invented Excel (T199): `e2e/stories/199-invented-month.mjs`, `clock.sh` moves the hour of the server, `month/compare.py` compares with `analyse.py`
- `product/design-study-2026-12/FAULTS-SEEN.md` — design faults seen while playing, one line each, corrected later
- `core/FRONT-COMPONENTS.md` — every shared component, the single money form, filters and default view per role
- `core/ACCESS-MATRIX.md` — who sees what (menu, pages, data, folders), session rules, the test that proves it
- `product/design-study-2026-12/` — design study (README = start): each component, each role in taps, every page with its type, where each fact is typed once. Proposals, not approved. `5-FOUNDATION.md`: messages, details on hover, warning lights by role (T107)
- `core/maquette/README.md` — **list of every model to press** (what it shows, its date, approved or not). New: `carte-modules.html` how everything connects, `guide-de-style.html` one look (T107), `circuits.html` rules of each company (T106), `face-a-face/` our screens beside other software
- `core/maquette/v2.html` — clickable mock-up of the new front, per role (invented data)
- `core/maquette/etude-2026-12.html` — clickable model of the design study: approval in the line, list with panel, narrow menu, site manager's phone (invented data)
- `core/maquette/argent.html` — clickable mock-up of the money tree, dashboards and bank state (`plan-metier/50`, invented data)
- `modules/cash/QUI-FAIT-FOI.md` — money: one source per question, invariants and their tests, gaps before the trial month
- `core/DESIGN-RULES.md` — two faces: Mode Terrain (giant buttons, photo + voice, traffic-light status, offline; from the hydra_v0 Flutter prototype) and Mode Bureau; reserved status colours, pictograms, touch sizes
- `core/VIEWS-RULES.md` — list views (Tableau, Cartes, Kanban, Calendrier, Planning, Carte, Synthèse) and Excel export/template/import rules
- `core/ARCHITECTURE-PLAN.md` — performance + structure plan (backend, frontend, database), chore steps
- `plan-metier/` — business plan before code (00-INDEX first): modules M01–M24, money core (15, 16), consolidated order (17), requirements (18–20), expert review (21), engineering rules (22), failures and dangers (23), modules and document archive (24), all pages (25), lessons from a real project file (26), flexible strategies per company (27), questions for owners (28), site app offline and map memory, review of ChatGPT talks (29), notifications (30), cash, corrections, never delete and no-blame error register (31), second real dossier and document chain with FR/AR/EN questions (32), third real dossier and the first core to build K1–K5 (33)
- `.claude/skills/hydra-code/SKILL.md` — the coding workflow every coding task follows; `.github/pull_request_template.md` — PR checklist with rule IDs
- `product/VISION.md` — who HYDRA is for, product principles, project lifecycle A to Z → modules
- `product/ROLES-AND-ACCESS.md` — permission model, default roles, packs for small offices, testing roles
- `product/ADOPTION.md` — why people use it or go back to WhatsApp/Excel; money hook, proof shield, zero typing, onboarding
- `product/SUBCONTRACT-MODEL.md` — sous-traitance: own private workspace + shared contract, responsibility matrix per contract (paie, pointage, matériaux, stock, matériel) with presets, data classes and grants, relevé de compte, Tunisian legal points to verify
- `product/PROGRESS-AND-METRE.md` — automatic progress along a tracé (PK, steps in sequence, GPS photos), three quantities (estimée / déclarée / validée), automatic checks, hybrid validation (auto / human / double / contradictoire), attachement + décompte from validated quantities
- `product/PROJECT-MAP.md` — « Carte du projet »: layers, time slider history, « fiche du lieu », per-role layers, as-built export, PostGIS
- `product/roles/` — one file per role (README = index): problems, services, home screen, clicks, time gained, modules needed
- `product/MODULE-SPEC-TEMPLATE.md` — spec every new module fills before code (`docs/modules/<module>/spec.md`)
- `modules/line/` — « Tracés », **specification only** (T84): the place of the work, and how phone, article, attachement, décompte and forecast work together
- `modules/stock/suivi-materiel.md` — where the material is and who answers for it: deliveries to subcontractors, loans, returns (T143 built, the rest is a plan); `suivi-ecrans.md` screens and shared pieces needed; `suivi-scenarios.md` 26 scenarios and the law
- `product/planning-2026-12-22/` — planning of 22/12/2026 (README = start; 13 = ideas of the first conversation): opinion on the founder review with data per role, steps to one real site, hosting in Tunisia (D185), comparison with construction software and drag-and-drop rules, ideas from videos and courses, spec of « Qui bloque quoi » (T60), review role by role with the ten best and ten worst ideas (7), the owner's vision reviewed (8), roadmap base → money → map with gates and who does what (9), how the parts work together and the corrected order (10), what a real site file teaches and the plan from today to the map (11). Proposals, not a work order **State of 23/12/2026, evening, for every account: document 12**

## Real server — `deploy/real/` (T54, guide `docs/REAL-SERVER.md`)
- `hydra` — the one command: setup, update, backup, proof, restore, watch, status; `compose.yml` the three containers; `web/` screens and HTTPS; `db/` the application's role; `systemd/` the timers; `hydra.env.example` the settings
- `test/prove-restore.sh` — the proof with invented data, run by `.github/workflows/real-server.yml`

## Tools — `tools/size/`, `tools/colors/`, `tools/impact/`
- `guards/guards.py` — guards of « easy to change » run by GitHub (T47): no new link between two modules in both directions, no new controller with SQL, fewer PrimeNG pieces and fixed sizes in `features/`
- `size/size.py` — file-size guard run by GitHub (T13): no file passes 800 lines, a bigger one never grows; `size/test_size.py` its tests
- `colors/colors.py` — colour guard run by GitHub (T18, FV-06): the number of colours written in `features/` may only go down; `colors/test_colors.py` its tests
- `checks/checks.py` — which GitHub checks a change needs (`docs/core/CHECKS.md`)
- `impact/impact.py` — who reads and writes each table (`IMPACT-MAP.md`)

## Tools — `tools/controle/`
- `convert.py` — converts the company's cash Excel to the import JSON (line ids = sha1 of sheet|date|e|d|designation)
- `analyse.py` — reference for Contrôle business rules; the app must give the same numbers
- `compare.py` — compares convert.py's JSON with the Java reader's (`ControleExcelDumpTest`, local only, skipped in CI)
- `README.md` — how to run the scripts and the Java/Python comparison

## Never read
`frontend/node_modules`, `frontend/dist`, `frontend/.angular`, `backend/target`,
`backend/data`, `upload/`, `download/`, `scripts/`, `tool-results/`, PDFs,
`package-lock.json`, `docs/archive/` (history only).
