# « Engins »: machines, breakdowns, the mechanic (T171, D290)

Pages `/engins` and `/engins/:id` (« Chantiers », group « Chaque jour »). Code: `machine/` in the backend, `features/machine/` in the front. Migration V164. It carries OM5, OM6 and OM7 of `docs/modules/subcontract/argent-du-sous-traitant.md` §4.

## Rules
| Rule | |
|---|---|
| **EN1** One list of machines | It is « Métiers et engins » (`site_resource`). A machine is not written a second time |
| **EN2** « En panne » in three answers | Which machine, where, what is wrong. A photo if possible. Who sees the chantier may say it (`MACHINE_READ`). One open breakdown per machine |
| **EN3** The sheet of the day is not a breakdown | When the last sheet says « panne » and nobody declared it, the page says so and proposes « En panne ». HYDRA declares nothing alone |
| **EN4** One screen for the mechanic | Stopped machines first, the oldest at the top; what is missing; « Réparé ». **No amount** |
| **EN5** « Réparé » says what was done and the day | Days lost = from the first day to the day of the repair. Repaired the same day = 0. A breakdown declared by mistake is closed the same day with the word « erreur »: nothing is erased |
| **EN6** Parts are ordinary expenses | On an invoice or a cash payment, « Quel engin ? » names the machine. No second amount is typed when there is one machine; with several, each has its part (HT) and the parts are not more than the paper |
| **EN7** Two amounts, never added | What the papers cost, and hours × the cost of an hour. The second is a calculation (HM6) |
| **EN8** A hired machine is checked with its invoice | Hours invoiced against hours of the sheets, same days, same chantier. « 60 h facturées, 52 h sur les fiches : 8 h à expliquer », before the validation. Control `MACHINE_HOURS`: a reason is asked; the company changes it. Hours already on another invoice are not counted twice. Breakdown days are said beside |
| **EN9** The driver is a trade | The page says « conducteur noté » or « pas noté » for the day, from the lines of people. Never a name (OM1) |

`MACHINE_NOT_NAMED` (a warning): the supplier hires us a machine and the invoice names none.
After the validation of an invoice, its hours do not change: cancel the invoice, then write it again.

**The fuel (T41)**: page « Gasoil », litres against hours, `docs/modules/stock/donne-et-pose.md`.

## Rights
| Right | First day |
|---|---|
| `MACHINE_READ` | who has `SITE_DAY_READ`, and the mechanic |
| `MACHINE_REPAIR` | gérant, conducteur, chef de chantier, **mécanicien** (new ready role `MECHANIC`, all chantiers) |
| amounts | `COST_READ` on the chantier of each expense; what is hidden is counted and said |
| name a machine on a paper | invoice: `INVOICE_WRITE`; cash payment: `COST_ASSIGN` |

## Not now
Maintenance plan, GPS, hour meter, sale and depreciation of a machine, the page in the phone app.
