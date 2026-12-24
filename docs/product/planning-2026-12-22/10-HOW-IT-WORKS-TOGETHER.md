# How the whole system works together, and the order to build it

Written on 22/12/2026 (account2), after [8-VISION-REVIEWED.md](8-VISION-REVIEWED.md) and [9-ROADMAP-BASE-MONEY-MAP.md](9-ROADMAP-BASE-MONEY-MAP.md).
**23/12/2026: T86 is built and merged; the fault of §4 is repaired. The order continues in [11-REAL-SITE-FILE-AND-PLAN.md](11-REAL-SITE-FILE-AND-PLAN.md).**
Documents only. The facts about HYDRA were read in the code and the 102 tables. The order is a **proposal, not approved**. All amounts are **invented**.
The same idea as a map to press: [carte-modules.html](../../core/maquette/carte-modules.html).

## 1. The answer in six lines

1. The dream is right, and document 9 has the right big order: base, money, map.
2. **One thing is missing before all of it: the parts of HYDRA do not name an article the same way.** The dream hangs on the article, so this is step zero.
3. This is already a money fault today: one space added in the name of an article makes the next client bill wrong, with no warning (§4).
4. The forecast of client money (T65) needs dates and links that do not exist yet. They come first.
5. « Cost against work done » (T63) would lie without the hours of workers and machines. It comes after them, not before.
6. Doing this **before real data** is cheap. After it, the wrong names are inside frozen bills.

## 2. The machine: one measure, two bills

The heart of HYDRA is not the map and not the cash. It is **one accepted measure**, for example « 100 m of pipe laid between chamber R4 and R5 on Tuesday by ST-1 ».
Everything else reads it.

```mermaid
flowchart TD
  P[Photo on site] --> E[Site entry: place, step, metres, team]
  E -->|a person accepts| M((Accepted measure))
  M --> C[Client attachement and décompte]
  M --> S[Subcontractor attachement]
  M --> K[Material that should be used]
  M --> V[Progress: strip, then map]
  C --> D[Dates: filed, accepted, paid]
  S --> O[What we owe him]
  B[Orders, deliveries, invoices] --> X[Cost of the article]
  H[Hours of workers and machines] --> X
  O --> F[Forecast of the bank account]
  D --> F
  B --> F
  X --> G[Cost against work done]
  C --> G
  F --> A[At most three dangers]
  G --> A
```

Two rules follow:
- **A measure is typed once.** The client bill and the subcontractor bill read the same measure with two prices. The difference between them shows work paid to ST-1 and never asked from the client.
- **Money flows one way.** The site proposes, a person accepts, the bill reads. Nothing on the money side ever changes a measure.

## 3. The six shared words

A system is one system when all its parts use the same words. HYDRA needs six. This is what exists today:

| Word | Who owns it | Today | Verdict |
|---|---|---|---|
| **Site** | `project` | The same id everywhere | Good |
| **Party** (client, supplier, subcontractor) | `cash` | The same id everywhere. A user account is not linked to a party, so a subcontractor cannot see « his » account | Good; one link to add later |
| **Article** | `project` (bordereau) | **Three different ways, and none in the stock**, see §4 | **Broken: step zero** |
| **Place** | nobody | A GPS point on a site entry, `ouvrage` on a problem and on a bordereau line. No section, no point, no link | Missing: before the strip |
| **Step** (trench, bed, pipe, test, backfill) | nobody | Only in documents | Missing: with the place |
| **Day of work** (who and which machine, how many hours) | nobody | No table. A salary exists only when it is paid | Missing: before the true cost |

## 4. What I found in the code

| # | Fact | Effect |
|---|---|---|
| 1 | Site and cost name an article by *section + number*. The client market names it by *number + name*. A subcontractor contract has free text with no link. A stock article has no link | A measure cannot travel from the site to the two bills |
| 2 | **The client bill forgets an article whose name changed** | Tested, below |
| 3 | **A new price in the bordereau also changes the work already billed** | Tested, below |
| 4 | A décompte has two states, draft and issued. No date of filing, acceptance or payment. Money received is linked to the client and the site, not to a décompte | « The real delay of this client » cannot be calculated: T65 is blocked |
| 5 | No line for the revision of prices or for penalties in the décompte | The bill differs from the client's on contracts that have them |
| 6 | A site entry for work does not say **which subcontractor** did it | His attachement cannot be prepared from it |
| 7 | The rates of a market are locked after its first bill | Right for old bills. But a new legal rate cannot be entered for the next one: T85 must cover this |
| 8 | HYDRA has no job that starts at a fixed hour | T81 first, then the Monday report |

**The test of facts 2 and 3.** One site, first bill issued: 600 m at 20 and 2 chambers at 500. Then a new version of the bordereau, and 100 m more.

