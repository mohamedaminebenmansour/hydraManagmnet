# « Matériel non posé » (T145, MV23, D322)

Who gains: the accountant. On 31 December they ask, chantier by chantier, what was bought and is not in the ground. Today somebody counts the invoices again for two days.
In the menu: « Non posé (inventaire) », so that « matériel » still opens the page of the stock.
Now: Matériel → Non posé → « Au 31/12/2026 » → Exporter Excel. Three presses.

| Rule | |
|---|---|
| **NP1** | Not laid on a day = what is in our stores that day + what the subcontractors hold − what their **validated** attachements laid up to that day (quantity × need for one unit, as « Chez qui ? ») |
| **NP2** | One line per chantier and article; « Dépôt central » is a line of its own |
| **NP3** | A move cancelled since counts on no day: it was a mistake, not a movement |
| **NP4** | He laid more than he held: 0, never less. What he laid of his own is not our stock |
| **NP5** | Nobody said how much one metre needs: everything he holds is counted, and the line says « Pose non suivie ». Rather too much and said than a silent guess |
| **NP6** | Value HT = quantity × **last price** of an order or an invoice up to that day, in the same unit. No price: « Sans prix », out of the total, and the page says how many |
| **NP7** | A negative line is a missing entry: shown, never taken off the total |
| **NP8** | Quantities: `STOCK_VIEW`. Prices and values: also `COST_READ`. Chantiers: those of the person |
| **NP9** | A day to come is today |

Example (`UnlaidTest`): 1 000 m came, 600 m given to ST-A, 540 laid: 400 + 60 = 460 m × 10,500 = 4 830,000 TND.

**The accountant decides the method.** NCT 04 accepts the average cost or first in, first out; HYDRA gives the last price and says so. Question Y-16: which one does the accountant want?
Not here: a count of what is really on the ground (« comptage »), the numbered register, tools with a number (MV2). Material used by our own teams leaves the store as used and is not counted.
Code: back `purchase/unlaid/` (it needs the prices: `purchase` uses `stock`, never the other way), `GET /api/stock/unlaid`; front `features/stock/unlaid/`. No migration.
