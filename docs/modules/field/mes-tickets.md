# Spec — « Mes tickets, mon avance » on the home page (T56)

> Decision **D195** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically, always choose the best
> recommendation »): each choice is the recommended option, written here so the owner can change it. Shown to: anyone with `FIELD_CREATE` who holds a box or sent a ticket.

## 1. Purpose
The chef de chantier sends the photo of each cash ticket, then hears nothing. He asks by phone what was accepted, and what he still owes at the end of the month.
The home page now answers in one look, and one touch opens the list or the form of a new ticket.

## 2. Rules
- **MA1 — Three numbers, three lists.** Refused and not sent again (« À corriger », in red), waiting for the office, accepted this month. Each number is asked to
  the list it opens (`/terrain` with `source=mine` and `status=TO_FIX`, `PENDING` or `ACCEPTED_MONTH`), so the two never disagree.
- **MA2 — Only mine.** What I wrote and the boxes I hold. A person who checks the tickets of others still reads only their own here.
- **MA3 — « Reste à justifier » = the balance of the box**: money received, less the tickets accepted and paid. Example: 1 000 received, 80 and 150 accepted: 770.
- **MA4 — Tickets on their way are said apart**, never deducted: to check by the office, or accepted with a payment that waits for its visa. In the same example, a ticket
  of 620 sent today: « 620,000 TND de tickets envoyés, pas encore comptés ».
- **MA5 — Count first.** When the holder must count the box (D154), both amounts are absent and the card says « Comptez d'abord la caisse ». A surprise count asked to
  somebody else is not told to the holder, as before (D144).
- **MA6 — No empty card.** No box and no ticket to follow: nothing is shown.

## 3. API and tests
`GET /api/home` → `tickets` (`field/MyTicketsQuery`). `GET /api/field-entries`: two more values of `status` and one of `source`. No table, no right, no migration.
Tests: `field/MyTicketsTest`, `home.spec.ts`. Click budget (DS-03): new ticket = 1 click, a refused ticket and its reason = 1 click.

## 4. Not in this step
An advance given to a person who holds no box (« Avances ouvertes », CB9): it belongs to a third party, and nothing sure links a third party to an account. The name is not
enough to show money, because everyone can change their own name. It needs a link chosen by the office: to decide after the trial.
