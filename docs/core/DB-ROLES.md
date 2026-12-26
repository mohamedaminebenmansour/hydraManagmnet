# HYDRA — database roles (core 1a, policies since V59 / F1)

From core 1a on, the app can run with **two** sets of database credentials:

| Env vars | Role | Used by |
|---|---|---|
| `DB_USER` / `DB_PASSWORD` | `hydra_app` — normal role, **not** owner of the tables, no superuser, no bypassrls | everything the users do (JPA, JdbcTemplate, Spring Session) through `TenantAwareDataSource` |
| `FLYWAY_USER` / `FLYWAY_PASSWORD` (default: `DB_USER` / `DB_PASSWORD`) | the table owner (`postgres` on Supabase) | Flyway migrations and the small `systemDataSource` (pool of 2) exposed as `@Qualifier("system") JdbcTemplate` |

Until the owner runs the SQL below and changes `DB_USER`, both sets are the same and nothing changes.

## Rule: who may use the system JdbcTemplate
**Only bootstrap, migrations and cross-tenant system jobs may use the system JdbcTemplate.**
Today: `BootstrapRunner`, and `NoticeJob` (T81), which only lists the companies that turned the morning e-mail on (`notice_setting`): no
company is known when the clock looks; and `PushJob` (T184), which only lists the companies where somebody said yes to notices (`push_device`), and `SoundJob` (T186), which only lists the companies whose sounds have something to do, for the same reason. All three then work inside each company with the normal connection. Any new user of `@Qualifier("system") JdbcTemplate` must be added to
this list in the same pull request, with the reason. Everything else uses the normal `JdbcTemplate`
/ repositories, which carry the tenant.

## How the tenant reaches the database
- `TenantContextFilter` (in the security chain, after authentication) puts the user's org and id in
  `TenantContext` for the request; non-request code uses `TenantContext.runAs(org, user, …)`.
- `TenantAwareDataSource` (primary DataSource, wraps Hikari) runs on every borrowed connection
  `select set_config('app.org_id', ?, false), set_config('app.user_id', ?, false)` and resets both to
  `''` when the connection goes back to the pool.
- SQL side (V58): `hydra_current_org()` / `hydra_current_user()` return the uuid or null.
  `hydra_login_lookup(email)` (SECURITY DEFINER) lets login read `app_user` before any org is known.

**Supabase:** keep `DB_URL` on the **direct / session** connection (port 5432). Never the transaction
pooler (port 6543): session variables are not safe there.

## SQL for the owner (F2 only, once, in the Supabase SQL editor, as `postgres`)
Since V59 (F1) the role `hydra_app` already exists, with its grants and **no login**. In F2 the owner
only switches login on. Replace `CHANGE-ME` with a long random password and keep it in the host's
secrets only (never in the repo, never in a chat).

```sql
alter role hydra_app login password 'CHANGE-ME';

-- Check: must print f, f, f
select rolsuper, rolbypassrls,
       exists (select 1 from pg_tables where schemaname = 'public' and tableowner = 'hydra_app')
  from pg_roles where rolname = 'hydra_app';
```

Then on the host:
```
DB_USER=hydra_app            DB_PASSWORD=<the password above>
FLYWAY_USER=postgres         FLYWAY_PASSWORD=<the postgres password>
```
(With Supabase's direct connection the user name may need the project suffix, e.g. `hydra_app.<project-ref>`
for the pooler; on the direct host it is plain `hydra_app`.)

## Notes
- V59 creates `hydra_app` only if missing, with NOLOGIN: the same role exists on CI and Supabase, and no
  password is ever in a migration. Login and password are set by hand (above).
- Tests and CI connect as `postgres` (superuser) — superusers and table owners bypass RLS, so RLS
  tests switch to `hydra_app` with `set local role` (see `TenantIsolationTest`).
- `spring_session*` tables are created by Flyway (V60) and `spring.session.jdbc.initialize-schema=never`:
  `hydra_app` may not create tables, it only has the DML grants. In core 1b these tables must stay **without** RLS
  (sessions are read before the user is known).
- Functions in the public schema: on Supabase, new functions are executable by `anon` /
  `authenticated` by default. V58 revokes that for `hydra_login_lookup` (it returns password hashes).

## RLS policies (V59, F1)
- Every table with `org_id not null`: policy `tenant_isolation`, `org_id = hydra_current_org()` for all
  commands, RLS **forced**.
- `role`, `doc_folder_template`, `process_template`: built-in rows (`org_id` null) readable by all,
  writes only on the company's own rows. `event_log`: rows without org are never visible.
- `organization`: a company reads and updates only its own row; create/delete only by the system DataSource.
- Child tables without `org_id` (`doc_folder`, `project_member`, `user_role`, `document_revision`, …):
  the policy follows the parent row (D129). Their full list is in `TenantIsolationTest`.
- Not protected on purpose: `permission`, `incompatible_role_pair` (read-only for `hydra_app`),
  `flyway_schema_history` (no access), `spring_session*`.
- Views use `security_invoker = true`, so the policies apply through them.
- No company set (`app.org_id` = '') → `hydra_app` sees and writes nothing.
- A new table must get its policy in the same migration: `TenantIsolationTest` fails otherwise.

## Before a company is known (V60, F2)
Only these SECURITY DEFINER functions may read or write across companies. Each returns or writes only
what its action needs, `execute` is revoked from public / anon / authenticated and granted to `hydra_app`:

| Function | Used by | Then |
|---|---|---|
| `hydra_login_lookup(email)` (V58) | login, `TenantContextFilter`, forgot password, « email already used » | the action continues inside the user's company (`TenantContext.callAs`) |
| `hydra_token_owner(token_hash)` | reset-password check and consume | one transaction inside the token's company (`PasswordTokenService.inUserCompany`) |
| `hydra_log_event_without_org(…)` | `EventLogService` when no company is known (failed login, forgot password) | writes only rows with `org_id` null |

A transaction must **start inside** `TenantContext.callAs`: the connection takes the company when it is
borrowed, so a transaction opened before `callAs` keeps "no company" (see `PasswordTokenService.inUserCompany`).
Any new public endpoint that touches the database follows the same pattern, and `AppRoleFlowsTest` gets a case.

## Session scope stays until F2b (D130)
The company is set with `set_config(…, false)` when a connection is borrowed and reset when it is returned
(evicted if the reset fails). This is safe with Hikari on the **session** connection (port 5432).
Before any move to the transaction pooler (port 6543), step F2b must switch to `set_config(…, true)` inside
each transaction.

## Supabase user names
Through the Supabase pooler the user name carries the project suffix: `hydra_app.<project-ref>` for the app,
`postgres.<project-ref>` for Flyway (`FLYWAY_USER`).
