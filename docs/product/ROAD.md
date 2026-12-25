# Twenty steps to a HYDRA that a company really uses

> **Steps 1 to 20 are merged (25/12/2026). What comes next: [`ROAD-2.md`](ROAD-2.md).**

> 24/12/2026. **The order of the first ten was approved by the owner the same day (D269)**; they then asked for workers, machines, chef d'équipe, requests that climb, and all the money of the subcontractor. This page puts them in, in the same order. **The owner then said yes to steps 5, 6, 7, 9 and 10 (D270).** Steps 11 to 20 of the added ones wait for a yes.
> Usable in two months (about 24/02/2027); easy to change; any AI must understand it. Task **T153**.
> Read with [`argent-du-sous-traitant.md`](../modules/subcontract/argent-du-sous-traitant.md) (T161, why and rules AS, OM, DM, VA), [`MONEY-PLAN.md`](../core/MONEY-PLAN.md) (D267), [`DESIGN-PLAN.md`](../core/DESIGN-PLAN.md) (D266). The chain was first described in [`plan-metier/49`](../plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md).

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
3. *« Everything, then use it »* → **real use starts after step 8, not after step 20.** One real month teaches more than ten more modules.

## 2. What exists today
| Link of the chain | Today | Missing |
|---|---|---|
| Paper → invoice | Built (T148), not merged | — |
| Contract, attachement, deductions, retention, advance | Built: `subcontract/` | — |
| **Subcontractor's invoice → his attachement** | **Nothing.** An invoice of a subcontractor is an ordinary one: its amount is in « À payer », and the same work is due in his account | Step 2 |
| Request of payment by the chef de projet | Built: he has `CASH_DRAFT` and `CASH_SUBMIT` | He asks from the general form, not from the invoice or the account in one press everywhere |
| Visa by amount | The engine can (`amount_min`, `amount_max`). By default the gérant approves **every** payment; the light circuit up to 1 000 TND exists, switched off | Step 3 |
| One list of what is due | « À payer » and « Tiers » read invoices only, not the subcontractors' accounts | Step 4 |
| Stock given to a subcontractor | An exit « Remis à », deducted when a person decides | What he still holds, returns, true delivery: steps 13, 14 |
| Done on site / due to the subcontractor / billed to the client | Three figures on different pages | One table: step 19 |
| Trace | History of each record; chain order → bank for an order, an invoice, a payment | The chain stops at the contract, the delivery and the ticket: step 20 |
| Chef d'équipe | No ready role; a duplicated role sees **every** chantier (`RoleService`) | Steps 1 and 5 |
| « J'ai besoin de… » | Only money, from the phone (T130) | Steps 6, 7 |
| Our machine or our people lent to the subcontractor; advance repaid little by little | Nothing | Steps 9 to 12 |
| Trades and machines | Names, cost of an hour, sheet of the day | For whom, driver, breakdown, invoice of the renter: steps 12, 17, 18 |

## 3. The twenty steps
One step = one branch = one pull request, small enough to be read. Dates are targets, not promises; a late step moves the next ones, it is not cut in quality.

| # | Step | Task | Lane | Target |
|---|---|---|---|---|
| | **Block A. The base, before a real company** | | | |
| 1 | Close what is open; a new role sees only its chantiers | T154 | A | 2 January |
| 2 | The subcontractor's invoice joins his attachement | T155 | A | 8 January |
| 3 | « Demander le paiement », « service fait », visa by amount | T156 | A | 13 January |
| 4 | « À payer »: one list of what is due | T149 | A | 19 January |
| 5 | Chef d'équipe: his role, his team, his screen | T162 | B | 8 January |
| 6 | A circuit that fits each company: levels passed over, automatic, hybrid, manual | T163 | B | 16 January |
| 7 | « J'ai besoin de… »: the request that climbs | T164 | B | 24 January |
| 8 | Ready for a real company: three sizes, start in one day, data safe | T157 | B | 30 January |
| | **The real month starts: one chantier, beside the Excel** | T12 | owner | 1 February |
| | **Block B. All the money of the subcontractor, during the real month** | | | |
| 9 | The contract says who brings what, and at which price | T165 | A | 4 February |
| 10 | The papers of the law, asked before paying | T166 | A | 7 February |
| 11 | The advance, repaid little by little | T167 | A | 11 February |
| 12 | Our machines and our people lent to him | T168 | A | 16 February |
| 13 | True delivery: written, counted, refused, who signed | T143 | B | 11 February |
| 14 | Material in his hands: given, returned, what he holds | T144 | B | 20 February |
| 15 | « Relevé »: he says yes or contests before each payment | T169 | A | 21 February |
| 16 | Close the real month, correct the most frequent first | T160 | both | 28 February |
| | **Block C. See where money is won and lost, after the real month** | | | |
| 17 | Workers by trade: hours and cost per work | T170 | B | March |
| 18 | Machines, driver, mechanic, hired machine against its invoice | T171 | B | March |
| 19 | Three quantities side by side: done, due, billed | T158 | A | March |
| 20 | « Le dossier »: the whole trace on one page | T159 | A | March |

