# Given against laid, and the fuel (T41, D309, V179)

Road step 37. It completes `entre-ses-mains.md` (T144): that page already says received − returned − laid − explained. Here HYDRA says **where the figure comes from**, and does the same for the fuel.

**Example.** ST-A received 600 m of pipe and laid 540: 60 m to explain. His contract still needs 460 m: he can use them. If his contract were finished, the 60 m come back.
**Example, fuel.** Pelle 1 worked 20 h and took 340 L. The month before it took 12 L an hour: 240 L were expected, 100 L are to explain.

**Why.** Pipe and fuel are the two things that disappear. Today nobody sees it before the end of the chantier, and then nobody remembers. The figures are already in HYDRA (exits, attachements, sheets of the day): **the site types nothing more**.

## Rules
| Rule | |
|---|---|
| **GL1** « Posé » opens | The lines that make it: article, contract, quantity validated of the quantity of the contract, need for one unit. Their sum is the figure of « Chez qui ? » to the unit |
| **GL2** The tolerance | Offcuts accepted, in % of what he received: the one of the family of the article when somebody wrote it, otherwise the one of the company (`SUB_MATERIAL_LEFT`, 2 %). The page says which one. The list, his account and the payment read the same |
| **GL3** Still to lay | (contract with its avenants − validated) × need. He holds more than that: « de trop, à reprendre ». Less: « il lui en faudra N de plus » |
| **GL4** A forgotten loan | Same material, same chantier, one has too much and another laid more than he received: « Un prêt entre eux ? », on both accounts. HYDRA writes nothing alone; one press writes the loan on both (T445, EM10) |
| **GL5** Fuel, machine by machine | One line per machine, chantier and month. Litres and hours of the sheets. Expected = hours × litres per hour. A machine that a subcontractor brings is not there; a machine we lend is |
| **GL6** Litres per hour | The figure a person wrote for the machine; otherwise what it took in its six months before, on every chantier; otherwise « pas encore de comparaison ». The line says where it comes from. Hours without litres are not suspected: « litres pas notés » |
| **GL7** Explain | A person writes why. The answer covers the litres it names: when the gap grows, the question comes back. A correction is a new line, the old one stays in the base |
| **GL8** The store | Litres that left the stores of the chantier − litres on its sheets = to explain. Only for a family marked « carburant », in litres, and only when something left. More on the sheets than from the store is normal: a station. Since T444 the sheet says which one (`gasoil-du-depot.md`), and the litres of a station are not expected from the store |
| **GL9** The month | Control `FUEL_GAP` (warn, 20 % accepted; the company changes both). « Valider le mois » says the litres and opens the page |

**Words**: « à expliquer », never another word. Orange, never red. No price, no name of a driver.

## Screens
| Screen | Its one question | Who |
|---|---|---|
| « Matériel chez ST-A » (existing) | Can he still use what he has? | `STOCK_VIEW` |
| « Gasoil » (`/engins/gasoil`, a button on « Engins ») | Which litres of this month does nobody explain yet? | `MACHINE_READ` |
| The side panel of a line | Where did these litres go? | writes: `STOCK_CONFIRM` (conducteur, chef de projet, chef de chantier, gérante); litres per hour: `MACHINE_REPAIR` |

The storekeeper gives the fuel and does not answer for his own gap, as for the material (EM4).

## Choices made
- The figure of a machine is compared **with itself**, not with a table of the internet: a machine of 20 years and a hard ground change everything.
- The month, not the day: a full tank serves several days.
- « Gasoil » is a button on « Engins », not a new menu.
- The new ready family « Carburant » is in the first list of a new company. A company that has its families ticks « Carburant des engins » on the right one.

## Code
View `sub_hands` (V161) unchanged; `stock/holder/HandsWorks` (GL1, GL3, GL4), `HandsQuery`; `machine/FuelQuery`, `FuelService`; `period/MonthChecks`. Table `fuel_word`; columns `item_family.tolerance_pct`, `item_family.fuel`, `site_resource.litres_per_hour`.
Front `features/stock/holder/`, `features/machine/fuel*.ts`. Tests: `HolderAccountTest`, `FuelTest`, `fuel.spec.ts`, `hands.spec.ts`; story `41-given-against-laid.mjs`.

## Not in the step
- The material of our own teams (cement, sand): it leaves the store as used, nobody is behind it. Question W-07.
- A count of what is really on the ground before each payment.
- The hour meter of the machine, the level of the tank, the litres paid at a station against the sheets (T444 joins its ticket).

## Open questions
Y-14: how many litres an hour for each machine, and is 20 % the right gap? Until the answer: each machine against its own months, 20 %.
