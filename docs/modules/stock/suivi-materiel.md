# Spec — Where is the material, and who answers for it (T143)

> **M1 built on 25/12/2026 (T143, D285, V160)**: rules of the code in `../purchase/receptions.md` RC9 to RC14. **Left of M1**: surprise count (MV24), signature drawn on the phone, our own teams as holders, « en trop, à décider », one article counted apart from its family. M2 to M4: plan.
>
> Proposed on 24/12/2026. It answers the owner's words of the same day: « the supply go almost all time to chief de chantier or to subcontractor and
> the subcontractor signs the bon de livraison », « the owner told me always make it enter to stock of company then to site », « 2 subcontractors can work on same task », « make the material related to person and to projects ».
> **Corrected the same day by the study of 26 scenarios** (`suivi-scenarios.md`): MV24 to MV30, MV14, MV15, §4, Q5.
> The screens and the pieces they need: `suivi-ecrans.md`.
> Builds on `sortie.md` (T117), `catalogue.md` (D259, on the branch `feature/item-catalogue`), `../purchase/receptions.md` (D204, D254), `docs/plan-metier/42` §1 and `53` §4. It contains the task T41.

## 1. The answer in short
1. **One question has three parts: where, who, for what.** *Where* is a place (depot, chantier). *Who* is the person or subcontractor who must answer for it. *For what* is the task, and it is optional.
2. **Material belongs to the pair person + chantier, not to the task.** The owner's idea is right. A task shared by two subcontractors cannot say who holds the pipes.
3. **Nothing passes through the depot on paper if the truck did not go there.** The company still sees each purchase enter and leave its books, because its stock is the **sum of all its places**. No extra click.
4. **Only what is worth it is counted.** Expensive, or critical and hard to find: counted one by one. The rest: one press « Tout est conforme ».
5. **Giving is not consuming.** What a subcontractor receives stays ours, in his hands, until it is laid, returned, or lost. The law says the same: he must account for it and give back the rest (§4).

## 2. What HYDRA cannot do today
| Real life | Today |
|---|---|
| 600 m on the note, 593 counted, 5 of them broken | One number, `qty_received` |
| The subcontractor signs the note, far from any store | A delivery must enter a store of the chantier; nobody is named |
| One truck for two subcontractors | One delivery, one place; two exits must be typed after |
| 24 m still in the hands of ST-A | An exit is an end: the material disappears from the stock |
| ST-A lends to ST-B | Not possible |
| Shoring panels come back, or go to another chantier | No return; a transfer has no paper, no state, no « on the road » |