**What « two months » means.** Twenty steps do not fit well in two months. Steps 1 to 8 do: that is when a real company can work in HYDRA. Block B is built beside the real month and block C after it. If time is short, block C moves; **block A is never shortened**.

**Two accounts.** Lane A holds the money code (`cash/`, `purchase/`, `subcontract/`, `market/`); lane B holds `role/`, `process/`, `field/`, `stock/`, settings. Never two writers in one folder.
Step 3 uses the present engine (`process/`) and does not change it; step 6 changes it. Step 14 adds one line in the account of the subcontractor: lane B asks lane A before that commit.

---
### Step 1 — Close what is open (T154)
> Built on 24/12/2026, branch `fix/role-scope`, D271 and D272.
**Why**: five branches finished and not merged are five sources of conflict.
**Do**: owner merges, in this order: PR 266, 267 and 268 are merged; then PR 269 (this plan), then PR 270 (the paper, V147); then the full server and front tests on `main`, and `FULL-STORY` played once in the browser. Correct only what breaks.
**Done**: `main` green, no open branch older than a week, `TASKS.md` with the true next numbers.
**Not**: no new feature.
**Also, first of all**: a role created or duplicated takes the scope of its source, and the screen of a role shows and changes « toute la société / chantiers affectés ». Today it is always the whole company. With the test of a person who must not see another chantier; list the existing roles for the gérant to check, change none alone.

### Step 2 — The subcontractor's invoice joins his attachement (T155)
> Built on 24/12/2026, branch `feature/subcontractor-invoice`, D273, V148.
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
> Built on 25/12/2026, branch `feature/ask-payment`, D274, V149.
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
> Built on 25/12/2026, branch `feature/to-pay`, D275, V150.
Specified in the money plan: MP-05, MP-06, §6. Invoices and subcontractors first, « On nous doit » shows the client's décomptes.
**Depends on** step 2 (without it the list would double the debts).
**Done**: « À payer », « Tiers », forecast and home give the same total, to the millime, in one automatic test.

### Step 5 — Chef d'équipe: his role, his team, his screen (T162)
> Built on 25/12/2026, branch `feature/team-leader`, D276, V151. « J'ai besoin de » comes with step 7.
**Why**: he knows the truth first, and he does not exist in HYDRA.
**Do**: ready role « Chef d'équipe » (assigned chantiers only): sheet of the day, papers, his requests, his box if he has one; no price, no amount of others. A team = a name, a chef, trades with numbers; it fills the sheet of the day. On a chantier: who is chef d'équipe, chef de chantier, chef de projet, with a replacement; **a place may stay empty**.
**Screen**: four big buttons, photo first (DP-25): « La journée », « J'ai besoin de », « Déposer un papier », « Problème ».
**Rules**: OM1, OM2. **Done**: two chefs d'équipe on two chantiers never see each other's; the day is written in under two minutes on a phone.

### Step 6 — A circuit that fits each company (T163)
> Built on 25/12/2026, branch `feature/circuit-by-size`, D277, V152. For orders; payments have theirs since step 3, the requests of the site come with step 7.
**Why**: a company of 3 and a company of 60 do not have the same levels.
**Do**, in the one engine: a level nobody holds is passed over and written (DM2); « stops at the first who may decide » (DM1); per kind, the way *automatic · hybrid · manual* (VA1 to VA6); reminder → replacement → level above (DM6).
**Screens**: three cards *Petite · Moyenne · Structurée*, then « Personnaliser »; a drawing of the chain with the real names; « Essayer » with an invented request.
**Rules**: a running request keeps its circuit (D244); money never leaves automatically; the last visa is never passed over.
**Done**: one test per size, with the same request of 600 m of pipe; one test where the only approver is the asker; one test where nobody holds the last visa: it waits and says so.

### Step 7 — « J'ai besoin de… »: the request that climbs (T164)
**Do**: one form (photo or voice, what, how much, for when, for whom), five kinds; DM3 to DM7. Material ends as an exit, a transfer or an order; money uses the request that exists (T130), not a second one; machine and people end on the sheet of the day.
**HYDRA answers first**: in stock, elsewhere, already ordered, over the need of the bordereau, « he must bring it himself ».
**Done**: a request sent from a phone at 8:00 has an owner at every minute until its end; no request without an answer after the delay is invisible.

> Built on 25/12/2026, branch `feature/site-request`, D278, V153. From the browser of the phone; the phone app itself does not send it yet.

