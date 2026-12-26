# « Pointage »: who was there, day by day (T214 to T218, D313)

The notebook of the chantier, read from the sheets of the day. Nobody types it a second time. Plan and research: `docs/product/ROAD-3.md` §2 and §3.

## The page `/pointage` (T214)
| Rule | |
|---|---|
| **PT-1** Read, never typed | One line per trade, one column per day, from `site_day_line`. A press on a day opens its sheet |
| **PT-2** Whose people | Ours and those of each subcontractor are on their own lines. A machine is not a person. Never an amount |
| **PT-3** A day without a sheet is in view | A day already past, after the first sheet of the chantier, not a Sunday. One press writes it. HYDRA does not say why it is missing |
| **PT-4** Worked, or came for nothing | Somebody with zero hours (rain, breakdown, waiting) is not a day worked; the cell says it in another colour and in words |

On a phone the month is a list of days, the newest first: 31 columns cannot be read on 390 px.
**Rights**: `SITE_DAY_READ` on the chantier, like the sheets. No new right.
**Code**: `field/crew/CrewMonth`, `CrewController` (`/api/crew`), front `features/field/crew/`. Tests: `CrewMonthTest`, `crew.spec.ts`.
