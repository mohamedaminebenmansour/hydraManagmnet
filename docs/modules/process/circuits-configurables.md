# Spec — Configurable circuits, company strategy, journal, person

> 23/12/2026, at the owner's request. **Step 1 (§2) is approved and built (V128, D244). The rest is a proposal, not approved, no code.** Task **T106**.
> It extends the engine of this module (D21: one engine) and the « Contrôles » (T96, D229, merged). It never adds a second engine or a second list of controls.
> Older source: `docs/plan-metier/11` §4 (sequence, parallel, visual editor, versions), D98.
> Model to press: [circuits.html](../../core/maquette/circuits.html).

## 1. Purpose
Each company works in its own way. The gérant chooses how strict HYDRA is, builds the circuits without help, tries them before use, and sees later who changed what.

## 2. First: a request keeps its circuit
`docs/plan-metier/11` §4.4 asks that a running request keeps the version of the circuit it started with, to its end, whatever is changed in the settings meanwhile.
Built (T106 step 1, V128, D244), without any new gesture for the user:
- `process_version` and `process_version_step` hold the steps of a circuit as they were. Same steps = same version. The application can add one, never change or delete one.
- `process_instance.version_id` is written by a trigger when the request starts, whoever starts it, and never changes (`REQUEST_CIRCUIT_FROZEN`).
- Everything about a **running request** reads the version (`RequestStart`, `StepApproval`, `RequestReads`, `MyTasks`, `MyActionsSql`, `DecisionQuery`, `VoucherService`). Everything about **the next request** reads the settings
  (`TemplateReads`, `OperationPreview`, `RolesNeeded`). A new reader must choose the right one.
- The page of a circuit says how many running requests keep the circuit as it was.
- Who holds a role is still read on the day: a new finance person approves an old request. Only the steps are kept.
- Requests started before V128 took the steps of the day of V128: nobody had kept the older ones.
- Deleting a step or stopping a circuit while a request runs is still refused, as before.

## 3. Rules
- **CV1 — Versions.** Publishing makes a new version. A request keeps the version it started with, to its end. A published version is never changed.
- **CV2 — One line, five blocks.** Contrôle, Visa, En même temps, Pièce, Prévenir. No branch drawing: « à partir de X TND » and the other conditions belong to the block.
- **CV3 — En même temps.** One level. « Attendre tout le monde » or « Le premier suffit ». A refusal in one lane refuses the request and closes the other lanes, in one transaction.
- **CV4 — Contrôle.** The controls and the four modes of « Contrôles » (Ne rien dire, Prévenir, Demander un motif, Bloquer). The circuit says where; the company setting says how strict. One value, stored once.
- **CV5 — Try before use.** One invented request, live; then past requests of the company: how many reach the gérant, are blocked, need a reason, and how many days. Before → after. Nothing is written.
- **CV6 — Refused at publishing:** no visa at all, « En même temps » with fewer than two blocks, a role that nobody holds. **Said, not refused:** amounts nobody approves, a control placed after a visa, a person absent with no replacement.
- **CV7 — Not configurable:** who asks does not approve (D135, with its exception for the gérant, recorded); the journal; « celui qui est payé certifie » stays a block by default.
- **CV8 — Strategy.** Souple, Équilibrée, Stricte: a set of values for the controls and the amounts. Choosing one shows the changes, then publishes the circuits touched. Each value shows the advised one. A company that changes one value has « Règles adaptées ».
- **CV9 — Journal.** Publishing, strategy and settings are written with before → after and the reason. « Revenir » makes a new version from an old one; it deletes nothing.
- **CV10 — A warning must be useful.** Per control: shown, passed anyway, stopped. The page proposes to remove or harden a control that is nearly always passed.
- **CV11 — Rights.** Circuits: today the gérant only (`requireOwner`); keep it. Strategy: `ORG_SETTINGS`.

## 4. Person
- One component `hydra-person`: picture or initials, name, one colour computed in one place. Today header, list and journal give different colours to the same person.
- Card on hover and touch: position, phone, sites, absent until, replacement. The phone follows today's right to read it.
- « Peut valider » is read from the published circuits, never typed.
- Photo optional, cut to a square in the browser, 256 px, re-encoded on the server (no GPS, no hidden data), served with the session of the company only. The person may remove it.
- Absence and replacement keep today's rule (`project_role_assignee`, per role and site); the card shows the result.
- **To confirm with the INPDP** before the photo goes live: declaration and consent, Law 2004-63.

## 5. Data (draft)
- `process_template_version` (template, number, status, blocks, published by, at, reason). `process_instance.version_id`.
- Block: kind, order, lane, conditions, role, mode, days, control code. The key « one step per order » (V17) gives way to order + lane.
- Migration: version 1 = today's steps; running requests point to it. `MyActionsSql`, `DecisionQuery`, `RequestReads`, `OperationPreview`, `VoucherService`, `MyTasks`, `RolesNeeded` read the steps today: all change together.
- `app_user.photo_key`. Every table: `org_id`, isolation, history.

## 6. Screen
- « Réglages »: **Stratégie · Circuits · Contrôles · Personnes · Journal**, with a search. « Constructeur » replaces the four screens Quoi, Quand, Qui, Aperçu.
- Angular: `features/process/builder/`: page, `flow-line`, `flow-block`, `block-panel`, `flow-test`; a store with signals; the simulation and its faults are pure functions, the server has the last word with the same cases in tests.
- `@angular/cdk/drag-drop` (cdk 21 is already installed). Every drag has a button: + between blocks, up, down, remove (WCAG 2.2, 2.5.7).
- On a phone: read and try; building works with the buttons.

## 7. Steps
| Step | Content | Waits for |
|---|---|---|
| 1 (done, V128) | CV1 without the page of versions, with the test of §2 | — |
| 2 | `hydra-person`, card, then photo | INPDP for the photo only |
| 3 | Builder in sequence, for payments and orders, test, publish | 1 |
| 4 | Controls in the circuit (CV4, CV10) | — (T96 is merged) |
| 5 | En même temps (CV3) | 3 |
| 6 | Strategy, one journal, « Revenir » | 4 |

## 8. Tests
Version kept after reorder, add, role change · refusal in one lane while the other approves at the same second · double click · absent person · other company 403 · simulation equals the real path on the same case · money tests unchanged.

## 9. Questions for the owner
1. Does publishing a circuit need a second person?
2. The amounts of the three strategies: proposals, to check with two or three companies.
3. Is the photo for everyone, or the office only?
