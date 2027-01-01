# Module « Entreprise et groupements » (`organization`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Legal identity, bank details and logo of the company; groupements with their shares; company settings.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/organization/`, parts on or off: `tn/hydra/modules/` |
| Screens | `frontend/src/app/features/entreprise/` |
| Pages | `/entreprise`, `/entreprise/modules` |
| API | `/api/company`, `/api/modules` |
| Tables | `company_profile`, `groupement`, `groupement_member`, `org_module`, `module_part` |
| Permissions | `ORG_SETTINGS` |
| Tests | `backend/src/test/java/tn/hydra/organization/` |

## 3. Rules not to break
- A choice that differs between companies is a setting in `company_profile`, never an `if company == …` (MOD-07).
- `CompanyProfileService.shown` answers the screens: bank and capital only with `ORG_SETTINGS`. `get` is the whole record, for the services of HYDRA (papers).
- A field of « Entreprise » is shown only when something reads it (T346). Name, address, tax number and logo are on every paper; form, capital, RNE, telephone, e-mail and web site are at the head of the letters; the RIB is checked before an invoice to a client, HYDRA prints it nowhere. « Assujetti à la TVA » is gone from the page (the column stays, `true`).

## 4. Read next, in this order
1. `docs/plan-metier/27-FLEXIBILITE-STRATEGIES.md`
2. [`modules.md`](modules.md) — « Ce que nous utilisons » (T411)
3. `docs/TEST-ENTREPRISE.md` — hand test

## 5. State and next step
Dated shares of a groupement: when a flow needs them (D132).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `entreprise.component.ts` | 753 |
| `CompanyProfileService.java` | 608 |
| `groupement-panel.component.ts` | 565 |
