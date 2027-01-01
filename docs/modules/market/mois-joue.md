# Le mois joué : one month, from the first photo to the bank (T409)

`frontend/e2e/stories/409-the-month.mjs` plays November 2026 on one chantier, in the real application, with a server whose clock moves (`clock.sh`). People and things are invented. Every figure is counted by hand at the top of the file, from the plan and the two contracts; none is read in HYDRA. One millime of difference and it ends with 1.

| Day | Who | What |
|---|---|---|
| 1 | Gérante | The price of the rock: whole for the client, a supplement for the subcontractor |
| 3, 4 | Chef de chantier (phone) | Trench 0 to 48 m, then to 100 m. The rock begins one day at 40 m and ends the day after at 60 m |
| 5 | Conducteur | Accepts both stretches, measures the rock |
| 9, 10 | Chef, conducteur | A dark photo is refused, the phone says why; the new one is corrected from 130 to 126 m, with a reason |
| 12 | Gérante | The client accepts the rock, with the page he signed |
| 17 to 21 | Chef, conducteur | The pipe, 126 m |
| 30 | Chef de projet | « Papiers du mois »: two drafts in one press; then the attachement is validated and the décompte issued |
| 30 | HYDRA | « Égal ou pas ? » (T412): « pas égal » before the two papers, « égal » after |
| 3, 15/12 | Finance, who approves | The subcontractor is paid, the client paid |
| 15/12 | Chef de projet | 10 m typed from memory on a second attachement: « pas égal », and the page names the line, − 10 m, − 1 185,000 |

| | Subcontractor | Client |
|---|---|---|
| Trench | 123,69 m³ × 6,125 = 757,601 | 104,39 m³ × 10,375 = 1 083,046 |
| Rock | 19,30 m³ × 20,250 = 390,825 | 19,30 m³ × 45,650 = 881,045 |
| Pipe | 126 m × 118,500 = 14 931,000 | 126 m × 148,750 = 18 742,500 |
| Works HT | 16 079,426 | 20 706,591 |
| TVA 19 % | 3 055,091 | 3 934,252 |
| Retention 10 % of TTC | 1 913,452 | 2 464,084 |
| To pay | **17 221,065** | **22 176,759** |

Margin 4 627,165. Bank 50 000,000 + 22 176,759 − 17 221,065 = 54 955,694.

Play it: build the jar and `frontend/dist`, then the commands of `docs/product/INVENTED-MONTH.md` with `409-the-month.mjs`. About two minutes.
Found and repaired: « Papiers du mois » counted the two marks of the rock as work that waits for a check (`MonthPapersTest.theMarksOfTheRock…`).
Not played: the screens of the phone itself (the story speaks to the server as the phone does; its screens have their tests in `hydra_v0`), an advance, tubes given to the subcontractor (`199-invented-month.mjs` does).
Good to know: each stretch is rounded to 0,01 m³ when it is accepted. Two stretches cut anywhere may differ by 0,01 m³ from one long stretch; the paper adds what was accepted.