### Step 8 — Ready for a real company (T157)
**Why**: a good program that takes two weeks to start is not used.
**Do**: a page « Mise en route » with six lines, each with its state: company and rates; people and roles; bank accounts and boxes with their balance of the day; chantier and bordereau; contracts already running (T55, exists); suppliers (import). It links pages that exist; new code only where a line has none.
A backup restored once for real. An empty company and one filled with invented data, to learn.
**Owner**: O6 agreement, O9 private repository (with O10 before), O12 lawyer and INPDP. **No real data before these three.** They take weeks: start today.
**Done**: a person who never saw HYDRA starts an invented company in one day, watched, without help from us.
**Three sizes** (*Petite, Moyenne, Structurée*, `argent-du-sous-traitant.md` §7): one press fills roles, circuits and controls; everything can be changed after.

> Built on 25/12/2026, branch `feature/company-start`, D279, V154. Left: the try with a new person, watched; the real backup waits for the server.

### Step 9 — The contract says who brings what (T165)
**Do**: in the contract, one small table: material, machine, driver, fuel, lodging, other → *he brings it · given free · given and deducted, at this price*. Four ready models (`plan-metier/27` §3.2), frozen at the signature.
**Rules**: AS1, AS2, VA5. **Done**: an exit of stock proposes the right decision by itself; a contract without the table behaves as today.

> Built on 25/12/2026, branch `feature/contract-supply`, D280, V155. Machines and drivers are priced here and counted in step 12.

### Step 10 — The papers of the law, asked before paying (T166)
**Do**: on the contract: guarantee (yes, no, not needed; amount, end date), agreement of the public buyer (exists), « ses ouvriers sont payés » said for each situation with its paper. New lines in « Contrôles », mode *warn* by default.
**Before the code**: the lawyer's answers (`argent-du-sous-traitant.md` §8). Without them: the questions are shown, HYDRA affirms nothing.
**Never**: names or wages of his workers.

> Built on 25/12/2026, branch `feature/law-papers`, D281, V156. Questions and warnings only; the lawyer's answers are still missing.

### Step 11 — The advance, repaid little by little (T167)
> Built on 25/12/2026, branch `feature/advance-repaid`, D283, V158: `docs/modules/subcontract/avance-reprise.md`.

**Do**: in the contract: at once (today), a share of each situation, or fixed amounts. « Avance encore ouverte » on the account. AS5, AS6.
**Done**: the example of `argent-du-sous-traitant.md` §2 gives 7 800 and 13 800, to the millime; an advance larger than the remaining work is said in red before it is paid; T55 (starting position) still true.

### Step 12 — Our machines and our people lent to him (T168)
**Do**: on a line of the sheet of the day, « Pour qui ? » (OM3). Hours × price of the contract = a deduction **proposed**, with its day and its author; he sees it the same week. Fuel the same way. A third source beside STOCK and PAYMENT in `sub_charge`.
**Trap**: `contract_id` of a line means « these are **his** people » (FJ14). « Ours, lent to him » needs its own field, never the same one.
**Done**: 20 h of excavator at 90 = 1 800 proposed once; contested, it is not deducted.
> Built on 25/12/2026, branch `feature/lent-to-him`, D284, V159: FJ17 and QA-8 to QA-11. « Contested » by the subcontractor himself comes with step 15; until then a person of the office does not link it, or writes « Offert ».

### Step 13 — True delivery (T143)
Specified: `docs/modules/stock/suivi-materiel.md`, `suivi-ecrans.md`, D265. Written on the paper, counted, refused; who signed; straight to a subcontractor; one truck divided.
The invoice is then compared with the quantity **accepted**.
> Built on 25/12/2026, branch `feature/true-delivery`, D285, V160: RC9 to RC14 of `docs/modules/purchase/receptions.md`. The owner gave the go for steps 11 to 20 the same day. Left: surprise count, drawn signature, our teams as holders.

### Step 14 — Material in the hands of the subcontractor (T144)
> Built on 25/12/2026, branch `feature/in-his-hands`, D286, V161, `docs/modules/stock/entre-ses-mains.md`. Loans between subcontractors and reusable material wait, as said here.
Specified in the same documents. To keep for this step: give, return, « Entre ses mains » (given − returned − laid), one line in his account before each payment. Lending between subcontractors and reusable material wait.
**Done**: 600 m given, 540 laid, 40 returned: 20 to explain, shown before his payment. Never deducted alone (ST7).

### Step 15 — « Relevé »: yes or contested, before each payment (T169)
> Built on 25/12/2026, branch `feature/releve-answer`, D287, V162, `docs/modules/subcontract/releve.md`.
**Do**: the PDF that exists, in the order of AS6, with proofs. « D'accord » (photo of the signed page) or « Contesté » per line, with the reason, typed by the chef de projet for him. A contested line waits for a decision (AS4). The three facts « agreed, contested, not answered » are read by the request of payment.
**Done**: a payment shows whether he agreed; the company chooses *warn* or *reason* when he did not answer.

