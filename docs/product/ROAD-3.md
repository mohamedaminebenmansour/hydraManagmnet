# The next twenty steps: easy enough for the first real month

> 26/12/2026, claude. Asked by the owner: study the design, look at the products like ours, think as a business man, an architect and a designer, « pointage » included; write the best plan, build the first ten steps.
> It follows [`ROAD-2.md`](ROAD-2.md). Invented names and figures only.

## 1. The verdict
HYDRA has the modules. Three things still make a company go back to its Excel and its notebook:

1. **The notebook of the day (« pointage »).** It is the first paper of a chantier and the reason why a chef opens something every evening. HYDRA had the sheet of the day, by trade, but no page « who was there this month », and no way to touch « absent ».
2. **Places that still feel old**: fourteen settings in one line, small windows that do not look like the rest, two pages for the same balances.
3. **Nobody sees the result of writing.** The chef writes, the gérant does not see it the next morning. What nobody reads is no longer written after two weeks.

## 2. What others do, and what we take
Read on 26/12/2026. Most pages found are written by sellers: they say what exists, not what works. No measured comparison of « a foreman enters a crew » was found, and no product made for Tunisian hydraulic works.

| Seen | Where | HYDRA |
|---|---|---|
| The foreman points the whole crew, not each worker on a phone | [ClockShark](https://www.clockshark.com/Blog/timesheet-app-for-construction), [Workyard](https://www.workyard.com/blog/best-construction-time-clock-apps) | **Yes.** One phone per team: « Tous présents », then touch who is missing |
| Works without network, sends later | the same, and [a guide from Senegal](https://kolonell.com/fr/blog/logiciel-gestion-chantier-btp-senegal-2026): the condition of success, before the price | **Yes.** The sheet already waits on the phone |
| Hours go out for the pay | [Organilog](https://organilog-chantier.com/fonctionnalites/) | **Yes, an Excel and a paper to sign.** Never the pay itself (`01`, NEVER) |
| Position by GPS, photo of the face, fingerprint | Workyard, busybusy | **No.** Counting hours is simple; position, photo and body data ask for a declaration ([guide](https://esperoo.tn/blog/pointeuse-mobile-tunisie), to be confirmed), and a chef who feels watched stops writing |
| The daily log is hidden four levels deep | said of [Procore by a competitor](https://buildlogapp.com/blog/best-construction-daily-report-software-2026.html) | One touch from « Accueil » |
| Fewer touches, larger targets, workers finish alone | [CMAA, interviews of workers](https://www.cmaanet.org/sites/default/files/resource/Rethinking%20Procurement.pdf) | 48 px targets, a click budget in each step |
| « Workers are not against technology, they are against losing time » | [Rhumbix](https://rhumbix.com/blog/why-construction-firms-dont-digitize-myth-3) | The day of a team that is complete: two touches |

**Overtime is not calculated.** The rates found disagree (25 %, or 25/50/100 %) and the agreement of the building trade was not found. HYDRA shows days and hours; the accountant decides.

## 3. « Pointage »: the choice
| Question | Choice | Why |
|---|---|---|
| A new sheet? | No. The sheet of the day, read by month | Typed once |
| Names? | **Off.** The gérant may switch them on, for our own employees only (OM1). Never the people of a subcontractor | OM1 already says it: « only if the company asks » |
| What is kept of a person | A name or a surname used on site, and a trade. No identity number, phone, photo, position or wage | The least that does the work |
| Names and numbers by trade | The names **make** the numbers. Nobody types both | One truth |
| Who sees | Who already sees the sheets of the chantier. No new right | — |
| A person leaves | Archived; « Effacer le nom » takes the name out for good | A company must be able to answer such a request |

## 4. The twenty steps
| # | Task | Step | Who gains | State |
|---|---|---|---|---|
| 1 | T214 | **« Pointage » of the month**: trades × days, days without a sheet in view, Excel, print | Conducteur, bureau | first ten |
| 2 | T215 | **« Nos gens »**: the switch, the list, a trade each, erase a name | Gérant | first ten |
| 3 | T216 | **By touch on the sheet**: « Tous présents », absent, half a day | Chef de chantier, chef d'équipe | first ten |
| 4 | T217 | **The month of each person**: days, halves, absences, hours; a paper to sign | Bureau, comptable | first ten |
| 5 | T218 | **« Semaine vérifiée »**: who read the week, and what changed after | Conducteur | first ten |
| 6 | T219 | **« Hier sur vos chantiers »** on Accueil: people, quantities, sheets missing | Gérant | first ten |
| 7 | T220 | **Settings in four groups** in place of fourteen tabs | Gérant | first ten |
| 8 | T221 | **One window**: the small windows look and close like the panels, whole screen on a phone | All | first ten |
| 9 | T222 | **Every list complete**: Excel and pages where they were missing | Bureau, magasin | first ten |
| 10 | T223 | **One page of balances**, and the last design faults seen | Finance, gérant | first ten |
| 11 | T224 | The touch pointage in the phone app, without network | Chef | needs the phone project |
| 12 | T225 | Advances given to a person beside the days worked, never a pay | Bureau | after the owner answers Y-16 |
| 13 | T226 | Import the list of people and the first month from the company's Excel | Bureau | |
| 14 | T227 | Machines by touch: present, down, gone; the picture of the counter | Chef | |
| 15 | T228 | Planned against present: tomorrow's teams, chosen today | Conducteur | |
| 16 | T229 | One page to print per chantier for the weekly meeting | Chef de projet | |
| 17 | T230 | Arabic words on the pages of the site (the phone has them already) | Chef d'équipe | |
| 18 | T231 | Three people, five timed tasks, faults corrected | All | needs people |
| 19 | T232 | The month beside the Excel: one real chantier, differences explained | Company | needs the real server |
| 20 | T233 | What it saved: hours and errors before and after, the price tested with three companies | Owner | after 19 |

Steps 18 to 20 need people, not code. **They are worth more than any other step.**

## 5. How we know it is good
| Measure | Today | Goal |
|---|---|---|
| Touches for a complete team | 2 (by trade) | 2, with names too |
| Touches for one person absent | 3 and typing | 3, no typing |
| Find who was absent on a day | open one sheet per team | one look at the month |
| Days of the month without a sheet | nobody sees them | on « Accueil » the next morning |

## 6. For the next AI who reviews
Read `docs/modules/field/pointage.md`, then `git diff` of each branch against the one before (list in `TASKS.md`). Try to break these: a name of a subcontractor's worker entering HYDRA; a person counted twice the same day;
an old phone erasing names; a sheet changed after « Semaine vérifiée » without a trace; a name visible to somebody who does not see the chantier; an erased name still readable in « Historique ».
