# Ten steps to a HYDRA that a company really uses

> 24/12/2026, asked by the owner: « 10 steps, one by one, so that the other account codes it perfectly »; usable in two months (about 24/02/2027); easy to change; any AI must understand it.
> **A proposal: the order waits for the owner's yes.** Task **T153**. Facts read in the code of `feature/paper-to-invoice` (which is `main` `163934cf` + T148).
> Read with [`MONEY-PLAN.md`](../core/MONEY-PLAN.md) (D267) and [`DESIGN-PLAN.md`](../core/DESIGN-PLAN.md) (D266). This page gives the order and what « finished » means; the rules stay in the document of each module. The chain itself was described on 20/12 in [`plan-metier/49`](../plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md).

## 1. The idea: one chain, finished to the end
HYDRA has many parts begun. A company does not use parts, it uses a chain. **One chain, on one chantier, with no Excel beside it:**

```
Chantier ─ Bordereau
   ├─ Buying:   order → delivery → invoice ─────────────┐
   ├─ Subcontractor: contract → material given → attachement → his invoice ─┤→ request → visa by amount → payment → bank
   └─ Client:   attachement → décompte → money received ┘
Every arrow leaves a trace: who, when, which paper.
```

**Agreed with the owner**: stock, subcontractor, attachement, décompte, project and payment are the heart. The rest waits.
**Where the expert disagrees, and why**
1. *« First stock »* → **first the subcontractor's invoice and the payment, then stock.** Material given to a subcontractor can already be deducted, in a simple way. A debt counted twice is worse than a pipe counted late.
2. *« The subcontractor sends his invoice himself »* → **later.** Now the office photographs it (T148) and joins it to his account. His own space is a door to the outside: security, support, a second kind of user. After three subcontractors said they would use it.
3. *« Everything, then use it »* → **real use starts after step 5, not after step 10.** One real month teaches more than five more modules.

## 2. What exists today
| Link of the chain | Today | Missing |
|---|---|---|
| Paper → invoice | Built (T148), not merged | — |
| Contract, attachement, deductions, retention, advance | Built: `subcontract/` | — |
| **Subcontractor's invoice → his attachement** | **Nothing.** An invoice of a subcontractor is an ordinary one: its amount is in « À payer », and the same work is due in his account | Step 2 |
| Request of payment by the chef de projet | Built: he has `CASH_DRAFT` and `CASH_SUBMIT` | He asks from the general form, not from the invoice or the account in one press everywhere |
| Visa by amount | The engine can (`amount_min`, `amount_max`). By default the gérant approves **every** payment; the light circuit up to 1 000 TND exists, switched off | Step 3 |
| One list of what is due | « À payer » and « Tiers » read invoices only, not the subcontractors' accounts | Step 4 |
| Stock given to a subcontractor | An exit « Remis à », deducted when a person decides | What he still holds, returns, true delivery: steps 6, 7 |
| Done on site / due to the subcontractor / billed to the client | Three figures on different pages | One table: step 8 |
| Trace | History of each record; chain order → bank for an order, an invoice, a payment | The chain stops at the contract, the delivery and the ticket: step 9 |

## 3. The ten steps
One step = one branch = one pull request, small enough to be read. Dates are targets, not promises; a step that is late moves the next ones, it is not cut in quality.

| # | Step | Task | Lane | Target |
|---|---|---|---|---|
| 1 | Close what is open | T154 | A | 2 January |
| 2 | The subcontractor's invoice joins his attachement | T155 | A | 9 January |
| 3 | « Demander le paiement », checked on site, visa by amount | T156 | A | 15 January |
| 4 | « À payer »: one list of what is due | T149 | A | 22 January |
| 5 | Ready for a real company: start in one day, data safe | T157 | B | 22 January |
| — | **The real month starts, one chantier, beside the Excel** | T12 | owner | 25 January |
| 6 | True delivery: written, counted, refused, who signed | T143 | B | 31 January |
| 7 | Material in the hands of the subcontractor: give, return, what he holds | T144 | B | 9 February |
| 8 | Three quantities side by side: done, due, billed | T158 | A | 9 February |
| 9 | « Le dossier »: the whole trace on one page | T159 | A | 16 February |
| 10 | Close the real month, correct, decide what comes after | T160 | both | 24 February |

**Two accounts.** Lane A holds the money code (`cash/`, `purchase/`, `subcontract/`, `market/`); lane B holds `stock/`, `opening/`, `imports/`, settings. Never two writers in one folder.
Step 7 touches the account of the subcontractor (one new line): lane B asks lane A before that commit.

