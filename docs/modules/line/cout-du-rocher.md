# Ce que le rocher a pris : days, metres, machine hours and fuel (T402)

Where: « Avancement → Rocher », under the list of the rock. Read with `SITE_DAY_READ` on the chantier. Nothing is written here and there is no amount.
It answers: how much slower is the rock than the earth, and what did it ask from the machines?

| Rule | |
|---|---|
| CR1 | **A metre has one day**: the first day that said it open. Its ground is the last word (the site, then the measure of the office). So the metres are those of « Tranchée », never twice. |
| CR2 | **No known day, no guess.** A trench deduced from the pipe, a rock that only the office measured, a rock whose beginning and end were said on two days: « Ouverts sans jour connu », in no figure. |
| CR3 | **A day is of one kind**: rock, earth, rock and earth, ground not said (on a part of its metres, without rock and earth together), or no metre said (the machines were on the article of the trench). HYDRA never shares the hours of a day between two grounds. |
| CR4 | The hours and the fuel are those of the sheets of the day (`site_day_line`), for all the teams of the chantier. A machine that waited counts its 0 hours. |
| CR5 | A machine on an article that no trench of this chantier ever had did another work: shown with its article, not counted. Without an article, or when no trench names one, it is counted. |
| CR6 | **Not said is « pas dit », never 0**: no sheet, no machine on it, or no fuel. A total says on how many days it was said (« dit 3 jours sur 5 »), and « au moins » when the fuel of one machine is missing. |
| CR7 | « Par mètre » uses only the days where the thing was said; the fuel, only the days where every machine said it. |
| CR8 | **Every figure opens its days**: the metres and their place, each machine, what is missing, and the sheet of that day. Their sum is the figure. |
| CR9 | The whole chantier or one month; « Exporter Excel » gives one line for each day, « pas dit » written in the cell. |

A refused entry takes its metres away (RC16); the machines of that day stay, as « Aucun mètre dit ».

Touches: 1 to see the days of a figure, 2 to reach the sheet.

Code: `place/RockCostMath` (days and sums, no database), `place/RockCost`, `place/RockCostController` (`GET /api/places/rocks/cost`, `/export`); front `place/rock-cost.component`, `rock-cost-words.ts`, `rock-cost.api.ts`. No table, no migration.
Tests: `RockCostTest`, `rock-cost.spec.ts`, robot `frontend/e2e/stories/402-what-the-rock-took.mjs`.
Not done: an amount (the cost of an hour is in « Heures par métier » and in the machines, for who reads the costs); hours shared inside a mixed day; two kinds of rock.
