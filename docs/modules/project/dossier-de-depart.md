# Spec — « Dossier de départ » (T62)

> Decision **D214** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). The owner delegated the choices on 23/12/2026: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
A chantier opened with a name only works, and gives wrong figures weeks later: a margin without a market, a visa that nobody can give, a cumul that starts at zero. The page of the chantier
says at its top what is still missing, one line and one click each. It disappears when nothing is missing. It never stops anybody.

## 2. Rules
- **DD1 — Eight things**, in the order of the work:

| Code | Missing when | Right |
|---|---|---|
| `IDENTITY` | client, start, planned end or signed amount is empty | `PROJECT_WRITE` |
| `TEAM` | no active member is « Chef de projet » on the chantier, or has the role chef de projet or conducteur | `PROJECT_ASSIGN` or `PROJECT_WRITE` |
| `VISAS` | a step of a circuit used on this chantier needs a role that no active person holds here: only the gérant could unblock the request | same |
| `BORDEREAU` | no active version with a priced article | `PROJECT_WRITE` |
| `MARKET` | no client market | `MARKET_WRITE` |
| `OPENING_MARKET` | the chantier began more than 30 days before it was created in HYDRA, and a market has neither starting position nor issued décompte | `MARKET_ISSUE` |
| `OPENING_SUB` | same for a subcontract signed more than 30 days before it was entered, without starting position nor validated attachement | `SUBCONTRACT_VALIDATE` |
| `CASH` | the cash box of the chantier has no holder | `CASH_POT_MANAGE` |

- **DD2 — To who can do it.** A line is sent only to who holds the right of the table on this chantier: a person who can complete nothing sees nothing. No new right.
- **DD3 — « Pas nécessaire » needs a reason** (3 to 300 characters), from who could complete the line. The name, the day and the reason stay visible, one click puts the line back, both are in « Historique ».
- **DD4 — Nothing is stored but DD3.** The state is read each time from the records themselves: no box to tick, so it cannot be wrong.
- **DD5 — A closed chantier has no start file.** The two « OPENING » lines exist only when they apply.

## 3. Data, API, screen
V108: `project_start_skip` (one row per chantier and code; RLS, history of the chantier).
`GET /api/projects/{id}/start` · `PUT /api/projects/{id}/start/{code}/skip` `{reason}` · `DELETE` same address. All with `PROJECT_READ`, then DD2.
Back: `project/start/` (`StartItem`, `SiteStartQuery`, `SiteStartService`, `SiteStartController`). Front: `features/projects/site-start` at the top of « Tableau de bord », words in `site-start-words`.

## 4. Tests
`SiteStartTest` (each line missing then done, rights, reason, other company), `site-start.spec.ts`.

## 5. Not in this step
A mark on the list « Chantiers », after the trial if the gérant asks. The scan of the signed contract: the market has its reference and its date. The starting balance of a cash box: the first comptage gives it.