---
### Step 1 — Close what is open (T154)
**Why**: four branches finished and not merged are four sources of conflict.
**Do**: owner merges, in this order: `fix/subcontractor-sees-only-his`, `docs/design-plan`, `feature/paper-to-invoice`; then the full server and front tests on `main`, and `FULL-STORY` played once in the browser. Correct only what breaks.
**Done**: `main` green, no open branch older than a week, `TASKS.md` with the true next numbers.
**Not**: no new feature.

### Step 2 — The subcontractor's invoice joins his attachement (T155)
**Why**: today the same debt can be read twice: 34 000 in his account, and 34 000 in « À payer » once his invoice is typed. Somebody can pay it twice.
**Rules to write** in `docs/modules/subcontract/facture-du-sous-traitant.md`:
- FS1: an invoice whose supplier has a contract on this chantier asks « Pour quelle situation ? », and proposes the validated attachements not yet invoiced. One press.
- FS2: **the account says what is due; the invoice proves it.** An invoice joined to an attachement never adds a debt.
- FS3: invoice different from the attachement: both amounts and the difference are shown; above the limit of the company a reason is asked, as for an order.
- FS4: attachement without invoice = « Facture à recevoir »: said on the account; the company chooses *say*, *ask a reason* or *block* before paying. Default: say.
- FS5: an invoice for something else (rent of a machine, material he sold us) stays an ordinary invoice: « Autre chose ».
- FS6: a payment of the account settles the joined invoice in the same act, oldest first; the retention stays due on the account and is never « late ».
**Back**: a link table invoice ↔ attachement (one invoice may cover two), read by `AccountQuery` and by `facture_balance` readers. **First write the test that shows the double count**, on `À payer`, « Tiers », forecast and « Coûts ».
**Screens**: a question on the invoice form; a column « Facture » in the tab « Attachements »; « Facture à recevoir » on the account.
**Done**: contract → attachement 34 000 → invoice 34 000 → payment: every page says one debt, then zero. Tests: more, less, two situations in one invoice, invoice before the attachement, cancelled invoice, starting position (T55).
- FS7: many small subcontractors give no invoice. That is a normal case, not an error: « Pas de facture » with its reason, written on the payment.

**For the accountant**: H-15, K-22 (withholding); what paper replaces the invoice when there is none. Without the answer HYDRA says « retenue non calculée », it invents no rate.

### Step 3 — « Demander le paiement », checked on site, visa by amount (T156)
**Why**: the owner's words: the request comes from the chef de projet or who is concerned, then the people of the payment, then the gérant according to the amount.
**Rules** in `docs/modules/cash/demander-un-paiement.md`:
- DP-A: one button « Demander le paiement » on an invoice, a subcontractor's account and « À payer ». Amount, person, chantier and paper are already there. It opens the one money form (never a second one).
- DP-B: **four acts**: ask → « service fait » (the work or the goods are there, said by the chantier) → finance checks → the gérant from the limit. One person may hold two acts in a small company; HYDRA writes it on the paper.
- DP-C: three ready circuits, chosen by one press in « Réglages »: *Souple*, *Équilibrée* (default proposed), *Stricte*. Each says its limits; each limit can be changed.
- DP-D: before saving, the setting says its effect: « 6 paiements du mois dernier auraient demandé le gérant » (DP-29 of the design plan).
- DP-E: ten payments of 900 to one person are not ten small ones: the limit looks at the total to the same supplier and chantier over 30 days. This rule exists (D138): reuse it, never a second one.
- DP-F: a running request keeps its circuit (D244). Nobody approves their own request, except the gérant, written.
**Back**: the engine `process/` only, never a second one; models as data. **Screens**: three cards in Réglages, the request with its four acts and names.
**Done**: the same payment of 800, 4 000 and 40 000 goes to the right people in the three circuits; a refused one comes back to who asked, with the reason.
**Owner decides**: the limits of *Équilibrée*. Proposal: up to 1 000 finance alone, up to 10 000 chef de projet + finance, above the gérant too.

### Step 4 — « À payer »: one list of what is due (T149)
Specified in the money plan: MP-05, MP-06, §6. Invoices and subcontractors first, « On nous doit » shows the client's décomptes.
**Depends on** step 2 (without it the list would double the debts).
**Done**: « À payer », « Tiers », forecast and home give the same total, to the millime, in one automatic test.

### Step 5 — Ready for a real company (T157)
**Why**: a good program that takes two weeks to start is not used.
**Do**: a page « Mise en route » with six lines, each with its state: company and rates; people and roles; bank accounts and boxes with their balance of the day; chantier and bordereau; contracts already running (T55, exists); suppliers (import). It links pages that exist; new code only where a line has none.
A backup restored once for real. An empty company and one filled with invented data, to learn.
**Owner**: O6 agreement, O9 private repository (with O10 before), O12 lawyer and INPDP. **No real data before these three.** They take weeks: start today.
**Done**: a person who never saw HYDRA starts an invented company in one day, watched, without help from us.

