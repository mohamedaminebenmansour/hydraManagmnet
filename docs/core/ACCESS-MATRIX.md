# Access matrix — who sees what, and how it is proven

> **Status 18/12/2026: proposal (D151), no code yet.**
> Model of roles, scopes and packs: `docs/product/ROLES-AND-ACCESS.md`. Isolation between companies: `DB-ROLES.md`.

## 1. The rule: five doors, one right

Hiding a menu entry protects nothing: the address can be typed. The same right must close five doors.

| Door | Where |
|---|---|
| 1. Menu | `*.manifest.ts` |
| 2. Page | `permGuard` in the routes |
| 3. API | `@PreAuthorize` |
| 4. Rows | `hydra_sees_project`, then isolation per company |
| 5. Columns and files | Prices, bank accounts; `folder_access` |

- **AC-01** Doors 1 and 2 read **one** table (`core/navigation.ts`: path, permission, place). A route without a permission fails a test.
- **AC-02** Refused by default: a new endpoint, route or folder gives nothing until a right is written.
- **AC-03** The server never sends what the person may not see. It does not send it « hidden ».
- **AC-04** A check is on a permission, never on a role name (BE-12).
- **AC-05** A wrong address answers 404; an object of another company answers the same as an object that does not exist.

## 2. Review of 18/12/2026

The real rights were tried with one invented account per default role, and the code was read. Gaps were found at the doors 2, 3 and 5
and in the session. **This repository is public, so the exact list is not written here before it is fixed**: the owner has it, and both
Claude accounts find it in the shared folder of the owner's PC (`.claude-shared/hydra-access-findings-2026-12-18.md`). After the fix (T16),
the result goes here as a table « right tested → test name ».

Rule for everyone: an open security gap is never described in a commit, a pull request or a document of this repository.

## 3. Proposed rights

New permissions (next migration): `PURCHASE_READ`, `PURCHASE_WRITE`, `INVOICE_READ`, `INVOICE_WRITE`, `BANK_READ` (bank accounts, their
balance, company total). `STOCK_VIEW` and `STOCK_MOVE` then mean stock only.

| Default role | Chantiers | Orders | Invoices | Stock | Cash boxes | Banks | Change from today |
|---|---|---|---|---|---|---|---|
| Gérant | all | write | write | write | all | yes | — |
| Direction | all | read | read | read | read | yes | + `CASH_READ`: they close the month but cannot open the cash boxes |
| Finance | all, read | read | write | no | all | yes | − stock |
| Comptable externe | all, read | read | read | no | read | yes | − stock |
| Achats | all, read | write | write | write | no | no | − cash: the one who buys does not also ask for the payment |
| Chef de projet | theirs | write | read | write | theirs | no | − banks |
| Conducteur | theirs | read | no | write | theirs | no | − invoices, − banks, − writing orders |
| Bureau | all | read | no | no | no | no | − invoices, − cash, − stock |
| Chef de chantier | theirs | to receive, **no price** | no | write | own box | no | − invoices, − prices |
| Ingénieur, HSE, contrôle documentaire | theirs | no | no | no | no | no | − orders, − invoices, − stock |
| QA | theirs | no | no | no | no | no | same, − cash |
| Sous-traitant | shared documents | no | no | no | no | no | — |

- « Own box »: who holds a box sees that box, as its holder; no `CASH_READ` needed.
- « No price »: the server leaves the price fields of the order out of its answer for a person without `PURCHASE_READ`.
  The stock tables hold quantities only.
- In a company of two people, one person holds several roles and gets the sum. The small office is not blocked.
- Roles created by a company: they receive the new purchase and invoice rights only if they already had `CASH_READ` or
  `STOCK_MOVE`. The gérant is told once which roles changed.
- After the update, everyone signs in again.

### Folders (`folder_access`, existing defaults in `FolderAccessService.MATRIX`)
| Folder | Read today | Proposed addition |
|---|---|---|
| 01 Administratif | Gérant, direction, chef de projet, contrôle documentaire | Bureau |
| 02 Technique | Gérant, chef de projet, ingénieur, conducteur, QA, contrôle documentaire | — |
| 03 Exécution | Gérant, chef de projet, conducteur, chef de chantier, ingénieur | Bureau |
| 04 Qualité | Gérant, chef de projet, QA, contrôle documentaire | — |
| 05 Achats | Gérant, achats, finance, chef de projet | Comptable externe |
| 06 Finance | Gérant, direction, finance | Comptable externe |
| 07 HSE | Gérant, chef de projet, conducteur, HSE | Chef de chantier |
| 08 SST | Gérant | HSE, chef de projet, conducteur |

A folder the person cannot read is not sent, not even its name. A search result follows the same rule.

## 4. Session and login

| Rule | Content |
|---|---|
| SE-01 | New session number at each login and after a password change |
| SE-02 | End after **1 hour** without activity for a person holding a money or administration right, 12 hours for the others; 12 hours in all |
| SE-03 | The password is asked again before: approving a RIB, changing rights, reopening a month |
| SE-04 | Second factor (code of an application) for the gérant, finance and administrators, **before real data** |
| SE-05 | Headers of the site: `Content-Security-Policy` (first in « report only »), `frame-ancestors 'none'`, `nosniff`, HTTPS kept |
| SE-06 | « Personnes et accès » shows the last login and lets the gérant close a session at once |

S0 does SE-01, SE-02 and SE-05. SE-03, SE-04 and SE-06 come with the step « Réglages », or earlier if real data arrives first.

OWASP gives shorter limits (2 to 5 minutes for sensitive applications, 15 to 30 for the others). One hour is our compromise for an
office that types all day; SE-03 covers the sensitive acts.

## 5. The test that keeps it true

`AccessMatrixTest` (S0): for each default role, call one list and one object per module, and compare with **a table in the test**
equal to §3. It checks: 200 or 403, rows of another chantier absent, price fields absent, folders present or absent.
A new module adds its line or the test fails. On the front: every route has a permission, and the menu is the one of `FRONT-V2.md` §3.
Existing and kept: `EndpointPermissionTest` (an endpoint without a permission fails), isolation between companies.

« **Voir comme…** » (gérant, read only) lets a person check the same thing without a second account.

## 6. Sources
- OWASP, broken access control, first risk of 2025: https://owasp.org/Top10/2025/A01_2025-Broken_Access_Control/
- OWASP, authorization (least right, refuse by default, check each request, never trust the screen): https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html
- OWASP, sessions (new number after login, limits): https://cheatsheetseries.owasp.org/cheatsheets/Session_Management_Cheat_Sheet.html
