# The cost at the end, in four parts (T413)

**For whom:** the gérant, the chef de projet, the conducteur and finance. **Page:** « Coût à la fin » (`/couts/a-la-fin?projectId=`), opened from « Tableau de bord » of the chantier.
**Question:** when this chantier ends, what will it have cost, and what is left for us? **Why:** the rule of three (TB13) says « si le reste coûte comme le début ». It does not see the pipes already ordered, nor the hard part still to buy.
**Click budget:** chantier → page: 1; to say what is still to buy: 1 figure, 1 press; a part → its papers: 1.

## Rules (everything HT)
| | Rule |
|---|---|
| QP1 | **Four parts**, added: **dépensé** + **commandé, pas facturé** + **reste à acheter** + **travaux en plus sans réponse**. What is left for us = works of the market − this sum. Always called « prévision » |
| QP2 | **Dépensé**: « Coût » of « Coûts par lot » (validated invoices, direct expenses, accepted work of the subcontractors). With a starting position, only after its day, as TB11 |
| QP3 | **Commandé, pas facturé**. An order confirmed: its amount − its validated invoices − what was paid on it before any invoice (this money is in « Dépensé »), never under 0. An order closed: only what was received counts. Shared between chantiers as the order is. A contract of a subcontractor **signed**: each line, quantity of the contract (avenants in) − accepted quantity, × its price, never under 0; nothing after the réception. A contract not signed, an order without a price: **said, not counted** |
| QP4 | **Reste à acheter**: one figure **said by a person, once a month**: everything nobody ordered yet, wages and fuel too. Nobody said it: « pas dit », and the sum is « au moins », with no margin. Said another month: it still counts, and the page says « à redire » |
| QP5 | HYDRA never lowers what a person said. It says how much was spent or ordered since, and the person says again |
| QP6 | **Travaux en plus sans réponse**: the works in addition (T122) that the client has not accepted, at the price asked. Prudent: we carry them until the client says yes. A part of their cost may be in « Dépensé » already: the page says it. Without a price: said, not counted |
| QP7 | **Each month keeps its copy**: the four parts, the works and the rule of three as they were when the person said it. Said twice in a month: the last one is the month. A copy is never changed. When the sum moved by 1 % or more since the last month, **one sentence says why** |
| QP8 | The **rule of three stays beside**, untouched, for comparison |
| QP9 | Read: `COST_READ`, `MARKET_READ` and `CLIENT_PRICE_READ` on the chantier. Say: `COST_ASSIGN` too. Another chantier or another company: « introuvable » |

**Example** (`FinalCostTest`): market 500 000, 200 000 billed, 180 000 spent, 120 000 ordered, 190 000 said, 15 000 of works in addition: **505 000**, a loss of **5 000**. The rule of three says 450 000, so 50 000 left.

## In the forecast of 13 weeks (PV12 of `../cash/prevision-13-semaines.md`)
An order confirmed and not invoiced is a line « Commande sans facture », TTC, at the expected day of its delivery (today when it is passed or missing) + the delay of the supplier (30 days when nobody wrote it). Always « échéance supposée ». It goes away with its invoice.

## States of the page
Loading; an error with « Réessayer »; no chantier; a chantier without client market (the sum, without a margin); nothing said yet.

## Where
| What | Where |
|---|---|
| Back | `cash/atend/`: `FinalCost`, `FinalCostPapers`, `FinalCostController`; forecast: `cash/forecast/OrdersToCome` |
| API | `GET /api/projects/{id}/final-cost`, `GET …/export`, `POST …/word` `{amount, note, why}` |
| Database (V241) | table `final_cost_word` (only added to), view `order_left` |
| Front | `features/costs/final-cost.component.ts` |

## Not in this step
A subcontract still to do in the 13 weeks (nobody wrote its dates), the part of a price increase, a forecast by lot, a reminder in « À faire ».
