# « Someone else changed this » (T79)

> Decision **D212** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3), base item B1 of `docs/product/planning-2026-12-22/9-ROADMAP-BASE-MONEY-MAP.md`. Owner's go of 23/12/2026.

## 1. Problem
Two people open the same order. The first saves a price, the second saves the old form a minute later: the first change is lost and nobody knows. Worse: a person confirms an order or validates an
invoice that is no longer the one on the screen.

## 2. Rules
- **CO1 — A record leaves with its edition**: the last change that the database history holds for the record and its lines (`change_log`, V61). No new column, no trigger: the history already sees
  every change, whatever wrote it.
- **CO2 — A save sends it back.** Another edition now = refused (409, `RECORD_CHANGED`), and nothing at all is saved.
- **CO3 — Deciding counts as saving**: confirm, close or cancel an order, validate or cancel an invoice, link a document to one of them.
- **CO4 — The refusal says who, when and what**: « Personne B a changé cette commande aujourd'hui à 14:32 (quantité, prix) ». Your own other window is said as yours.
- **CO5 — What was typed stays on the screen.** The person reloads when ready: « Voir la version actuelle ». HYDRA never merges two versions and offers no « save anyway ».
- **CO6 — Only what the form shows counts.** A new password, a login or an absence does not stop a change of roles.
- **CO7 — A caller without a form** (import, internal call) sends no edition and is not compared. Every screen sends it: `edition.spec.ts` checks the list.

## 3. Where
| Record | Read | Saved |
|---|---|---|
| Order | `GET /api/purchase-orders/{id}` | draft, header, add or change a line, confirm, cancel, close, document |
| Invoice | `GET /api/factures/{id}` | header, change a line, validate, cancel, document |
| Supplier, client | `GET /api/parties/{id}`, `/address` | both forms: one record |
| Chantier | `GET /api/projects/{id}` | the form |
| User | `GET /api/users/{id}` (new; the right of the list) | name, roles |

Back: `history/Editions` (`read`, `save`), header `X-Hydra-Edition`. Front: `core/edition.ts` (`seen`), `core/api.interceptor.ts` (puts `edition` in the record, shows the question).
Contracts, client markets, décomptes, « Prévision », company profile keep their own `version`, which existed before; same behaviour.

## 4. To add a record
1. A line in `Editions.Kind`: table, child table, the words, the columns that no form shows.
2. `editions.read(...)` around the read and `editions.save(...)` around each save, in the controller.
3. In the front model `edition`, and `seen(record.edition)` on the save. Add the save to `edition.spec.ts`.

## 5. Tests
`history/EditionsTest` (two people on the five records, own window, another company, a password alone), `core/edition.spec.ts`, `purchase/DraftOrderTest` (older check of the draft, kept).
