# Planning: from the bordereau to the real work, and back (idea for later)

> **Idea of the owner (31/12/2026), studied, not approved, not planned.** It changes no order of work and has no task number. It details M23 of `docs/plan-metier/10-PLAN-PAR-MODULE.md` and §3 of `docs/plan-metier/12-ESTIMATION-SIMULATION.md`.
> Read first: [semaine.md](semaine.md), [suite.md](../place/suite.md), [controles.md](../platform/controles.md). Every figure below is invented or comes from random sites.

## 1. The idea, in the owner's words
A detailed plan before the site, which changes with the real work. Some works follow each other, others go together. Everything is connected: bordereau, plan before, plan of today, real work. Lowest cost, best profit.
Each company chooses its way of working, and what warns or blocks.

## 2. The chain
| Link | What it gives | Today |
|---|---|---|
| Bordereau | Quantity of each article; an avenant changes the duration | Exists |
| Task | Quantity ÷ (speed of one team × number of teams) = days | **Missing**: planned speed, dates |
| Order | What comes before, how many metres or days behind | Steps of a line (SQ1, SQ2). **Missing** between other works |
| Ready? | Deliveries, breakdowns, stops, requests, difficult places | Exists (SW-5, SQ9, SQ10) |
| Week | Five to ten promises, a cause when one is not kept | Exists (SW-1 to SW-8) |
| Real work | Metres, hours, place, photo | Exists: evening message, day sheet, line |
| New end date | The real speed corrects what is left | **Missing**. The metres of one working day are already calculated (SQ10) |
| Money | Work accepted by month, then money expected | Forecast of 13 weeks from issued décomptes. **Missing**: work not billed yet |
| Next offer | Real speeds of similar works | Idea only |

## 3. Which task first
« The cheapest first » was tried by calculation on 3 000 small random sites: 14 tasks, three kinds of teams, a fixed cost each day, a penalty after the deadline.

| Rule | Average days | Average profit |
|---|---|---|
| Longest chain first | 44,9 | the best |
| Cheapest first | 48,2 | 14 % lower |
| Best margin first | 48,5 | 16 % lower |

Cheapest first ended later on 56 % of the sites and earlier on 6 %. The cash needed was almost the same. The direction counts, not the figures: these are not real sites.
So: keep the tasks that can start, then the one that holds the end, then the money between equals.

## 4. Two teams on one line
1 200 m, laying 50 m behind the digger, limit of open trench chosen by the company: 200 m.

| Trench / laying (m a day) | Laying starts after day | End | Laying waits | Longest open trench |
|---|---|---|---|---|
| 50 / 80 | 24 (one after the other) | day 39 | 0 | 1 200 m |
| 50 / 80 | 11 | day 26 | 0 | 550 m |
| 50 / 80 | 2 | day 26 | about 8 days | 100 m |
| 80 / 80 | 2 | day 17 | 0 | 160 m |

A bar chart does not show this. The drawing is distance across and days down (« planning chemin de fer »), with the real metres over the plan.

## 5. Rules proposed
- **PG1 — One reference, one plan of today, one real.** The reference is frozen; a new version needs a right and a reason. The real is read from the site, never typed in the plan.
- **PG2 — A duration is calculated** from the quantity, the speed and the teams, and shows its origin. A date typed by hand is marked, because it stops the calculation.
- **PG3 — A link has a reason**: physical, proof, waiting time, permission, material, same team or machine, or habit. On a line it is in metres or in days.
- **PG4 — Block a decision, never a fact.** Work already done is always written, even in the wrong order (as SQ5). Only a promise or a change of the reference may be blocked.
- **PG5 — The four answers of « Contrôles »** (say nothing, warn, ask a reason, block), chosen by the company. First day: warn. A reason for a waiting time or a missing permission. Block only a change of the reference without the right.
- **PG6 — HYDRA says the end and why**: « À ce rythme, fin le 12 mars, 9 jours de retard ». With too few days of real work, it says that it does not know yet.
- **PG7 — One plan for everybody.** Spare days are visible, never hidden in a second plan.
- **PG8 — A choice has its price**: one more team, another order, a later start; days won, cost, and what gets worse. A person decides. Plain arithmetic, the rule is shown (D160).
- **PG9 — « La semaine » stays simple** (SW-1): no bars, no links. The plan proposes the tasks that can start, the conducteur promises them.
- **PG10 — HYDRA never says that a trench is safe.** The limit of open trench belongs to the company.

## 6. For each company
| Company | Uses |
|---|---|
| Small | « La semaine » and the evening message: exists |
| One network | + the drawing of §4: speeds, dates, difficult places |
| Several works together | + links between tasks, filled from a model of the company |
| Knows its costs | + the choices of PG8 |

Settings: models of steps, working days, answers of the rules, words, who may change the reference.

## 7. What others do
| Product | Kept | Not kept |
|---|---|---|
| [TILOS](https://www.youtube.com/watch?v=HdGbF0HZPv0&t=559s) | Links in metres; shows where two teams meet, a person solves it | A screen for specialists |
| [Outbuild](https://www.youtube.com/watch?v=5ZMSPSvr37s&t=83s) | The site adds detail but does not move the main dates; a blocker has a kind, a person, a day | Many columns |
| [Autodesk Build](https://www.youtube.com/watch?v=TUMhp_7ztew&t=218s) | A task that leaves the main plan warns, and is not refused | Two places to look at |
| [Procore](https://www.youtube.com/watch?v=CILS0gDtGow&t=2018s) | The first plan under the plan of today | One wrong drag moved everything |
| [InEight](https://www.youtube.com/watch?v=Cnqvc1FFM_Q&t=2859s) | Asks « how many days remain », a person accepts | Made for very large projects |
| [SAP](https://www.youtube.com/watch?v=tQXkYy0jn0Q&t=1629s) | Three limits: warn, warn and send a mail, stop | Its screens |

Videos of sellers and teachers, watched on 31/12/2026, most of them in part; the products were not used.

## 8. If the owner says yes, in this order
1. **Working days of the company**: Sundays are known, public holidays are not (`auth/phone/PhoneSilence`, `cash/alert/AlertQuery`). Every date depends on it.
2. **Speeds and dates on a line**, the drawing, the real over the plan.
3. **The end date and its reason**, each week.
4. **From the plan to « La semaine »**.
5. **Links between tasks**, models, the reference.
6. **Money**: the work planned by month in the forecast, then PG8. The cost needs the sous-détail first (`docs/plan-metier/12-ESTIMATION-SIMULATION.md` §2).

**Test before any code**: one finished line on paper. Take its real speeds of the first ten days, calculate the end, compare it with the real end. If the evening messages are missing, stop here: the plan would be invented.
**The danger**: a plan of 300 tasks that nobody updates. Start with one line and few steps.