| New version of the bordereau | Work of the period | Net of the bill | Warning shown |
|---|---|---|---|
| Nothing changed | 2,000 | **1,811.300** | none |
| « DN110 » written « DN 110 » (one space) | −10,000 | **−10,056.500** | **none** |
| Price 20 becomes 25 | 5,500 (100 m at 25 = 2,500, plus the old 600 m priced again) | 4,981.075 | **none** |

The versions were written directly in a test database; the screens allow the same change (edit a draft version, then activate it). No real bill is touched: there is no real data yet.
Whether a new price may touch old work depends on the avenant. HYDRA must ask, not decide in silence.

## 5. The order, and why

The rule of the order: **a step may start only when what it reads exists and is true.**

| Step | What | Needs | Why here | Task |
|---|---|---|---|---|
| **0** | **The client bill never forgets an article and never changes the price of old work in silence** | nothing | It is a wrong bill, today | **T86** new |
| **1** | **One identity for the article**: a small table, one id per article of the site. Bordereau, market, cost, site entry and subcontract line point to it. A new version proposes the match, a person confirms | 0 | After real data, old names sit inside frozen bills | **T87** new |
| 2 | « Someone else changed this », access, real server and restore | — | A figure must not be lost. T79 waits for step 1, because both touch the sites; the server can start now | T79, T80, T54 |
| 3 | **The life of a client bill**: filed, accepted, sent for payment, paid. Money received is placed on the oldest bill first; a person may change it | 1 | Gives the real delay of each client | **T88** new |
| 4 | Rates with a start date | 1 | Before the first real bill of a new year | T85 |
| 5 | Client money in « Prévision », at the real delay | 3 | The first danger that matters | T65 |
| 6 | **One closed month, then one live month** beside the Excel | 0 to 5 | The only proof. In the same weeks: the test on paper (M0) | T12, M0 |
| 7 | The place and the step, with the team on each entry | 1, M0 | The office can check a metre only if it knows where | T84, then code |
| 8 | **The accepted measure prepares both attachements**, client and subcontractor. The coloured strip shows it | 7 | The chain is complete for the first time | M2, M3 |
| 9 | Hours of workers and machines per day | M0 shows that people do it | Without them, cost is only what was invoiced | T59 |
| 10 | Cost against work done | 8, 9 | See §7 | T63 |
| 11 | « Dangers », at most three | 5, 10 | It reads all the rest | later |
| 12 | Real map, phone, subcontractor's own page | 8 | They show and feed a chain that already works | M4 to M6 |

Beside, at any moment, because they only read or help: T81 (daily e-mail), T82 (import), T83 (history).
T64 (extra works) can start after step 6: it is work done and never asked for.

### What changes from document 9

| Document 9 | Here | Reason |
|---|---|---|
| Place + article is specified with the map (T84) | The **article** goes first, alone, before real data. The **place** stays with the map | The article is already used by money; the place is not |
| T65 comes directly after T85 | T88 between them | There is no date and no link to calculate a delay from |
| T63 before the map | After the measure and the hours | Its two sides are not true before |
| M3 prepares the client attachement | It prepares **both** attachements | Same measure, two prices |

Gate A of document 9 gets one more condition: **T86 and T87 merged**. Gates B and C stay.

## 6. One metre, from the trench to the bank

100 m of pipe laid by ST-1. Client price 80 a metre. ST-1 gets 25, the pipe costs 35, our machine and people 8. Taxes left out.

| When | Who | What happens | Bank account |
|---|---|---|---|
| Day 1 | Team leader | Photo, « pipe », R4 to R5, 100 m, ST-1 | 0 |
| Day 2 | Site manager | Accepts. The strip turns blue; both bills now have 100 m waiting | 0 |
| Day 30 | Owner | Approves the attachement of ST-1: 2,500. Machine and people: 800 | −3,300 |
| Day 35 | Engineer | Files the client bill: 8,000, of which 800 is kept as guarantee | −3,300 |
| Day 60 | Finance | Pays the pipe: 3,500 | **−6,800** |
| Day 150 | Client | Pays 7,200 | **+400** |
| After the final acceptance | Client | Gives back 800 | +1,200 |

The profit is 1,200, and for three months this work costs the company 6,800 of its own money. It has almost nothing left until the guarantee comes back.
That is why the date (step 3) is worth more than the margin (step 10). An official said on 15/12/2026 that a bill can stay three to four months in the administration ([Business News][bn]).

## 7. Two traps of « cost against work done »

1. **Pipe bought and not laid.** 1,000 m bought, 100 m laid: the lot looks like a disaster. The material not yet laid must stand apart (document 9 already says it).
2. **Cost that nobody classified.** If only 60 % of the costs carry a lot, every lot looks good. HYDRA already calculates this share (« Coûts par lot »). *Proposal:* below 90 %, show the share and what is missing, never a margin.

