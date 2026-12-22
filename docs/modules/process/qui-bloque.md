# Spec — « Qui bloque quoi » (T60)

> Decision **D196** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). From the proposal `docs/product/planning-2026-12-22/6-QUI-BLOQUE-QUOI.md`, released by the owner on 22/12/2026
> (« make the 6 steps automatically, always choose the best recommendation »): its three open choices take the recommended option. Read-only: no table, no right, no migration.

## 1. Purpose
One page for the gérant: every item that waits in the company, the person who must act, for how many days. It answers « who should I call this morning? » and « is something
stuck because nobody can act? ». Nobody types anything more.

## 2. Rules
- **QB1 — One definition.** Items, people and delays come from `MyActionsSql`, the text that « Mes actions » reads. Only the row `me` changes: one person, the company, or each
  active person. An item leaves both pages together, and what is under a name is in the « Mes actions » of that person.
- **QB2 — Who is asked.** The person named by the step; if absent or without an account, the substitute. Otherwise who may act: one name, or « A ou B », counted **once**.
  An absent person stays named, with the date of return, only when nobody else can.
- **QB3 — Never the requester** (D135). If nobody else may act: « Personne ne peut agir », first line, with the reason. For an approval, the click opens the team of the chantier.
- **QB4 — « Vous »** only when the step names the gérant or the role Gérant. For work given by a right (bank, RIB, cash gap, field entry), a colleague with the right comes first
  and the gérant is named when there is none.
- **QB5 — A box whose holder has no account** (T37 A11) is under « Personne ne peut agir » once: its overdue count is not a second item. A handover waits for the one who gives
  the box, then for the one who takes it.
- **QB6 — Delays.** Those of « Mes actions ». Two were missing, now the same on both pages: **2 days** for a bank operation to check or approve, **7 days** for a refused payment
  or order to correct. A step without a delay is never late.
- **QB7 — Facts, not marks.** No score, no ranking over time, no history per person. « Copier le message » prepares a polite text; HYDRA sends nothing.
- **QB8 — The gérant only**, checked on the person (`is_owner`), not only on the right.

## 3. Pages and API
| Where | What |
|---|---|
| `/qui-bloque` | One line per person, the longest wait first; filters chantier, type, « En retard », « En retard ou sans personne »; total; Excel with two sheets |
| `/qui-bloque/:who` | The items of this line; a click opens the page that already exists; « Copier le message » |
| Home page | « Éléments bloqués dans la société » (late or without anybody, « dont n que personne ne peut traiter »), gérant only; its number is the filter it opens |
| Home page | « Dépenses à classer par lot », for who has `COST_ASSIGN` and `COST_READ`; opens « Dépenses » on « À imputer » |

`GET /api/blockers`, `/api/blockers/items?who=`, `/api/blockers/export` (`BlockersQuery`). Click budget (DS-03): the names in 1 click, an item in 2, the message in 2.

## 4. Not in the first version
People outside the company, automatic reminders, a view for project managers (after the trial).

## 5. Tests
`process/BlockersTest`: a named person; away, then the substitute; two holders, one line; only the requester holds the role; an approval removes the item from both pages; a
colleague is refused, even with `PROCESS_ADMIN`; the items under a name are in that person's own list; a box left; a right; filters and home line; the 7 days; each company.
`features/process/blockers.spec.ts`: days, links, message, pages.