### Step 16 — Close the real month (T160)
> Built on 25/12/2026, branch `feature/real-month`, D288, V163, `docs/modules/period/vrai-mois.md`. The tool is ready; the real month waits for the owner.
Close the month in HYDRA and in the Excel: each difference has a name. Correct what blocked people, **the most frequent first**. Time the five tasks of `plan-metier/51` F with three people.
**Done**: a month closed with the same totals; the owner decides with facts: next company, or one more month.

### Step 17 — Workers by trade: hours and cost per work (T170)
> Built on 25/12/2026, branch `feature/workers-by-trade`, D289, `docs/modules/field/heures-par-metier.md`. 
**Do**: hours and cost per trade, per article, per month; our work and lent apart; « 8 poseurs · 64 h · 96 ml ». Output per day against the same work of last month, as a fact, never as a judgment of a person.
**Rules**: OM1, OM4, AS9; cost only for `COST_READ`. **Done**: the total equals « Coûts » of the chantier.

### Step 18 — Machines, driver, mechanic (T171)
> Built on 25/12/2026, branch `feature/machines`, D290, V164, `docs/modules/field/engins.md`. 
**Do**: OM5 to OM7: a page per machine (hours, driver of the day, litres, breakdowns, cost); « En panne » from the phone → the screen of the mechanic → « Réparé »; hours of the sheets against the renter's invoice.
**Done**: an invoice of 60 h against 52 h on the sheets says « 8 h à expliquer » before its validation.

### Step 19 — Three quantities side by side (T158)
> Built on 25/12/2026, branch `feature/three-quantities`, D291, `docs/modules/project/quantites.md`. 
**Why**: here a company loses money without seeing it: it pays the subcontractor 1 000 m and bills the client 900.
**Do**: on the page of an article and as a tab of the chantier, one table: **bordereau · done on site · due to subcontractors · billed to the client**, with the gaps. The figures exist (`SiteWorkQuery`, `AccountQuery`, `MarketQuery`): **read, never stored**.
**Rules**: a gap has words (« payé au sous-traitant, pas facturé au client : 100 ml »), one press opens the draft décompte or the attachement. Prices only for who has the right.
**Done**: the total of each column equals the page it comes from, in one test.

### Step 20 — « Le dossier »: the whole trace on one page (T159)
> Built on 25/12/2026, branch `feature/whole-file`, D292, `docs/modules/cash/dossier.md`. 
**Do**: the chain (`cash/chain`, D201) also from a contract, an attachement, a delivery, a site paper and a ticket. Each step: who, when, which paper, how long it waited. A PDF « Dossier de paiement » with its papers, for the accountant or a control.
A monthly list for the gérant: one person who did two acts, payment without paper, limit changed, entry corrected.
**Rules**: CH5 (a step without the right is absent), CH6 (reads only). Nothing is erased: a correction is a new entry.
**Done**: from any amount of the bank to the photo of the paper in three presses.

## 4. What waits, on purpose
Subcontractor's own access (when three of them say they would use it) · pay slips and names of workers · penalty for delay (AS7: the days first) · work by the hour as a kind of contract · plan of maintenance, GPS of machines · tenders · drawing of the network · catalogue C2, C3 · merging of pages (design steps 4, 5) · salaries and taxes as papers (T151) · export and electronic invoice (T152) · parallel circuits (T106).
The law may bring one of them forward (electronic invoice, withholding, guarantee): the accountant's or the lawyer's answer decides, not we.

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
| 1 | Money before stock, real use before the end, subcontractor's own access later | **Yes, 24/12/2026 (D269)** |
| 2 | The ten added steps, in this place; real use from step 8 | Yes |
| 3 | Money never leaves automatically, whatever the setting | Yes |
| 4 | Limits: 1 000 TND finance alone, 10 000 chef de projet and finance, above also the gérant | Yes to start; changed in Réglages |
| 5 | Do your subcontractors give an invoice: always, sometimes, never? (open since `plan-metier/49` §11) | Say « Facture à recevoir », never block, until you answer |
| 6 | The five questions of `argent-du-sous-traitant.md` §10, and the lawyer (§8) | This month |

## 7. What is not known
- No real month has run in HYDRA; the order comes from the code, from reading, and from what the owner told, not from watching people work.
- The double debt of step 2 was read in the code, not yet shown by a test: this is why its first act is that test.
- How Tunisian companies of each size really pass a request was not found in public sources. Three visits before step 6 would change it more than any reading.
- The dates suppose two accounts at work and the owner merging within a day or two.