## 3. How other applications solve it
| Application | What it does | What we take | What we leave |
|---|---|---|---|
| [ERPNext](https://docs.frappe.io/erpnext/user/manual/en/manufacturing/subcontracting) | One **warehouse per subcontractor**; « Send to Subcontractor » is a transfer; consumption is taken from it later | The subcontractor is a place that holds our stock | Its manufacturing orders and recipes |
| [Odoo](https://www.odoo.com/documentation/14.0/applications/inventory_and_mrp/manufacturing/management/subcontracting.html) | A « Subcontracting » place; the components **stay valued as our stock** | Same principle | One place for all: per subcontractor it needs manual set-up, according to its forum |
| [Odoo, direct delivery](https://www.odoo.com/documentation/19.0/applications/inventory_and_mrp/manufacturing/subcontracting/subcontracting_dropship.html) | The supplier delivers straight to the subcontractor | Direct delivery is a normal case, not an exception | |
| SAP | Special stock « material provided to vendor » (movements 541 give, 542 return, 543 consume), [followed per subcontractor](https://help.sap.com/saphelp_46c/helpdata/en/2f/690bc4068811d2a6c80000e83235d4/content.htm) | Three acts: give, take back, consume | Its codes and its screens |
| [Procore](https://support.procore.com/products/online/materials-user-guide-with-project-financials/create-a-transfer) | Transfers with a state before and after (acceptable, damaged, unacceptable); [between projects](https://support.procore.com/products/online/materials-user-guide-without-project-financials/create-an-inter-project-transfer), the other project **confirms the arrival** | State, and two hands: who sends, who receives | Its pages do not say how material given to a subcontractor is followed |
| [Indian public works, one client's terms](https://www.bhel.com/sites/default/files/terms-&-conditions-for-issue-of-cement_steel-1433240345.pdf) | A **material account with each bill**: used = given − returned; compared with the theoretical; a tolerance, then a deduction | The account before each payment of the subcontractor | Its rates (cement 1.5 %, bars 3 %, structural steel 4 %): they are that client's, not a Tunisian rule |

None of the pages read says how to divide a task shared by several subcontractors. This part (§5, MV13 to MV16) is our own rule.

## 4. « Always enter it in the company's stock »: what the law says
Read on 24/12/2026. This is not legal advice: the company's accountant confirms.
- **Transport.** Any transport of goods needs an invoice or a document in its place: a **dated** delivery note with the names and addresses of sender and receiver, the nature and the quantity
  ([VAT code, art. 18](https://www.jurisitetunisie.com/tunisie/codes/tva/tva1060.htm)). A [professional article of 2009](https://www.larcf.com/seekrcf/RcfPdf/fich_086_041.pdf) says the administration also wants it between depots and points of sale.
  The text says nothing on depot → chantier. Prudent choice: a paper each time (MV18).
- **Accounts.** Purchases are followed by permanent or by periodic inventory, and a **physical count is made at least once a year** ([NC 04](https://www.procomptable.com/normes/NC04.pdf), §29 to 33). Works in progress of construction contracts are outside this standard (§4).
- **Works in progress.** At closing, an inventory of goods and works is needed; when progress is measured by the costs, **material delivered but not yet installed is left out**, except when made for the contract
  ([NC 09](https://www.procomptable.com/normes/NC09.pdf), §14 and 16).

**None of these texts asks that the truck, or the paper, go through the central depot.** They ask that the purchase be in the company's books, that the road paper be true, and that what is not yet laid be known on 31/12.
The owner's reason is probably this one, and it is met by MV2. A delivery note that says « depot » while the pipes went to the chantier would be false about the place: HYDRA never writes one. If the accountant names another text, MV2 is reviewed.

**Who works with our material must account for it and give back what is left** ([Code des obligations et des contrats, art. 873](https://www.jurisitetunisie.com/tunisie/codes/coc/Coc1132.htm)). A theft does not free him by itself (art. 848), and he may keep the material until he is paid (art. 886). Details: `suivi-scenarios.md` §4.

Not verified: the current amount of the fine for a missing paper (a 2010 blog says 250 dinars), and any newer position of the administration.

## 5. Rules
**Places and holders**
- **MV1 — The stock of the company is the sum of its places**: depot, stores of the chantiers, and what each holder has. A chantier has one store by default, more if the teams are far apart (« Magasin équipe nord »). Several teams of one pipeline share the store of the chantier: this is the « centralised » stock the owner describes.
- **MV2 — « Registre du matériel »**, calculated, never typed: each purchase is one entry in the company, then where it went. A direct delivery reads « Entré le 12/03, livré directement au chantier PRJ-A, reçu par ST-A ». Filters, total, Excel for the accountant.
- **MV3 — A holder is a subcontractor with a contract on the chantier, or one of our teams.** One account per holder **and** chantier: ST-A on two chantiers has two accounts. Six tasks on one chantier: still one account.
- **MV4 — Nobody named = the store of the chantier**, and its site manager answers for it.

**Receiving**
- **MV5 — Three numbers**: written on the note, counted, refused (broken, wrong material). What enters the stock is counted − refused. The gap goes to the buyer as a claim to the supplier, and the invoice is compared with what entered.
- **MV6 — « Tout est conforme »** fills the three numbers in one press. For a material to count (MV9) the person types the counted quantity.
- **MV7 — « Livré où ? »**: store of the chantier (default), a holder, or several. One truck is divided on the same page; the parts must add up to what entered.
- **MV8 — « Reçu et signé par »**: our person, or the subcontractor. If the subcontractor alone signed, the delivery is recorded and the material is in his account, but it says « À confirmer par nous ». The site manager confirms after looking. Until then the invoice of these lines cannot be approved without a written reason. **Why**: he signs for a quantity we pay, that he will use; one signature is not a control. HYDRA accuses nobody.
- **More than ordered is recorded**, « en trop, à décider », instead of being refused: the pipes are there.

**What to count**
- **MV9 — « À compter »** when one is true: the family is marked so (start: tubes, valves, meters, flow limiters, steel); the material is among those that make 80 % of the money bought on the chantier; the buyer marked it « difficile à trouver ». Each article can be forced on or off.
- **MV10 — The rest is not followed in the hands of people.** Bolts, gaskets, sand: an exit to ST-A stays an end, as today (T117).

**The holder's account**
- **MV11 — Giving a followed material is a transfer to the holder**, not an exit. His account: received + lent to him − returned − lent by him − lost = **what he must justify**.
- **MV12 — From hand to hand.** « Prêter à ST-B » from the account of ST-A. Two names, one paper. Without it ST-A looks like a waster and ST-B like a magician (§6).
- **MV13 — The task is asked only as a help** (« pour quel article ? », optional). The account never depends on it.
- **MV14 — Used and laid.** Used = to justify − what is left when counted. Laid = the quantities accepted on site **for this subcontractor** (T114) × the ratio of the article, over all his tasks. Offcuts that cannot be used are typed apart at the count (« chutes »). A gap in the other direction is shown too: it often means that too much work was accepted. Pipe: 1 m for 1 m. The ratio comes from the bordereau or is typed once by the engineer.
- **MV15 — Shared task.** Each subcontractor is compared with his own accepted quantities. When both agree, the site manager types the share of each and the paper with the two signatures. If a quantity is accepted without a name, HYDRA shows **one** result for the task and its subcontractors together, says « quantité sans nom », and proposes no deduction. **It never divides by guess.**
- **MV16 — A common pile stays in the store.** It enters an account only when somebody takes from it.
- **MV17 — Above the tolerance, a person decides**: explain, wait, or charge. The tolerance written in the contract wins, then the one of the family. With none, HYDRA shows the gap and does not judge. A deduction is proposed, never made alone (ST7). If the contract already makes him pay the material (`DEDUCT`), only what he keeps or loses is discussed: **nothing is charged twice**.

- **MV24 — Surprise count.** On each delivery HYDRA picks one cheap line and asks to count it. Nobody knows which one before. The company can switch it off.
- **MV25 — Not more than he needs.** Before giving, HYDRA compares what he holds with what is left to lay in his tasks. More: a warning, not a refusal. The more he holds, the more is lost or kept if a payment is late.
- **MV26 — A forgotten loan.** Same material, same chantier, one above and one under: « Un prêt oublié entre ST-A et ST-B ? ». One press writes it when both agree. **No deduction is proposed while this question is open.**
- **MV27 — Supplied by the client.** Not ours: marked, without value, never sent to another chantier. The same account exists towards the client: received, laid, left. We are the ones who must justify.
- **MV28 — Signed when given.** The name, the date and a signature or the photo of the paper: without proof that he received it, nothing can be asked from him.

**Moving, returning, using again**
- **MV18 — « Bon de sortie » for each move between places**: number, date, from and to with their addresses, driver and vehicle, lines, signatures. Printed or on the phone.
- **MV19 — Two hands.** Sent = « En route », it belongs to no place. The receiver counts; a gap is shown to both. After 3 days without an answer, both are reminded.
- **MV20 — A reusable material** (panels, formwork, pumps, test plugs) has a state on return: good, to repair, out of service. Only « good » is offered to another chantier. What costs much has a number of its own.
- **MV21 — Before buying**, HYDRA says « 40 m disponibles sur PRJ-B, 6 au dépôt ».
- **MV22 — Leaving.** The last payment of a subcontractor, and the closing of a chantier, show what is still in his account. It is a warning that asks a reason, not a wall.
- **MV23 — 31 December**: « Matériel non posé » lists, per chantier, what is bought and not laid, for the accountant.

**Dates and limits**
- **MV29 — Two dates**: the day of the delivery and the day it was typed. A late entry is accepted and says so.
- **MV30 — Before an account is compared, HYDRA says what is missing**: no count, no ratio, quantities without a name, a delivery to confirm. It never shows a gap built on missing data as a result.

**What the company changes itself**: followed families, the 80 %, tolerances, ratios, states, reasons of a refusal, days before a reminder, who confirms, extra stores. Always kept: no deletion, no negative stock, history, separation between companies.

## 6. Test on a real day (invented numbers, run through a small script: it balances)
PEHD pipe for PRJ-A, one task, two subcontractors. The note says 600 m, 593 are counted, 5 are broken: 588 m are good. ST-A takes 300, ST-B 200, the store 88. ST-A lends 24 m to ST-B; ST-B returns 12 m; 60 m go to PRJ-B. Tolerance of this example: 2 %.

| | ST-A | ST-B |
|---|---|---|
| To justify | 300 − 24 = **276** | 200 + 24 − 12 = **212** |
| Left, counted | 24 | 6 |
| Used | **252** | **206** |
| Laid, accepted | 240 | 204 |
| Tolerance | 4.8 | 4.1 |
| Above the tolerance | **7.2 m: ask him** | nothing |

The company at the end: 252 + 206 used, 24 + 6 with the subcontractors, 40 in the store, 60 at PRJ-B = **588**. Without the line of the loan, ST-A would be 31.2 m above and ST-B would have laid 22 m more than he had.

| Other case | Result |
|---|---|
| ST-A alone at the delivery, signs for 100, 92 are there | « À confirmer »; our man counts 92 the next day; claim of 8 to the supplier; ST-A answers for 92 |
| Truck really unloaded at the depot, sent later | Delivery at the depot, then a bon de sortie: two true papers, two true dates |
| Cement given to a subcontractor who must supply it | Charge proposed at the exit, as today |
| Bags stolen in the store | Loss with cause and photo, as today; the store answers, not a subcontractor |
| Return typed twice by a bad network | One return (id of the phone) |

## 7. Who does what
| Role | Act | Clicks |
|---|---|---|
| Site manager | « Recevoir », « Tout est conforme » | 2; plus one number per material to count, plus the holder if direct |
| Site manager | « Donner », « Prêter », « Reprendre » | 3 and the quantity |
| Storekeeper | Bon de sortie, arrival | 3 and the quantity |
| Buyer | Claims to the supplier; « disponible ailleurs » | 0 to see |
| Engineer | Ratio of an article, counting before a payment | once; 1 number per material |
| Accountant | Registre, « Matériel non posé » | 1, Excel |
| Subcontractor | Has no account in HYDRA. Signs the paper or the phone of our man | 0 |

Rights: `STOCK_MOVE` to receive, give, return; new `STOCK_CONFIRM` to confirm a delivery signed by a subcontractor (site manager, project manager), never the person who recorded it when the company has two; amounts only with the rights of the purchases.

## 8. Steps
| Step | Content | Why in this order |
|---|---|---|
| **M1 — T143** | True delivery: three numbers, « Tout est conforme », where and who signed, division of a truck, to confirm, material to count, surprise count, signature, two dates, first form of the holder's account (MV1, MV3 to MV11, MV24, MV28, MV29) | Without a true entry, everything after it is false |
| **M2 — T144** | Give, lend, return, bon de sortie, « En route », states, « disponible ailleurs », supplied by the client (MV12, MV13, MV18 to MV21, MV27) | Uses the holders of M1 |
| **M3 — T41** | Used against laid, ratios, tolerances, forgotten loan, not more than he needs, last payment (MV14 to MV17, MV22, MV25, MV26, MV30) | Needs some weeks of true data |
| **M4 — T145** | Registre, « Matériel non posé », count at the closing, numbered tools (MV2, MV23) | Before the first 31 December in use |

**M1, for who codes it.** Decision D265; the migration takes the next free number on the day of the code. `stock_location.type` gets `HOLDER` with `project_id` and `party_id` (or a team), one active per company, chantier and holder, created by itself at the first use, never listed in « Emplacements ». `bon_livraison_line`: announced, refused, reason; a table for the division of a line. `bon_livraison`: signer, kind of signer, confirmed by and at. Existing deliveries: announced = received, nothing refused, « signataire non dit », nothing to confirm.
The balances stay the sum of `stock_move`: IN goes straight to the place of the holder. Read again before coding, because they read exits or the old cap: `AccountQuery.handed` (ST14 must also see what a holder received, or « Remis à » misses it), `ChargeService`, `SubcontractHome`, the cap « received ≤ ordered », the three-way match, `StockExitQuery`, the cancellation of a delivery (V132). `StockService` does not grow.
The cost of a chantier still comes from the invoice: no move of this document creates a cost.

## 9. Where I disagree, and the risks
- **Do not follow everything per person.** With forty lines on each note, people press « conforme » without looking. That is why MV9 and MV10 exist.
- **Do not attach material to the task as an obligation.** On a trench nobody knows at the delivery which article each pipe will serve. The answers would be invented.
- **The weak point is the counting of what is left** (MV14). If nobody counts before a payment, the account is only a list of notes. Counting three to five materials per subcontractor is enough.
- **The clause still matters.** The law makes him account and give back; it gives neither the tolerance nor the price of the excess. The contract should say them. To be written with a lawyer.
- **An order belongs to one chantier.** A purchase for the depot, for no chantier yet, needs a change of the orders: outside M1.

## 10. Questions to the owner, with the choice taken if there is no answer
| # | Question | By default |
|---|---|---|
| Q1 | To the accountant: which text asks that everything enter the depot first? Is the register of MV2 enough? | MV2 |
| Q2 | Who confirms when the subcontractor signed alone? | Site manager, else project manager |
| Q3 | Are the followed families of MV9 the right ones? Shoring and pumps? | Yes; those in M2 |
| Q4 | Which tolerances does the company accept, per family? | None: the gap is shown, not judged |
| Q5 | Do the contracts already say the tolerance and the price of lost material? | No: HYDRA shows the gap and the text of the law, and proposes no amount |
| Q6 | Does a client sometimes supply the pipes? | Yes: MV27 in M2 |