## 8. The same machine, seen by each role

| Role | Gives | Gets back | Stops using it when |
|---|---|---|---|
| **Owner** | Decisions, a reason when he refuses | Three dangers with date and amount; what waits for him | It asks him to type |
| **Finance** | Payments, filing dates, bank statements | The account week by week, with the client money in it | A figure differs from the bank and nobody can say why |
| **Accountant** | Rates, month close | Old papers that never move | A closed month changes |
| **Engineer / métreur** | Checks the quantities, signs with the client | A bill already filled, with photos behind each figure | He must type again what the site said |
| **Site manager** | Accepts entries each evening | Fewer calls; proof when a metre is discussed | It takes more than ten minutes a day |
| **Team leader** | Photo, step, metres | The answer « accepted » the next day | He never learns what happened to his photo |
| **Subcontractor** | The same, for his own work | What is accepted, refused and paid, with the reason | His metres are refused without a reason |
| **Buyer / storekeeper** | Orders, receptions | What must be ordered, from the work to come | He must guess the lot of each line |
| **Topographer** | Points and lengths of the sections | His measure is the one that counts | GPS of a phone replaces his figure |

The site is paid with **an answer**. If accepted work comes back to the person the next day, the data continues. If not, no phone app will save it.

## 9. Rules for the code (for every AI)

1. **One owner per word.** Only `project` creates an article or a place. The others keep its id, never its name as a key.
2. **The frozen paper keeps its own copy** of name, price and rate, beside the id. The id links; the copy proves.
3. **A module reads another one through one query class**, and never writes in its tables (as « Marchés » reads `cash_movement` today).
4. **Three quantities, never mixed**: estimated, declared, accepted ([PROGRESS-AND-METRE.md](../PROGRESS-AND-METRE.md) §5). Only the accepted one reaches a bill.
5. **An entry is added, never changed.** This is what makes the phone without internet possible later, at no extra cost.
6. **A silence is a fault.** When a sum drops something it cannot match, it says so. The fault of §4 was silent.

T87 is about one table, one column in five tables and one confirmation screen. The current names stay beside it, so nothing breaks on the day of the change.

## 10. What I would not do

- Start with the map. It is the most beautiful part and it reads everything else.
- Put the phone before step 8. Its data would have nowhere to go.
- Build steps 7 to 12 without a real user. After step 6, the real site decides what comes next.
- Give two accounts step 1 and any money task at the same time. It touches five modules: **alone, then everybody continues**.

## 11. For the owner

| Question | Advice |
|---|---|
| Fix the client bill now (T86), before any other task? | Yes |
| One identity for the article (T87) before real data? | Yes |
| When an avenant changes a price, does the old work keep the old price? | Usually yes. Ask your engineer to confirm with a real avenant |
| Do your contracts have a revision of prices? | If yes, the décompte needs this line before the closed month |
| Dates of filing and payment of the last five client bills? | Find them now: step 5 needs them |
| Must your company send electronic invoices, and from when? | Ask the accountant: the sources I read contradict each other |

## 12. What is sure and what is not

- **Sure**: §3 and §4, read in the code; the three results of §4, tested.
- **The decree 2014-1039** ([text][dec]): I read a summary of the articles, not every word. Acceptance 8 days, order of payment 30 days, payment 15 days (art. 101 and 103);
  guarantee kept at most 10 % (art. 110), returned four months after the final acceptance (art. 111); avenant above 20 % when the contract says nothing (art. 84 and 85);
  subcontracting needs a written authorization first (art. 88); price revision for contracts over one year (art. 37). **The contract and a lawyer decide.**
- **A new decree is being prepared**, with no date and no published text ([Business News][bn]). So every delay stays a setting.
- **State debts to contractors**: many articles, no official figure for 2026. In November 2026 the federation asked for a census of these debts before 31/03/2027 ([Kapitalis][kap]).
- **One code from the price to the site to the bill** is how a reference tool for heavy works does it: the estimate sends its codes, pay items and budgets to the site tool ([HCSS][hcss]). This is the vendor's own description.
- **The order « codes first, then the phone »**: practitioners say the same, but I found no scientific study that proves it.

[bn]: https://businessnews.com.tn/2026/12/15/marches-publics-un-nouveau-decret-pour-accelerer-les-projets-et-soulager-les-entreprises/1433875/
[dec]: https://legislation-securite.tn/latest-laws/decret-n-2014-1039-du-13-mars-2014-portant-reglementation-des-marches-publics/
[kap]: https://kapitalis.com/tunisie/2026/11/22/tunisie-les-doleances-des-operateurs-du-btp/
[hcss]: https://www.hcss.com/events/past-webinars/the-full-circle-heavybid-to-heavyjob-back-again/