### Step 6 — True delivery (T143)
Specified: `docs/modules/stock/suivi-materiel.md`, `suivi-ecrans.md`, D265. Written on the paper, counted, refused; who signed; straight to a subcontractor; one truck divided.
**The owner's go is still needed**: they said « don't code yet ». The invoice is then compared with the quantity **accepted**.

### Step 7 — Material in the hands of the subcontractor (T144)
Specified in the same documents. To keep for this step: give, return, « Entre ses mains » (given − returned − laid), one line in his account before each payment. Lending between subcontractors and reusable material wait.
**Done**: 600 m given, 540 laid, 40 returned: 20 to explain, shown before his payment. Never deducted alone (ST7).

### Step 8 — Three quantities side by side (T158)
**Why**: here a company loses money without seeing it: it pays the subcontractor 1 000 m and bills the client 900.
**Do**: on the page of an article and as a tab of the chantier, one table: **bordereau · done on site · due to subcontractors · billed to the client**, with the gaps. The figures exist (`SiteWorkQuery`, `AccountQuery`, `MarketQuery`): **read, never stored**.
**Rules**: a gap has words (« payé au sous-traitant, pas facturé au client : 100 ml »), one press opens the draft décompte or the attachement. Prices only for who has the right.
**Done**: the total of each column equals the page it comes from, in one test.

### Step 9 — « Le dossier »: the whole trace on one page (T159)
**Do**: the chain (`cash/chain`, D201) also from a contract, an attachement, a delivery, a site paper and a ticket. Each step: who, when, which paper, how long it waited. A PDF « Dossier de paiement » with its papers, for the accountant or a control.
A monthly list for the gérant: one person who did two acts, payment without paper, limit changed, entry corrected.
**Rules**: CH5 (a step without the right is absent), CH6 (reads only). Nothing is erased: a correction is a new entry.
**Done**: from any amount of the bank to the photo of the paper in three presses.

### Step 10 — Close the real month (T160)
Close the month in HYDRA and in the Excel: each difference has a name. Correct what blocked people, **the most frequent first**. Time the five tasks of `plan-metier/51` F with three people.
**Done**: a month closed with the same totals; the owner decides with facts: next company, or one more month.

## 4. What waits, on purpose
Space of the subcontractor · tenders · drawing of the network · catalogue C2 and C3 · merging of pages (design steps 4, 5) · salaries and taxes as papers (T151) · export and electronic invoice (T152) · several circuits in parallel (T106, other steps).
The law may bring one of them forward (electronic invoice, withholding): the accountant's answer decides, not we.

## 5. How any AI continues this work
1. `AGENTS.md`, then `TASKS.md`, then **this page: take the first step that is not done** in your lane.
2. Write the document of the step first, in the words of `docs/product/MODULE-SPEC-TEMPLATE.md`: why, rules with a number, screens, tests, open questions. The owner says go. Then code.
3. **Same recipe for each step**: a failing test that shows the problem → rules → server → screens → real app with invented data at 390 and 1280 px, one person per role → documents → branch pushed.
4. **Easy to change**: a limit, a list, a word or a right is a setting with a default, never a number in the code. A figure is calculated in one place and read elsewhere. Use the pieces of `shared/`.
5. **Finished** means the ten points: its « Done » is true · refused rights tested · wrong case tested, not only the good one · same figure on every page · phone · French words · history shows it · setting with its default · module README, `MAP.md`, `ACCESS-MATRIX.md` updated · handoff note in `TASKS.md`.
6. A new idea during a step goes in §4, not in the step.

## 6. Decisions for the owner
| # | Question | Recommended |
|---|---|---|
| 1 | This order, with money before stock | Yes |
| 2 | Real use from step 5, on one chantier | Yes |
| 3 | The subcontractor's own space after the real month | Yes |
| 4 | Do your subcontractors give an invoice: always, sometimes, never? (open since `plan-metier/49` §« questions », 2) | Say « Facture à recevoir », never block, until you answer |
| 5 | Limits of *Équilibrée*: 1 000 and 10 000 TND | Yes to start; changed in Réglages |

## 7. What is not known
- No real month has run in HYDRA; the order comes from the code and from what the owner told, not from watching people work.
- The double debt of step 2 was read in the code, not yet shown by a test: this is why its first act is that test.
- The dates suppose two accounts at work and the owner merging within a day or two.
