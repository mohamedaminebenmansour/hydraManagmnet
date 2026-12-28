# Review: workflow, tickets, notifications, audit

28/12/2026, on `main` b91a5fc (PR 328 merged). Played in the real app, on a computer (1440 px) and a phone screen (390 px), with three invented companies: small, medium and large. No application code was changed.

## The answer in short
- **The engine is good; its voice is missing.** Approvals work, with amounts, absences, refusals and corrections. But an order, a request and a ticket reach a person in silence.
- **Ticket or workflow?** *Can the person do it now, without permission?* Yes: ticket. No, someone must allow it: workflow. The idea of the owner is right. Three types of ticket stay; « Demande » and « Visa de document » leave the choice.
- **HYDRA remembers everything and shows it badly.** In the journal, 111 of 188 lines of work have an empty detail, while the facts are in the database.
- **Nothing here needs a new module.** 15 repairs, most of them small.

## Counts

| Part | Perfect | Good | Improve | Broken | Not judged | Report |
|---|---|---|---|---|---|---|
| Workflow | 3 | 10 | 12 | 2 | 4 | [1-workflow.md](1-workflow.md) |
| Tickets | 1 | 10 | 7 | 3 | 5 | [2-tickets.md](2-tickets.md) |
| Notifications | 2 | 16 | 5 | 3 | 3 | [3-notifications.md](3-notifications.md) |
| Audit | 2 | 8 | 5 | 1 | 2 | [4-audit.md](4-audit.md) |
| **Total: 104** | **8** | **44** | **29** | **9** | **14** | |

Then: [5-together.md](5-together.md) (28 real cases, the diagram, without a chantier) · [6-comparison.md](6-comparison.md) (seven tools) · [7-repairs.md](7-repairs.md) (what to do, in order).

## The ten worst problems
1. Orders, site requests and tickets send **no notice**, neither to who must act nor to who asked (N1, N2, P2).
2. A leak without a person **cannot be given to anybody**: no « Confier à… » (K1).
3. The site reads « **Terminée** » before the order is approved (P1).
4. A new payment can wait for **a person who left** (P3).
5. **No link** between a problem and its order or payment (K7).
6. « Lancer un processus » makes **an empty request that never ends**, and it is in the e-mail each morning (P9, N5).
7. « Visa de document » and « Demande » **look like an approval and are not one** (K2, K3).
8. The journal shows « — » where the database knows before and after (J1).
9. « Voir » on an order **does not show the order**, and the reason does not match the amount (P4, P5).
10. **Two lists of kinds**, neither with « Fuite » in the ticket form (K5).

## The ten best things
1. A danger reaches a telephone in 8 seconds, at any hour ([line 7](3-notifications.md)).
2. Payment: accept, refuse, take back, correct, send again. Everything works and is written.
3. The réserve: photo asked, and never closed by who repaired.
4. Two people decide at the same time: one yes, and a clear message for the other.
5. Nobody has the job: « Passé : personne n'a le rôle… », never a silent block.
6. A rule changed during a request does not change that request.
7. « Essayer » before saving a circuit.
8. « Historique »: before crossed out, after in bold, by whom; even a change made outside HYDRA is seen.
9. « Qui bloque quoi ».
10. The morning e-mail: short, no name, no amount.

## Not tested
- A real phone, the phone app (`hydra_v0`), a real mail provider.
- Notice « question »; stopping the e-mail for oneself; the 24 other pages that have « Historique ».
- Pages of machines, stops and extra work; the small company only for the size of its circuits.
- Many users at once; the time of the pages with many lines.
- « Late » was made by changing a date in the test database.
- Keyboard: read in the code for most windows, not played.

## How to read the verdicts
**PERFECT**: nothing to do. **GOOD**: small points. **IMPROVE**: works, but someone loses time or understands wrong. **BROKEN**: the job cannot be done, or the screen says something false. « Read in the code » means not played.

## State of the work
All eight parts are finished. Pictures: folder [screens/](screens/).
