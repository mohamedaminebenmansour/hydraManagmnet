# Module « Utilisateurs, rôles, connexion » (`user`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §5.

## 1. What it does
Accounts, roles, permissions, login, passwords, absences.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/user/`, `backend/src/main/java/tn/hydra/role/`, `backend/src/main/java/tn/hydra/auth/`, `backend/src/main/java/tn/hydra/security/` |
| Screens | `frontend/src/app/features/users/`, `frontend/src/app/features/roles/`, `frontend/src/app/features/account/`, `frontend/src/app/features/login/` |
| Pages | `/users`, `/roles`, `/mon-compte`, `/login`, `/deux-etapes` |
| API | `/api/auth`, `/api/me`, `/api/second-step`, `/api/mobile/sign-in`, `/api/mobile/start`, `/api/phones`, `/api/projects/{projectId}/folders`, `/api/roles`, `/api/users` |
| Tables | `app_user`, `user_role`, `role`, `role_permission`, `permission`, `password_token`, `incompatible_role_pair`, `toxic_pair_override`, `folder_access`, `second_step_setting`, `second_step`, `second_step_code`, `known_device`, `mobile_setting`, `mobile_phone` |
| Permissions | `CASH_POT_MANAGE`, `FOLDER_MANAGE`, `PROJECT_ASSIGN`, `PROJECT_READ`, `PROJECT_WRITE`, `ROLE_ASSIGN`, `ROLE_MANAGE`, `TICKET_ASSIGN`, `TICKET_WRITE`, `USER_CREATE`, `USER_DEACTIVATE`, `USER_UPDATE` |
| Tests | `backend/src/test/java/tn/hydra/user/`, `backend/src/test/java/tn/hydra/role/`, `backend/src/test/java/tn/hydra/auth/`, `backend/src/test/java/tn/hydra/security/` |

## 3. Rules not to break
- Check a permission (`hasAuthority('PERM_X')`), never a role name (BE-12).
- Every endpoint has a `@PreAuthorize` (`EndpointPermissionTest`).
- A sign-in ends in `auth/SignIn`, after the password or after the code of the phone (T121, `connexion-deux-etapes.md`): never open a session elsewhere.
- The site app signs in through `auth/phone/PhoneSignIn` (T128, `connexion-telephone.md`): same password, code and limit of tries, or a code shown by the office (T142). Its token opens only `/api/mobile/**`, never an office page.
- After a migration that adds permissions, everyone signs in again.
- Who is not the gérant gives, writes or opens nothing beyond their own rights: ask `security/RightsCeiling` before a new address writes `user_role`, `role_permission`, or lets somebody enter an account. Nobody edits a role they hold.
- A role whose rights change signs out the people who hold it (`RoleService`), except the person who changes it. A change of chantiers applies at once without that.
- Incompatible roles are read by what they allow (`ToxicPairService.DUTY`), so a role made by the company counts too.

- An account is stopped, never deleted. Who may change the team can still take a stopped person off a chantier (T308); the work they did keeps their name, because it points to the account. The « Téléphone » and « Fonction » typed for a new person are kept.

## 4. Which chantiers a role sees (T154, D271)
- « Toute la société » or « Chantiers affectés » (`role.scope_type`). Always read through `hydra_sees_project`, never by hand.
- New role: « Chantiers affectés ». Copy: same as its source. Asked wrongly: refused, never guessed (`role/RoleScope`).
- Changed with `ROLE_MANAGE` on the page of the role. The server first answers how many people it touches and how many would see no chantier (`CONFIRM_IMPACT`), then writes « Historique ». Roles delivered with HYDRA: read only.
- « Rôles » lists the company's own roles that see everything. HYDRA changes none by itself.
- A new address that reads a chantier is opened by `RoleScopeTest` without being told: it must answer nothing about a chantier of others.

## 5. Read next, in this order
1. `docs/product/ROLES-AND-ACCESS.md`
2. `docs/core/FOUNDATION-STEPS.md` F5 — D133
3. `docs/SECURITY.md`

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/users.md`

## 6. State and next step
Decided (D151, V78): the bank balance needs `BANK_READ`; a site manager does not have it. Table: `docs/core/ACCESS-MATRIX.md` §3.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `UserService.java` | 866 |
| `role-detail.component.ts` | 578 |
| `users.component.ts` | 510 |
| `FolderAccessService.java` | 447 |
| `roles-matrix.component.ts` | 446 |
| `user-panel.component.ts` | 420 |
| `my-account.component.ts` | 401 |
