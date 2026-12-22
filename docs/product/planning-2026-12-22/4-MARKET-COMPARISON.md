# 4 — HYDRA compared with construction software

Date: 22/12/2026. Code read on `main` at `7febb6e`; application run on demo data at 1440 px (gérant) and 390 px (site user).
The products were read about, not used.

**HYDRA is stronger than the well-known products on cash control for a Tunisian company, and weaker on everything visual and
on site**: no planning, no plans, no offline work, almost no direct manipulation. Its biggest gap is not design: no real
project has used it yet.

## Against real products

Site tools (Procore, Fieldwire, Autodesk) are strong on plans and tasks. French BTP ERPs (Graneet, iXBAT, Kalitics) are strong
on situations and margin. HYDRA belongs to the second group, so the one to beat is Graneet, not Procore.

| Subject | HYDRA today | Best real example | Who is ahead |
|---|---|---|---|
| Cash boxes, tickets, blind count, bank matching | All built, with proof for each balance | None of the pages read describes site cash boxes | HYDRA |
| Order, delivery, invoice compared | Per line, warns or blocks | [Kojo](https://prnewswire.com/news-releases/construction-procurement-platform-kojo-adds-automated-invoice-matching-301764535.html), same three-way match; says it found mistakes on 27 % of invoices | Equal on the rule, Kojo in real use |
| Décompte, retenue, sous-traitants | Built, with Tunisian rules | [iXBAT](https://www.lafabriquedunet.fr/logiciels/gestion/erp/erp-btp-batiment): retenue, révision, avance, direct payment | Equal; iXBAT adds price revision |
| Margin and cash on one screen | Dashboard and 13-week forecast, mostly tables | [Graneet](https://www.graneet.com): cash, margin per site, alert when a margin falls | Graneet on reading speed |
| Tender and pricing | Excel bordereau import built; pricing is a written spec | Graneet imports the bill of quantities (DPGF) | Graneet |
| Tasks and planning | A list of signalements; no board, no calendar | [Fieldwire](https://connecteam.com/reviews/fieldwire/): board, Gantt, calendar | Fieldwire |
| Plans and drawings | Stored as files | Fieldwire: markup on the plan, old versions marked | Fieldwire |
| Phone without network | Needs the network | Fieldwire stores the project on the phone, syncs later | Fieldwire |
| Learning effort | Not measured | [G2 ease of use](https://www.g2.com/compare/fieldwire-by-hilti-vs-procore-vs-autodesk-forma-formerly-autodesk-construction-cloud): Fieldwire 8.8, Procore 8.6, Autodesk 8.1 | Unknown |
| Price | Not set | Fieldwire $39 to $89 per user per month, billed yearly; Procore on request | Open |

**The lesson from the big ones.** Procore's top complaints on G2 are « Hard-To-Find Tools » and « Steep Learning Curve ».
[Buildertrend](https://www.softwareadvice.com/construction/buildertrend-profile/vs/procore/) reviewers name an unintuitive
interface and slow performance. HYDRA is heading the same way: its Argent menu already has 17 pages.

## UI and UX weaknesses, ranked

1. **One money total is wrong.** « Vue d'ensemble » (`cash-hub.component.ts`) loads the balance of the first three accounts, then totals all of them. *Corrected in PR #156.*
2. **Argent has 17 pages**: eight tabs, then nine under « Plus ». Four of them show balances.
3. **The forecast has no picture.** The lowest week, the thing the gérant needs, is one row among thirteen.
4. **Nothing can be moved.** Drag and drop exists only in the file field.
5. **Lists open empty.** Factures opens on « Brouillon » with 0 lines while validated invoices exist. *In PR #156.*
6. **Two designs in one application**: gradients in 15 files, green tabs beside blue ones, 139 different colour codes.
7. **The chantier page opens on folders**, before progress, money or problems.
8. **Filters take three rows** before the first line of data on Commandes and Factures.
9. **The phone face is a small office**: four good buttons, then 30 pages and no work without network.
10. **Technical words reach the user** in the Journal, and « Sous-traitants » also lists suppliers and the client. *In PR #156.*

## System design weaknesses

The core is sound: one server, one database, company isolation in the database, a history of every change, posted money that
cannot be edited. Keep that shape; microservices would only add cost. The weak points are around it:

1. **No real use yet.** The trial waits for O6 and O9. Every other point is a guess until then.
2. **Hosting is not ready for real money**: see documents [2](2-TO-ONE-REAL-SITE.md) and [3](3-HOSTING-TUNISIA.md).
3. **HYDRA never acts alone.** No scheduled job: no reminder before a due date, no escalation of a late visa.
4. **Events are recorded, almost nobody listens.** Published in 14 places, one listener. Notifications and checks should plug in there.
5. **Two very large classes**, `ProcessService` (3,334 lines) and `CashService` (2,206). When to split them: PR #160 (D184).
6. **Module borders are not enforced.** Six pairs of modules depend on each other both ways.
7. **A repeated send on a weak network can create a second payment request.** No request key was found on creation.
8. **Failures are invisible.** A health address exists, but no error tracking or performance measures.
9. **The front copies the server's models by hand**, and the first load is 631 kB for a limit of 500 kB.

## Drag and drop

Useful only where moving something is the work itself.

| Place | Gesture | Why it helps |
|---|---|---|
| Prévision | Drag a payment to another week; the balance recalculates at once | The gérant sees which payment to delay before the account runs low |
| Banque | Drag a bank line onto the payment that explains it | HYDRA highlights the match and names its rule, with no AI (D160) |
| Payer | Drag an invoice to the next step, or drop its PDF on the card | The work left is visible at a glance |
| Chantier planning (later) | Drag a task bar to a new date | Needs the planning module first |

**Three rules for money**
- A drag may prepare or propose. **It never posts money**: « Payé » refuses the card, because only the bank statement proves a payment.
- Every drag has a button that does the same ([WCAG 2.5.7](https://www.w3.org/WAI/WCAG22/Understanding/dragging-movements)).
- Every move offers « Annuler » for a few seconds, instead of asking « are you sure? » before.

A clickable demo of the first three places was made for the owner, on invented data. In its Prévision, each week is a bar, the
lowest week is red, and the payments are cards under their week that can be dragged to another one.

## Animation, menu and colour

**Animation** explains what changed, then stops. [Material Design](https://m1.material.io/motion/duration-easing.html) gives 150
to 200 ms on a computer.

| Use | Avoid |
|---|---|
| Card slides to its new place, 200 ms | Page introductions, bouncing, moving backgrounds |
| Side panel slides in, 220 ms | Numbers that count up: the person waits to read the amount |
| Bars change height when the forecast changes | Animation on lists used all day |
| Grey shape of the list while it loads (exists) | Any motion when the computer asks for less motion |

No paid library: plain CSS replaces Angular's old animation package, [deprecated since 20.2](https://angular.dev/guide/animations/migration). The drag tools are in Angular CDK, already installed.

**Menu**
- Group Argent's 17 pages by moment: **Chaque jour**, **Contrôler**, **Décider**. Merge the four balance pages.
- Show search and two filters; put the rest under one « Filtres » button.
- Open a row in a side panel, so the list stays in place.

**Colour.** Keep the blue and the four state colours; the problem is the old pages that ignore them.

**Instagram-style designs.** Take the spacing, large numbers and clear cards. Leave glass effects, soft shadows and decorative
charts: pale shadow styles make buttons [hard to recognise on low-quality phone screens](https://builtin.com/articles/neumorphism-accessibility).
The home page stays the same for everyone, as `docs/core/FRONT-V2.md` already says.

## Proposed order

1. Correct what misleads (PR #156).
2. Prepare the trial (document 2), with error tracking and protection against a double send.
3. Prévision with a chart and drag. It posts no money. Document 1 places it after the trial; the owner decides.
4. Argent menu in three groups, balance pages merged, side panel, folded filters.
5. Reminders and notifications on the existing events.
6. Bank matching by drag, then the Payer board.
7. After the trial month: offline work on site, then planning.

Steps 3, 4 and 6 fit inside T22, so they add no new project.
