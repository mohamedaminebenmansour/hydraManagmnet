# HYDRA — architecture and performance plan

> **18/12/2026 (D149)**: the folders `api / application / domain / infra` described here are **not used**. Layout to follow: BE-02 in
> `docs/plan-metier/22-REGLES-INGENIERIE.md` (model: `cash/bank/`). The rest stays valid as background.

Status: analysis, 2026-12-11. No code changed yet. Every step below is its own
`chore/...` branch, done before new business logic (fits PLAN-CORE "make the system
true, secure and flexible before building money modules").

---

## 1. What the code looks like today (measured)

| Area | Fact | Verdict |
|------|------|---------|
| Backend size | 181 Java files, ~31,700 lines, 20 packages, one package per business module | Good base: already a **modular monolith** |
| Largest files | `ProcessService` **3,287** lines (109 methods, ~35 inner records, 107 SQL blocks) · `CashService` 2,036 · `StockService` 1,134 · `TicketService` 1,065 · `BordereauImportService` 1,045 | Too big. See §3 |
| Data access | 53 classes use `JdbcTemplate` (SQL strings inside services), 17 JPA repositories, 18 entities | Two styles mixed; SQL sits in the service layer |
| Package layout | `document`, `purchase`, `stock` have `domain/ repository/ service/`; `process`, `cash`, `ticket`, `project`… are flat | Inconsistent |
| Transactions | 156 `@Transactional`, only **1** `readOnly = true` | Reads hold write transactions |
| DB pool | `hikari.maximum-pool-size=5` | **Main bottleneck for 1,000 users** |
| Caching | 0 `@Cacheable` | Permissions, roles, org settings re-read from DB |
| Tenant | `TenantAwareDataSource` runs `set_config` on every connection borrow + reset on return (2 extra round trips) | Correct, but see §5.4 (PgBouncer) |
| Sessions | Spring Session JDBC (DB read on every request) | OK for many nodes; add cost per request |
| In-memory state | `ForgotPasswordRateLimiter` uses a `ConcurrentHashMap` | Breaks when you run 2+ servers |
| Files | `LocalFileStorage` default | Breaks when you run 2+ servers → S3 in prod |
| Excel | `new XSSFWorkbook` / `WorkbookFactory.create(bytes)` load the whole file in memory | A 20 MB .xlsx can take 0.5–1 GB heap. 3 imports at once = OutOfMemory |
| Lists | 96 `order by` queries without `limit`; only ~6 frontend services send `page/size` | Lists grow with data → slow pages |
| Frontend | 131 TS files, 83 standalone components, 67 lazy routes, signals used, `@for track` everywhere | Good modern base |
| Frontend gaps | 0 `OnPush`, 316 `.subscribe(` but 1 file uses `takeUntilDestroyed`, 71 inline templates, models up to 740 lines, form components up to 875 lines | Memory leaks + slow change detection + big files |
| Database | 58 migrations, 62 tables, 124 indexes, RLS enabled on 25 tables (policies come in core 1b), UUID keys, no partitioning | Healthy; needs index review + growth plan |

**Short answer to your question about big files:** yes, you are right. A 3,000-line
service is bad practice. Not because of the number itself, but because one file has
many reasons to change (templates, runtime, desk, tasks, assignees…). Two people (or
Claude and GLM) editing it at the same time get conflicts, and a small fix can break an
unrelated feature. Target: **a class does one job, ~300–400 lines max** (soft rule).

---

## 2. Can it handle 1,000 people at the same time?

1,000 connected office/site users ≠ 1,000 requests per second. An ERP user clicks
about once every 10–30 s → **~30–100 requests/s at peak**. One Spring Boot server
can do that easily **if** each request is short (< 50 ms DB time). Today it cannot,
because:

1. **Pool of 5 connections**: with 100 req/s and 50 ms each you need ~5 connections
   *on average*; any spike (Excel import, slow list) blocks everyone else.
2. **Unbounded lists**: a list that returns 20,000 rows takes seconds and a connection.
3. **Excel imports in memory** on the request thread.
4. **No cache** for data that almost never changes (permissions, roles, settings).
5. **One server only**: local files + in-memory rate limiter stop you from adding a second.

Target architecture for 1,000+ users:

```
           Browser (Angular, static files on CDN / nginx, gzip/brotli)
                         │ HTTPS
                  Load balancer (nginx / Traefik)
               ┌─────────┴─────────┐
        HYDRA API #1          HYDRA API #2        ← stateless, same jar
        (virtual threads)     (virtual threads)
               └────────┬──────────┘
          ┌─────────────┼──────────────┬───────────────┐
     PostgreSQL     S3 / MinIO      Redis (optional)   Job worker
     (primary,      (documents)     (sessions, cache,  (Excel import,
      pool 20/node)                  rate limit)        mails, exports)
```

Two API nodes = high availability + 2× capacity. Do not split into microservices:
for this size a **modular monolith** is faster, cheaper and easier to change.

---

## 3. Backend plan — structure and design patterns

### 3.1 One layout for every module (vertical slices)

```
tn/hydra/<module>/
  api/            Controller(s) + request/response DTO records       (HTTP only)
  application/    one class per use case group (commands + queries)  (transactions)
  domain/         entities, enums, rules in pure Java (no Spring)     (business rules)
  infra/          repositories / JDBC DAOs, SQL, external adapters    (SQL lives here only)
  <Module>Api.java  public interface other modules may call          (the module's "door")
```

Rules:
- A controller never touches `JdbcTemplate` (today: `AuthController`,
  `PasswordResetController`, `HealthController` do).
- A service never builds SQL strings: SQL goes to `infra/*Dao` or a JPA repository.
- Module A calls module B only through `BApi` or a domain event — never B's DAO.
  Add an **ArchUnit** test that fails the build when this is broken
  (or Spring Modulith's `ApplicationModules.verify()`).

### 3.2 Splitting the big files (example: `ProcessService`, 3,287 lines)

| New class | Takes from ProcessService |
|-----------|---------------------------|
| `process/api/dto/*` | the ~35 inner records (`StepView`, `DeskStepView`, `MyTaskSummary`…) |
| `process/application/ProcessTemplateService` | create/update templates & steps, list templates |
| `process/application/ProcessRuntimeService` | `start`, `startByTemplateId`, `completeStep`, `rejectStep`, `cancelInstance` |
| `process/application/ApprovalDeskQuery` | `getApprovalDesk`, `getTimeline` (read-only) |
| `process/application/MyTasksQuery` | `listMyTasks`, `listProcessesByProject` (read-only) |
| `process/application/RoleAssigneeService` | role assignees, substitutes, absences |
| `process/infra/ProcessInstanceDao`, `ProcessTemplateDao` | all SQL |
| `process/domain/StepCompletionPolicy` | ANY/ALL rule, due days — pure Java, unit-tested |

How to do it **without breaking anything** (Facade + Strangler pattern):
1. Move the records to `dto/` (pure move, compile, tests green).
2. Create the new class, move methods one group at a time; `ProcessService` keeps the
   same public methods and just delegates (**Facade**). Controllers and tests don't change.
3. When nothing calls the facade any more, delete it.
4. One branch per file: `chore/split-process-service`, `chore/split-cash-service`, …

Same recipe for `CashService` → `CashPotService`, `CashMovementService`,
`CashMovementQuery`, `CashReportQuery`; `StockService`, `TicketService`,
`BordereauImportService` (→ `BordereauExcelParser` + `OuvrageSuggester` +
`BordereauImportService` orchestration).

### 3.3 Design patterns that fit HYDRA (and where)

| Pattern | Where | Why |
|---------|-------|-----|
| **Facade** | `PaymentFacade` (exists), split services above | Stable entry point while the inside changes |
| **Strategy** | `FileStorage` (Local/S3, exists), `MailService` (exists); next: per-document-type handlers (BC/BL/facture/avoir…) in L3, soft-control modes OFF/INFO/WARN/BLOCK | Add a type = add a class, no `if/else` chain |
| **Chain of responsibility / Specification** | `RuleMatcher`, soft controls (each control a `ControlCheck` bean, run in order) | Add a control without touching existing ones |
| **State machine** | `TicketWorkflow` (exists); generalize for process steps, BC/BL/facture status | Allowed transitions in one table, tested once |
| **Domain events + Observer** | `DomainEventService` (exists, nothing consumes yet) → `@TransactionalEventListener(AFTER_COMMIT)` for notifications, inbox, mails | Modules don't call each other directly |
| **Transactional outbox** | `domain_event` table already = outbox; a worker reads unprocessed rows | Reliable async work (mails, notifications) |
| **Template method** | Excel importers (bordereau, contrôle, future ones): `read → validate → preview → persist` | Same import UX for every module |
| **Command / Query split (light CQRS)** | `*Service` for writes, `*Query` for reads (`readOnly = true`, DTO projections) | Reads become fast and cacheable |
| **Repository / DAO** | `infra/` | SQL in one place, easy to optimize |
| **Builder** | complex DTOs and test data | Readable tests |

### 3.4 Performance work on the backend

1. **Connection pool**: `maximum-pool-size=20` per node (Postgres default
   `max_connections=100` → 2 nodes × 20 + Flyway/system + admin is fine).
   Add `connection-timeout=5000`, `leak-detection-threshold=20000`.
2. **Virtual threads** (Java 21): `spring.threads.virtual.enabled=true`. Tomcat stops
   being the limit; the pool becomes the only gate (that's what we want).
3. **`@Transactional(readOnly = true)`** on every query method (1 today).
4. **Pagination everywhere**: every list endpoint takes `page,size,sort,filters`
   and returns `{items, total}` (CLAUDE.md already requires this for Contrôle).
   Max `size=200`. Export Excel = separate streaming endpoint.
5. **No query in a loop** (seen in `ProcessService` ~lines 987, 1685, 2400, 2570):
   load once with `where id = any(?)`, then map in Java.
6. **Cache** (Caffeine, then Redis if 2+ nodes): permissions per user, role list,
   company profile, settings/controls, ouvrage types. Evict on change. TTL 5 min.
7. **Excel import as a job**: upload → store file → `import_job` row → worker parses
   (POI streaming SAX reader for .xlsx) → UI polls status. Limit to 2 imports at a
   time (semaphore). Keeps the API fast during imports.
8. **Exports**: stream with `SXSSFWorkbook` (keeps 100 rows in memory).
9. **Uploads**: stream directly to S3, never `getBytes()` a 50 MB file.
10. **Observability first** (measure before optimizing): Spring Actuator + Micrometer
    (Prometheus), `pg_stat_statements` on, log queries > 200 ms. Load test with
    **k6** (scenario: 1,000 virtual users, 1 click / 15 s) before and after.
11. **Multi-node ready**: S3 storage in prod, rate limiter in DB/Redis (Bucket4j),
    `@Scheduled` jobs (future) with ShedLock.

---

## 4. Frontend plan (Angular 21 + PrimeNG 21)

### 4.1 Layout

```
src/app/
  core/          auth, interceptors, guards, error handler, app-wide services (singletons)
  shared/        ui/ (buttons, empty-state, data-grid, filters), pipes, utils — no business code
  features/<module>/
    data/        <module>.api.ts (HTTP), <module>.store.ts (signals state), models/
    pages/       routed screens (list, detail, form) — "smart" components
    components/  presentational pieces (inputs → outputs, OnPush) — "dumb" components
    <module>.routes.ts   lazy-loaded with loadChildren
```

Move `core/models/stock.model.ts` (740 lines), `process.model.ts`, `cash.model.ts`
into `features/<module>/data/models/` split by sub-domain (item, move, balance…).
`core/services/*` per module move to `features/<module>/data/`. `core/` keeps only
cross-cutting things.

### 4.2 Patterns

| Pattern | How |
|---------|-----|
| **Smart / dumb components** | Page loads data + handles actions; child components only display (`input()`/`output()`) |
| **Signal store per feature** | `ProjectStore` with `signal`/`computed` (or `@ngrx/signals`); pages read the store, don't call HTTP directly |
| **Facade** | `features/<module>/data/<module>.facade.ts` = one API for pages, hides HTTP + cache |
| **Generic data grid** | One `hydra-data-grid` (PrimeNG `p-table [lazy]`) with server-side filters, pagination, total of filtered rows, « Exporter Excel » — reused by every list (UX-RULES) |
| **Reactive forms split** | `movement-form` (875 lines) → form model builder + step sub-components + validators file |

### 4.3 Performance

1. `changeDetection: ChangeDetectionStrategy.OnPush` on every component (0 today).
2. Stop memory leaks: `takeUntilDestroyed()` or `toSignal()` instead of bare
   `.subscribe()` (316 calls, 1 file protected).
3. Server-side pagination with `p-table [lazy]=true` + virtual scroll for long lists.
4. Debounce search inputs (300 ms) + `switchMap` to cancel old requests.
5. `@defer` blocks for heavy tabs (bordereau, synthèse charts).
6. HTTP cache for reference data (shareReplay in the facade, invalidate on save).
7. Keep bundle budgets (500 kB warning); serve with brotli + long cache headers.
8. Move the 71 inline templates over ~80 lines to `.html` files (easier review/diff).

---

## 5. Database architecture (PostgreSQL)

### 5.1 Principles (keep)
- Multi-tenant **shared schema**: `org_id uuid not null` on every tenant table + RLS
  (core 1b). This scales to hundreds of companies on one database.
- UUID primary keys (`gen_random_uuid()`), money `numeric(18,3)`, Flyway forward-only.

### 5.2 Table families (how to think about every new table)

| Family | Examples | Rules |
|--------|----------|-------|
| Reference / settings | `role`, `permission`, `ouvrage` types, `company_profile`, controls | Small, cached in the app |
| Master data | `project`, `party`, `stock_item`, `app_user` | `archived_at` instead of delete, `version` column (optimistic lock) |
| Transactions (documents) | `purchase_order(+_line)`, `bon_livraison`, `facture`, `cash_movement`, `stock_move` | Header + lines, status column with state machine, `created_at/by`, never edited when posted |
| Append-only logs | `event_log`, `domain_event`, future `audit_event`, `ticket_comment` | Insert only; **partition by month** when > ~10M rows; `brin(created_at)` index |
| Import archives | `ctl_*`, `bordereau_line` | Bulk insert with `batchUpdate` / `COPY`; delete-and-reload per import |

### 5.3 Indexing rules
1. Every index on a tenant table **starts with `org_id`**: `(org_id, project_id, status)`.
2. Every foreign key column has an index (164 `references` vs 124 indexes → check;
   query below).
3. Partial indexes for "open work": `where status in ('OPEN','IN_PROGRESS')`,
   `where archived_at is null`.
4. Text search on designations: `pg_trgm` GIN index (`ilike '%...%'` is used for filters).
5. Check with `EXPLAIN (ANALYZE, BUFFERS)` on the 20 slowest queries from
   `pg_stat_statements`.

```sql
-- FK columns without an index (run as owner, read-only)
select c.conrelid::regclass as tbl, a.attname as col
from pg_constraint c
join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
where c.contype = 'f'
  and not exists (select 1 from pg_index i
                  where i.indrelid = c.conrelid and i.indkey[0] = c.conkey[1])
order by 1;
```

### 5.4 Connections and the tenant context
`TenantAwareDataSource` uses **session-level** `set_config(..., false)`. That is correct
with Hikari, but **incompatible with PgBouncer in transaction mode** (a later request
could see another tenant's setting). If you add PgBouncer later, either use session
mode, or switch to `set_config(..., true)` (transaction-local) at transaction start.
Decide this in core 1b, before RLS policies depend on it.

### 5.5 Growth plan
| Size | Action |
|------|--------|
| now → 1,000 users | one PostgreSQL 16 (4 vCPU / 16 GB), tuned `shared_buffers=4GB`, `work_mem=16MB`, `pg_stat_statements`, daily `pg_dump` + WAL archiving (point-in-time restore) |
| 5,000+ users | read replica for reports/exports (`@Transactional(readOnly)` routed to replica) |
| logs > 10M rows | monthly partitions on `event_log`, `domain_event`, `audit_event` |
| reporting heavy | materialized views refreshed by the job worker (synthèse, récap) |

---

## 6. Order of work (one branch each, before new business logic)

| # | Branch | What | Risk |
|---|--------|------|------|
| 1 | `chore/observability` | Actuator, Micrometer, `pg_stat_statements`, slow-query log, k6 baseline script | none |
| 2 | `chore/db-pool-virtual-threads` | pool 20, timeouts, virtual threads | low |
| 3 | `chore/fk-index-review` | migration V59: missing FK/`org_id` indexes found by the query in §5.3 | low |
| 4 | `chore/readonly-queries` | `readOnly = true` on read methods; no queries in loops | low |
| 5 | `chore/pagination-standard` | `PageRequest/PageResult` + generic data grid; apply list by list | medium |
| 6 | `chore/split-process-service` | §3.2 recipe (facade first) | medium |
| 7 | `chore/split-cash-service`, `-stock-`, `-ticket-`, `-bordereau-import` | same recipe | medium |
| 8 | `chore/module-boundaries` | package layout §3.1 + ArchUnit test | low |
| 9 | `chore/cache-reference-data` | Caffeine cache for permissions/roles/settings | low |
| 10 | `chore/import-jobs` | Excel imports as background jobs, streaming parse | medium |
| 11 | `chore/frontend-onpush-leaks` | OnPush + `takeUntilDestroyed` | low |
| 12 | `chore/frontend-feature-layout` | move models/services into features, split big forms | medium |
| 13 | `chore/multi-node-ready` | S3 in prod, rate limiter shared, ShedLock | low |

Core 1b (RLS policies) stays first in PLAN-CORE; decide §5.4 there.
Each refactor branch: **no behaviour change**, all existing tests stay green
(AI-RULES 1 and 7 — refactoring is only allowed when the task asks for it, so each
step above must be its own task).

## 7. Rules to add for the future (proposal, not yet in AI-RULES)
- New class over 400 lines → split before merge (warning), over 800 → refused.
- SQL only in `…Service`, `…Query` or a repository (D149); controllers never inject `JdbcTemplate`.
- Every list endpoint is paginated and returns the total.
- Every new component is `OnPush`; every subscription is cleaned up.
- A module talks to another one through its `Api` interface or a domain event.
