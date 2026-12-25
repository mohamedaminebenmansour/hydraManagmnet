# « Heures par métier »: workers by trade (T170, D289)

Page `/heures` (« Chantiers », group « Contrôler »). One chantier, one month. Code: `field/WorkforceQuery`, `WorkforceController` (`/api/workforce`), front `field/workforce.component.ts`. No table: it adds up the sheets of the day.

| Rule | |
|---|---|
| **HM1** A trade and a number | « 4 poseurs · 64 h · 96 ml ». Never the name of a person (OM1). The number is the average of an ordinary day of work |
| **HM2** Who worked never mixes | Ours for us · ours lent to a subcontractor · his people. His hours have no cost for us: his contract pays them (AS9) |
| **HM3** The driver is a trade | He is counted here, his machine is not (OM4) |
| **HM4** Output is a fact | Quantity accepted, done by us, for one day of work, with only the days that have a sheet on this article (a quantity laid another day is in the total, not in the output), and with the month before beside it. HYDRA judges nobody and orders nobody by it |
| **HM5** Nothing invented | A trade without a cost: the hours are counted, HYDRA says how many hours have no cost, and no total amount is shown. Two units on one article: no quantity |
| **HM6** Two amounts, never added | « Main-d'œuvre » is the figure of « Coûts » (paid or invoiced in the month). Hours × the cost of an hour is a calculation beside it. The page « Coûts » opens with the same total |

**Rights**: `SITE_DAY_READ` on the chantier; the amounts need `COST_READ` on it too.

**To make it useful**: write the article on the sheet of the day, and the cost of an hour in « Fiches du jour » → « Métiers et engins ».

**Left**: several chantiers on one page; names and pay of our employees (declaration of personal data first, O12).
