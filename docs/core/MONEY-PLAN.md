# Money plan: one truth, every role has its part

> 24/12/2026. Asked by the owner: money first, a part for each role, one source of truth, data ready for the future.
> **Approved by the owner on 24/12/2026: the four decisions of §8 (D267).** Nothing of it is coded yet. Task **T147**. Model to press: [`maquette/plan-argent.html`](maquette/plan-argent.html).
> Read with [`QUI-FAIT-FOI.md`](../modules/cash/QUI-FAIT-FOI.md) (which figure is true today) and [`DESIGN-PLAN.md`](DESIGN-PLAN.md). Checked in the code of `163934cf`.

## 1. In short
1. **The money that moves already has one truth.** One table (`cash_movement`), balances always calculated, the bank wins. Do not rebuild it.
2. **The two ends are still open.** At the start, a paper photographed is filed and creates nothing: somebody types it again. In the middle, what we owe is read in several places.
3. So the plan is two pieces, not a new system: **one door for papers** and **one list of what is due**.
4. **Everybody may hand in a paper; few may decide.** Handing in, checking, approving and paying are four acts, and one person never does them all alone.

## 2. The five books
« One place » does not mean one big table. It means each fact has **one** book, and every page reads it.

| Book | Question | Lives in | Today |
|---|---|---|---|
| 1 Papers | What proves it? | `document`, handed in by `site_entry` (kind `PAPER`) | **Half.** See gaps 1 to 3 |
| 2 Promises | What did we agree? | Order, subcontract, client market | Good |
| 3 Debts | Who owes whom, until when? | Invoice, subcontractor's account, client décompte, open advance | **Each correct, never together.** Gaps 4 and 5 |
| 4 Movements | What moved? | `cash_movement` | Good: one table; four writers, each with its reason (form, bank line, cash gap, correction) |
| 5 Bank | Did it really happen? | `bank_line`, matched | Good |

Balances, costs, margin and forecast are **not** books. They are calculated from the five, never typed, never stored.

| # | Gap found in the code | Effect |
|---|---|---|
| 1 | « Classer » on a photographed invoice only marks it as filed (`SiteEntryService.accept`; the screen says so) | Finance types the invoice elsewhere; no link between the two |
| 2 | Quality, HSE, document control, management and the outside accountant have no `FIELD_CREATE` | They cannot hand in a paper; it goes by WhatsApp |
| 3 | Seven links to a document have no foreign key: order, delivery, invoice, payment papers, two of stock, bordereau | A link can break without a word |
| 4 | The forecast reads invoices, client money, taxes and lines typed by hand, not the subcontractors' accounts | The low point looks better than it is |
| 5 | Loans, cautions, partner money: only a label on the movement, no « what is left » outside the current account | Nobody chases the money to come back |
| 6 | Salaries and taxes are a reason, never a paper with a debt | « Paid with a document » can never be 100 % |

## 3. How others do it, and what we keep
| Practice | Source | For HYDRA |
|---|---|---|
| A posted entry never changes; a mistake is corrected by a new entry | [1] | Already done (« Contre-passer ») |
| Every movement names where it leaves and where it arrives | [1] | Already done for our accounts (`cash_pot_leg`) |
| Capture, link to job and order, compare, approve, pay | [2] | Same order. We miss the link after the capture |
| Receipts come by photo, upload or e-mail, then are checked | [3] | Photo and upload now; e-mail later. **No automatic reading** (D160): a person types |
| Custody, writing and approval in different hands; the owner reviews if the team is small | [4] | §5, with the rule for a company of three |
| Papers and vouchers kept at least ten years (law 96-112, art. 25) | [5] | Nothing is deleted. The start of the ten years: accountant |

**Refused now: full double-entry accounting.** It asks for a chart of accounts and an accountant's choices, and nobody on site would understand it.
The five books hold what an accountant needs; step 5 exports it. Two accountings in two programs would be two truths.

## 4. The rules
| Rule | Content | Check |
|---|---|---|
| MP-01 | A fact is typed once, in its book. A page that needs it reads it | Review |
| MP-02 | A paper ends as something: an invoice, a delivery, a ticket, a proof, or « refused » with a reason. « Filed » alone is only for a paper without money | Test |
| MP-03 | Whoever hands in a paper sees what it became | Test |
| MP-04 | Handing in never moves money, stock or a debt | Test (exists for site entries, R1) |
| MP-05 | What is due is calculated from books 1 to 4 in **one** view; « À payer », forecast, « Tiers » and home read that view | Test: same total on four pages |
| MP-06 | Each amount opens on « D'où vient ce chiffre » | Review |
| MP-07 | The same file, or same supplier and same number: HYDRA shows the first one before saving | Test |
| MP-08 | A salary or a tax paper is read only by who has the right of money of the company, even by the chief of the site | Test |
| MP-09 | Every fact keeps: when it happened, when it was typed, by whom, from where (photo, hand, file), chantier, third party, proof | Test |
| MP-10 | HYDRA proposes, a person decides. Which limit, which role, which list: the company changes them | Review |

## 5. The part of each role
Rights read in the database of `main`. **Bold** = to add. Every line is a default that the company changes in « Rôles et accès ».

