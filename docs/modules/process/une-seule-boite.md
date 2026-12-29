# « Mes actions » is the one inbox (T289, D347)

What waits for a person is in one page, `/mes-actions`: problems, voices, requests, entries, orders, money. No second page « À traiter »: two inboxes are worse than one.

- **BX1 — One word per family** above the list, with its number and what is late: Problèmes, Voix, Demandes, Saisies, Commandes, Argent. A family without a line is absent. The numbers do not move when one is pressed.
- **BX2 — A problem waits for one person at a time**: for who has it; without anybody, for who may give it (`TICKET_ASSIGN`, on their chantiers); repaired, for who reported it. Late = its day is over.
- **BX3 — The registers stay**: `/a-ecouter`, `/besoins`, `/tickets`, `/terrain` keep their addresses, their filters and what is finished. In the simple menu they are under « Plus », except « Saisies »; the day of the site takes their place
  (« Ce soir », « Avancement », « Fiches du jour »). The short menu of who works on site does not change.
- **BX4 — Said once**: the home page keeps its two lines on problems, so it skips this kind; the same for `SUB_ATTACHMENT` (T366), said by the line of the subcontractors. « Qui bloque quoi » counts the problems too.
- **BX5 — « Exporter Excel »** gives the lines of the filter, the payments and the orders included.

Back: `process/MyActionsSql` (kind `PROBLEM`), `MyActionsService.FAMILIES`, `GET /api/my-actions?family=`, `/export`. Front: `features/process/my-actions.component.ts`, `core/modules/simple-menu.ts`. Tests: `process/InboxTest`, `my-actions-families.spec.ts`.

A right is asked twice on purpose: `hydra_sees_project` says yes to any member of the chantier, whatever the right; `hydra_has_permission` asks for the right.
