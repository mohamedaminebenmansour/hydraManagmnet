# « Rapport » of a day and of a month (T245, D325; T376)

Who gains: the conducteur. Every month the client and the direction ask « what was made? »; today half a day in the papers.
Now: a day of the chantier → « Rapport du jour », « Rapport du mois » → PDF, Excel or « Imprimer ». Nothing is typed.

| Rule | |
|---|---|
| **RM1** | Quantities: only the **accepted** ones, a corrected one counted once. Beside: the total since the first day and the quantity of the bordereau |
| **RM2** | What waits for its check is not counted, and the screen says how many (this sentence is not printed; the list is, apart: RM10) |
| **RM3** | Hours by trade and by machine, never the name of a person |
| **RM4** | Stops: only their days of this month; two causes the same day = one day lost; a stop still open counts until today |
| **RM5** | Tests of the month, also those not conform: a report hides nothing. Seen by who sees « Essais chantier » |
| **RM6** | Material received: seen by who sees the stock |
| **RM7** | At most 12 photos, spread over the days; the page of each day has them all |
| **RM8** | No amount. The bill of the month is the décompte |
| **RM9** | T376: one reading (`SiteMonth`) for the page, the PDF and the Excel, for a day or for a month. An article is the sum of its lines, its number comes from the bordereau in use: the days make the month because there is no second calculation |
| **RM10** | What waits for its check has its own list, « À vérifier, pas compté », on the page, in the PDF and in its own sheet of the Excel. Never in a total |
| **RM11** | Each quantity says where, with the words of the line or of the piece; nobody said it: « endroit pas dit », never a guess |
| **RM12** | A day says who said « Fin de journée » and when, or that nobody did. The note of the sheet is not in the report: it is written for the office, and this paper goes to the client |
| **RM13** | One day shows all its photos (40 at most), made small in the PDF, with the sentence of their proof (T392). A photo of an entry that waits is not in it |

Code: back `field/SiteMonth` (the reading), `field/ReportPeriod`, `field/report/` (`SiteReport`, `SiteReportPdf`, `SiteReportExcel`, `ReportColumn`); `GET /api/site-days/month?projectId=&month=2026-03`, `GET /api/site-days/report?projectId=&period=2026-03-10`, `/report/pdf`, `/report/excel` (`SITE_DAY_READ`, own chantiers); front `/rapport/<chantier>/<month or day>`, `features/field/month-report.component.ts`. Tests `SiteMonthTest`, `SiteReportTest`, `month-report.spec.ts`. No migration.
Not in it: sending it by mail, a free text (T233 will let the chef speak it), the reserves.
