# « Rapport du mois » (T245, D325)

Who gains: the conducteur. Every month the client and the direction ask « what was made? »; today half a day in the papers.
Now: a day of the chantier (or « Fiches du jour ») → « Rapport du mois » → « Imprimer ou PDF ». Nothing is typed.

| Rule | |
|---|---|
| **RM1** | Quantities: only the **accepted** ones, a corrected one counted once. Beside: the total since the first day and the quantity of the bordereau |
| **RM2** | What waits for its check is not counted, and the screen says how many (this line is not printed) |
| **RM3** | Hours by trade and by machine, never the name of a person |
| **RM4** | Stops: only their days of this month; two causes the same day = one day lost; a stop still open counts until today |
| **RM5** | Tests of the month, also those not conform: a report hides nothing. Seen by who sees « Essais chantier » |
| **RM6** | Material received: seen by who sees the stock |
| **RM7** | At most 12 photos, spread over the days; the page of each day has them all |
| **RM8** | No amount. The bill of the month is the décompte |

Code: back `field/SiteMonth`, `GET /api/site-days/month?projectId=&month=2026-03` (`SITE_DAY_READ`, own chantiers); front `/rapport/<chantier>/<month>`, `features/field/month-report.component.ts`. Test `SiteMonthTest`. No migration.
Not in it: sending it by mail, a free text (T233 will let the chef speak it), the reserves.
