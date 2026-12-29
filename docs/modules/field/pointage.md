# « Pointage »: who was there, day by day (T214 to T218, D313)

The notebook of the chantier, read from the sheets of the day. Nobody types it a second time. Plan and research: `docs/product/ROAD-3.md` §2 and §3.

## The page `/pointage` (T214)
| Rule | |
|---|---|
| **PT-1** Read, never typed | One line per trade, one column per day, from `site_day_line`. A press on a day opens its sheet |
| **PT-2** Whose people | Ours and those of each subcontractor are on their own lines. A machine is not a person. Never an amount |
| **PT-3** A day without a sheet is in view | A day already past, after the first sheet of the chantier, not a Sunday. One press writes it. HYDRA does not say why it is missing |
| **PT-4** Worked, or came for nothing | Somebody with zero hours (rain, breakdown, waiting) is not a day worked; the cell says it in another colour and in words |
| **PT-4b** Our own people too (T364, V218) | Somebody with a name may be present with zero hours: the reason is asked (`site_day_worker.idle_reason`). « Pluie : 0 h pour tous » writes it for everybody who is there. In « Par personne » the day is 0, not A: not a day worked, not an absence |

On a phone the month is a list of days, the newest first: 31 columns cannot be read on 390 px.
**Rights**: `SITE_DAY_READ` on the chantier, like the sheets. No new right.
**Code**: `field/crew/CrewMonth`, `CrewController` (`/api/crew`), front `features/field/crew/`. Tests: `CrewMonthTest`, `crew.spec.ts`.

## The names of our own people (T215, T216)
| Rule | |
|---|---|
| **PT-5** Off by default | The gérant switches them on in « Pointage » → « Nos gens », and says that the people were told and the declaration made (OM1). Switched off again, names are hidden everywhere, not lost |
| **PT-6** A name and a trade | Never an identity number, a phone, a photo, a position or a wage. Never the people of a subcontractor. A name with five digits or more is refused |
| **PT-7** One name, one person | The same name is the same person, capitals or not. Two people with one name: « ajoutez un surnom » |
| **PT-8** Who sees a name | Who sees a chantier where the person was on a sheet, who wrote the person, and who sets the company. Changed by who holds `FIELD_CHECK` |
| **PT-9** « Effacer le nom » is for good | By the gérant. The name stands alone in `site_worker_name`, which has no history on purpose; the days stay counted under « Nom effacé » |
| **PT-18** A list from Excel (T226) | Copy the cells, paste them in « Nos gens ». The person says which column is the name and which is the trade; **no other column leaves the browser**. HYDRA first says how many are new, already there, or wrong with the reason; then one press writes them. A name already there is not changed. Not here: the first month, because a day worked is written on the sheet of its day only |
| **PT-10** Touch who is missing | The people of the last sheet of the same team (30 days back) are proposed present. One touch: half a day, absent. A new name is written on the spot |
| **PT-11** Names make the numbers | The lines by trade (`site_day_line.named`) are made from the names: nobody types both. A person of ours without a name stays an ordinary line. Adding a name takes one off the number typed for that trade |
| **PT-12** An older sender erases nothing | A sheet sent without `workers` (the phone app) keeps the names; the numbers it repeats for our people at work are not counted twice |
| **PT-13** One day per person | Present on one sheet, or half a day on two. More is refused, with the name |

**Tables** (V182): `crew_setting`, `site_worker`, `site_worker_name`, `site_day_worker`, and `site_day_line.named`.
**Not here**: overtime, wages, a clock, a position. HYDRA counts, it does not pay (D313).
**Code**: `field/crew/CrewNames` (list), `CrewSheet` (one sheet); front `crew-names` (panel), `crew-people` (in the form). Tests: `CrewNamesTest`, `crew.spec.ts`.

## The month of each person, the week that is checked (T217, T218)
| Rule | |
|---|---|
| **PT-14** Counted, not paid | « Par personne »: 1, ½ or A for each day, then days, absences and hours. No overtime, no wage: the rules differ from one source to another, and the gérant decides. A named half day counts for a half on both pages, so both say the same total |
| **PT-15** To sign | « Imprimer » adds a place to sign beside each person. Excel has it too |
| **PT-16** « C'est juste » | Who holds `FIELD_CHECK` on the chantier checks a week in one press, from the Saturday. It closes nothing: a sheet written or changed after it is said with its day, and the week can be checked again |

**Table** (V183): `crew_week_check`. **Code**: `CrewPersons`, `CrewWeeks`; front `crew-persons`, `crew-weeks`. Test: `CrewWeekTest`.

## « Hier sur vos chantiers » on Accueil (T219)
**PT-17** The last working day (on Monday: Saturday) for each active chantier that wrote a sheet in the last 30 days: our people and hours, each subcontractor apart (T353, SC5), the first quantity said. A chantier without a sheet comes first and opens the form of that day. Shown to the gérant and to who checks the work of their own chantiers; nothing to say = no card. **Code**: `CrewYesterday`, front `home/yesterday-card`. Test: `CrewYesterdayTest`.
