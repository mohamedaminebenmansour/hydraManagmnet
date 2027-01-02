# Module « Signalements » (`ticket`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Problems, reserves, requests, office tasks and document visas, with photos and a timeline.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/ticket/` |
| Screens | `frontend/src/app/features/tickets/` |
| Pages | `/tickets` |
| API | `/api/tickets` |
| Tables | `ticket`, `ticket_attachment`, `ticket_comment` |
| Permissions | `TICKET_READ`, `TICKET_WRITE` |
| Tests | `backend/src/test/java/tn/hydra/ticket/` |

## 3. Rules not to break
- One visibility rule: `canRead` + `readVisibilityFragment`, used by every query.
- **What a new one can be** (T337): Problème, Réserve, Tâche. « Demande » and « Visa de document » left the choice (`offered: false` in the catalog); the old ones stay readable and the API still accepts them. A need goes to « J'ai besoin de… » (`/besoins`).
- **« Confier à… »** (T336, `TicketGivenTest`): the action `ASSIGN` of `/actions`, the people of `/{id}/people`, then `PUT /{id}` with `assignedToId`. Given by the gérant, who made it, or who runs the chantier; only to somebody who works in the company and may act on the tickets of this chantier; never when it is over. Written in the timeline.
- **Told beside the responsible person** (T391, `ticket_told`): sees it in « À faire » and may solve it. Written today only for a delivery (`../field/arrivee.md` AR10).
- The kinds of a problem are the list « Sortes de problème » of the company, read by `ProblemKinds` (T344, `../place/problemes.md` PB3). Never read `TicketType.PROBLEME.categories()` for a choice: these are only the words of old tickets.
- Status changes only through `TicketWorkflow`.
- Every action on one ticket starts with `requireTicket`: who cannot read the ticket cannot change it.
- The number of a button of the list and the lines it opens use the same words of SQL (`TicketFilter`, T203). « Exporter Excel » reads the same list, page after page (`TicketExport`).
- The main button of a page stays in `hydra-page`: fixed at the bottom of a phone, the bar of the menu hides it.

## 4. Read next, in this order
1. `docs/TEST-SIGNALEMENTS.md` — hand test

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/tickets.md`

## 5. State and next step
Nothing planned before the trial month.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `TicketService.java` (what changes a ticket) | 635 |
| `TicketReads.java` (what one may read, the one visibility rule) | 411 |