| Role | Hands in | Decides | Sees of the money |
|---|---|---|---|
| Gérant | Anything | Large payments, gaps, contracts, month | Everything |
| Direction | **Papers** | Closes the month | Everything, without paying |
| Finance | Invoices, payments, bank file | Checks papers, prepares payments | Everything of the company |
| Outside accountant | **Tax papers** | Nothing | Reads bank, invoices, costs; **export** |
| Chef de projet | Requests, situations | Subcontractor's work, client décompte | Costs and payments of their chantiers |
| Conducteur | Requests, site tickets | Prepares quantities, checks site entries | The same, their chantiers |
| Achats | Orders, supplier invoices | Supplier and price | Orders and invoices; not the accounts |
| Bureau | Any paper received | Nothing | Orders |
| Métreur | Quantities | Prepares attachments | Contracts and markets, not payments |
| Chef de chantier | Tickets, deliveries, papers | Nothing | Their cash box only |
| Magasinier | Deliveries, papers | Quantity received | No prices |
| Ingénieur | Works, papers | Nothing | None |
| Qualité, HSE | **Papers** (laboratory, equipment) | Nothing | None; only what their papers became |
| Document control | **Papers** | Files the papers without money | None |
| Sous-traitant | Later, in a separate space: their invoice | Accepts or disputes | Their own contract only (DP-23) |

**Four acts, never one person alone**: hand in → check → approve → pay; then the bank confirms. In a company of three, one person may do two acts;
HYDRA writes it on the paper and the gérant reads the list once a month. It never blocks the work for that.

## 6. The design
| Screen | Who | Main act | Level |
|---|---|---|---|
| **« Déposer un papier »**, a button on the home page and the phone | Everybody except the subcontractor | Photo, kind, send: three presses, nothing to type | — |
| **« Papiers à classer »**, a view of « Demandes » | Finance, buyer | Photo on the left, four fields on the right: « Créer la facture » | Work |
| **« À payer »** with two sides: « On doit », « On nous doit » | Finance, gérant | « Demander le paiement » or « Relancer » | List |
| **« Le dossier »**: paper → order → invoice → visa → payment → bank | Who has the right of each step | The next act | Record |

No new page in the menu (DP-02): one button, one view, one page that grows. Three states of a paper, each with icon and word: « À classer », « Classé : facture F-118 », « Refusé : illisible ».
A figure not known is « — » with its reason, never 0. On a phone, photo and fields are one above the other.

## 7. Order
One step, one branch. One account at a time on the money code.

| Step | Content | Task | When |
|---|---|---|---|
| 1 | **A paper becomes something**: from the photo to the invoice, with the link; right « Déposer un papier » for the roles of §5; « ce qu'il est devenu »; foreign keys, after counting the broken links | T148 | **Before the trial**: papers handed in without the link can only be joined by hand afterwards |
| 2 | **One list of what is due**: invoices and subcontractors first; the forecast reads it | T149 | Before the trial if step 1 is finished |
| 3 | « On nous doit »: client, guarantee, caution, loan, partner | T150 | After one real month |
| 4 | Salaries and taxes as papers with a debt | T151 | After the accountant's answers |
| 5 | Export for the accountant; electronic invoices (`plan-metier/45`) | T152 | After the accountant's answers |

**Ready for the future without building it**: step 1 keeps the facts of MP-09 on each paper. That is what electronic invoices, an accounting export and price studies need. What was not written the day it happened cannot be found again.

## 8. Decisions
| # | Decision | Answer of the owner, 24/12/2026 |
|---|---|---|
| 1 | Every employee may hand in a paper, on their chantiers; only the roles of §5 check it | Yes |
| 2 | Keep the present books and add the two missing pieces; no double-entry accounting inside HYDRA now | Yes |
| 3 | « À payer » shows both sides: « On doit » and « On nous doit » | Yes |
| 4 | Step 1 before the trial; steps 3 to 5 wait for real use and the accountant | Yes |

**For the accountant**: the start of the ten years; is a photo enough or must the paper be kept; salary papers in HYDRA or not; the format of the export; are our works « services » for electronic invoices (`plan-metier/45`, Q-FA1).

## 9. How we know it works
- A paper handed in at 10:00 is an invoice or a refusal two working days later: share per month, our target 9 of 10.
- « À payer », forecast and « Tiers » give the same total, to the millime (automatic test).
- Finance types an invoice from the photo faster than today from WhatsApp, measured with one person.

**What is not known**: no real month has run in HYDRA. The gaps of §2 come from the code, not from watching people work.

## Sources
[1] [Immutable ledger, Modern Treasury](https://www.moderntreasury.com/journal/enforcing-immutability-in-your-double-entry-ledger) (a seller of ledgers; read as a search summary) ·
[2] [Payables in construction, ApprovalMax](https://blog.approvalmax.com/accounts-payable-in-construction) and [Medius](https://www.medius.com/blog/accounts-payable-software-for-construction-companies/) (sellers, summaries) ·
[3] [Expenses, Odoo](https://www.odoo.com/documentation/18.0/applications/finance/expenses/log_expenses.html) ·
[4] [Separation of duties, Weaver](https://weaver.com/resources/divide-and-conquer-risks-segregation-duties-small-businesses/) (summary) ·
[5] [Law 96-112, text on the CMF site](https://www.cmf.tn/sites/default/files/pdfs/reglementation/textes-reference/loi_96-112_301296_fr.pdf) (article 25 read as a summary: confirm with the accountant)
