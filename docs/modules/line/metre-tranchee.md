# Trench quantities from the plan (proposal)

**Study of 29/12/2026, nothing is built.** No task or decision number is taken here. The example is invented.
It completes [`spec.md`](spec.md) (§6, §7) and [`../place/lignes.md`](../place/lignes.md). The map part is [`../place/carte-memoire.md`](../place/carte-memoire.md).

## 1. The idea in five lines
1. The office pastes the profile once: point, distance along the line, ground level, pipe level.
2. The foreman says « jusqu'ici » and « terre » or « rocher ». He types nothing.
3. HYDRA knows where the work stopped yesterday. Metres come from the plan, depth comes from the profile.
4. The office sees each quantity with its formula, then accepts or corrects it.
5. Only accepted quantities enter the attachement, in the unit of the contract: metre or m³.

**The phone never measures a length or a depth.** Its position only finds the place on a line already known.

## 2. Formulas
Sizes in metres. The pipe diameter is always the **outside** one (DE).

| Quantity | In words | Formula |
|---|---|---|
| Depth at a point | ground minus bottom of the pipe | `H = TN - FE` |
| Depth to dig | plus the bed | `D = H + bed` |
| Width | the smallest allowed, or pipe plus working space | `W = max(W min, DE + 2 × side)` |
| Section, straight sides | width × depth | `A = W × D` |
| Section, sloping sides | plus the two triangles | `A = W × D + s × D²` (`s` = opening per metre of depth, each side) |
| **Excavation** between two points | average of both sections × length | `V = (A1 + A2) / 2 × L` |
| Rock | the same, only on the stretches said in rock | ordinary = excavation − rock |
| Pipe | length, and the room it takes | `L` and `3.14 × DE² / 4 × L` |
| Sand | bed + pipe + cover, minus the pipe | `(W × (bed + DE + cover) − 3.14 × DE² / 4) × L` |
| **Backfill** | what is left to fill | `excavation − pipe − sand` |
| Soil left over | if all the soil can go back | `excavation − backfill` |
| Trucks | soil is looser in a truck | `left over × swelling` |

- **Cut at every point of the profile**, and where rock starts or ends. One mean depth for a long stretch is wrong: 18 % too low on a deep part of the test line.
- With straight sides and a straight ground between two points, the average is exact. With sloping sides it is a little high: 4 % when the depth goes from 1 m to 2 m (slope 0.5). Then add points.
- In ordinary ground the 10 cm bed is fine soil from the trench: it is dug, but it is inside the backfill, not in « sand ».
- Rock that cannot go back around the pipe is added to the soil left over, and other soil must come in. Who says so: the office.
- **Manhole**: count only the part of the pit outside the trench. Pit 1.5 × 1.5 × 1.8 = 4.05; already in the trench 1.26; to add 2.79 m³.
- **Two pipes in one trench**: one trench, two pipe lengths. The trench belongs to one line only.
- **Bored crossing**: pipe length, no trench, no backfill.
- If « fil d'eau » is the **inside** bottom of the pipe, add the wall (about 1 cm for a DE 160 PE pipe). Ask it when the profile is pasted.

### Worked example
Invented line, DE 160, width 0.60, bed 0.10, sand to 0.10 above the pipe, straight sides. 100 m, of which 20 m in rock.

| Place | Depth to the pipe | Depth to dig |
|---|---|---|
| Start, 500 | 1.30 | 1.40 |
| Rock starts, 540 | 1.467 | 1.567 |
| Rock ends, 560 | 1.55 | 1.65 |
| Stop, 600 | 1.675 | 1.775 |

Excavation **96.00** m³ = ordinary 76.70 + rock 19.30. Pipe 100 m, taking 2.01 m³. Sand 3.92. Backfill 96.00 − 2.01 − 3.92 = **90.07**. Left over 5.93, or 7.7 m³ in trucks with a swelling of 1.30.

## 3. « In rock, 10 cm more, then 10 cm of sand »
**Right, but not complete.** The pipe must rest on something soft along its whole length.

- **Rock**: dig at least 10 cm lower and fill it with fine material. The French text of 2003 says it for rock [1].
- **Ordinary ground too**: the French text of 2021 asks for a trench bottom at least 10 cm under the pipe unless the contract says otherwise [2]. Good excavated soil may be reused. The difference is the **material**, more than the 10 cm.
- **Around the pipe also**: sand under the pipe is not enough if stones fall on it. A French local rule asks for 20 cm above the pipe [3], another 10 cm [4].
- **Sand is not automatically paid.** Many contracts pay it only where the client agreed. So HYDRA keeps two answers: « sand was put » and « the client agreed ».

## 4. Rule, usage, contract
« Rule » here means a written French or European text. **It is a comparison: it does not bind a Tunisian contract** unless the contract names it.
I found no public trench text of SONEDE or of the rural engineering service, with two wide searches. The company's own contracts are the source.

| Subject | Written rule found | Usage | The contract must say |
|---|---|---|---|
| Width | France 2003: DE + 0.60 up to DN 600 [1]. France 2021, pipe up to 225 mm, no shoring: DE + 0.50; with shoring DE + 0.50 under 1.30 m deep, + 0.70 deeper [2]. EN 1610 (sewers): DE + 0.40 up to DN 225, + 0.50 up to DN 350, and 0.80 m from 1.00 to 1.75 m deep [5] | 0.60 m for small pipes, the width of the bucket. Wallonia also writes 0.60 [6] | the minimum, and the formula for larger pipes |
| Bed | 0.10 [1][2] | 0.10, sometimes 0.15 in rock | everywhere or only in rock; soil or sand |
| Cover of sand | contract | 0.10 to 0.20 above the pipe | the height |
| Weak ground | at least 0.20 deeper [1] | stones or cloth | who orders it |
| Warning mesh | 0.30 above the pipe [2]; 0.60 under the ground in the 2003 text [1] | blue, for water | the height |
| Safety | France: support when deeper than 1.30 m **and** width at most 2/3 of the depth [7] | slopes when there is room | the Tunisian text: **not found, ask the engineer** |
| Section paid | — | the theoretical one of the profile; what is dug outside it is the contractor's cost | theoretical or real |
| Swelling | no official table | 1.10 sand, about 1.25 to 1.30 clay, 1.50 to 1.70 rock [8]; one flat 1.20 in Wallonia [9] | normally not paid: volumes are « in place » |

**Metre or m³?** Both exist. When the trench is paid by the metre, the bill needs metres and « sand: yes or no », not m³.
The m³ then serve the company: cost, sand to order, trucks, price of the next offer. **So correct metres come first.**

## 5. Settings of the company, copied to each contract
| Setting | Default proposed |
|---|---|
| Unit paid for excavation, rock, sand, backfill | the unit of the article in the bordereau |
| Smallest width · working space each side | 0.60 · 0.20 |
| Two pipes in one trench | sum of DE + 0.75 |
| Bed · where | 0.10 · everywhere |
| Where sand | rock and road crossings |
| Sand above the pipe | 0.10 |
| Slope of the sides | 0 (straight) |
| Swelling, ordinary · rock | 1.30 · 1.50 |
| Section paid | theoretical |
| Pipe level given | outside bottom of the pipe |
| Difference between site and office that asks for a reason | 5 % |

A change never touches a quantity already accepted: the settings used are kept with the calculation.
Effect of a wrong setting on the test line: width 0.70 instead of 0.60 gives **+17 %**, 10 cm deeper +7 %, sides open by 0.25 +60 %. **The width matters more than the GPS.**

## 6. What the GPS can do
A phone is often within about 5 m under open sky, worse near walls and trees [10]; a recent paper says 3 to 10 m [11]. Height is worse: one field test gives a vertical error of 19 m at 95 % for the simple signal, 7 m after correction [12].

| 5 m of error at one end, trench 0.60 × 1.40 | 50 m | 200 m | 1 km |
|---|---|---|---|
| Error in m³ | 4.2 | 4.2 | 4.2 |
| Error in % | 10 | 2.5 | 0.5 |

The error is the same in m³ for any length, and doubles in the worst case if both ends are wrong. It does not add up day after day: tomorrow starts where today stopped.

Simulated on the invented line, 68 % of the positions within 4.9 m:

| Use of the phone | Result | Verdict |
|---|---|---|
| Find the place on the known line | half of the errors under 2.2 m, 95 % under 6.3 m | **Good to see every day** |
| Add positions to get a length | 200 m become 222 m (a position every 10 m) | Never |
| Two altitudes to get a depth | typical error 4.8 m for a trench of 1.30 m | Never |
| Choose between two lines 3 m apart | wrong line one time in three | Ask the person |
| Two lines 10 m apart | wrong 6 % of the time | Ask, or keep yesterday's line |

Real errors come in groups (trees, walls), so a test on a real site is still needed.

- **To see every day**: the place found by the phone, rounded to the marks of the line (10 m). Within about 10 m.
- **To pay**: the end is a point of the plan or a measured distance, accepted by the office and signed. Never a GPS point.

## 7. What a person must say
| Fact | Gesture |
|---|---|
| Where it stops | « Jusqu'ici », already proposed. « Pas ici ? » gives five near places |
| Ordinary or rock | one press; « Les deux » shows five pieces, press those in rock |
| What moved forward | same as yesterday, one press to change |
| Water, danger, broken pipe | « Problème »: photo, voice |
| A hole left behind | said when he starts further than yesterday: « Trou laissé ici ? » |
| Anything unusual | voice. A person listens; HYDRA does not write it down |

Earth is proposed by default. If rock is forgotten the subcontractor loses money, so he sees « Terre » written on the sending page.

## 8. When something is wrong
| Case | HYDRA does |
|---|---|
| No network | keeps all in the phone, sends alone later. Metres can be shown, the office calculates |
| No profile | metres only. m³ show « — : il manque le profil ». Never an invented depth |
| Levels and depth do not agree | refuses the point when pasted: « TN − FE = 1,30, écrit 1,60 ». Tolerance 2 cm |
| New version of the profile | new days use it. Accepted days keep the old one. The office sees the difference |
| Pipe laid deeper | the office gives the difference and a reason, photo with a ruler. **Two volumes**: paid (project) and real (cost) |
| Subcontractor and office disagree | both figures stay with names and dates. The agreed part goes on, the rest waits: « C'est chez… » |
| Same metres twice | one stretch, one step, one line: counted once. The day sheet and « Mesurer » must read the same stretch |
| Two foremen say overlapping metres | only the new part is counted, the common part is shown |
| Backfill said before the test | accepted as a fact, with a warning. Not billed if the contract asks for the test first |

## 9. Steps, in order of value
| # | Step | Effort | Risk | Needs first | When |
|---|---|---|---|---|---|
| 1 | Keep the levels when points are pasted, check `TN − FE = depth` | small | low; today they disappear without a word | — | **before the test** |
| 2 | Same metres counted once between day sheet and « Mesurer » | medium | touches what is billed | — | **before the test** |
| 3 | Rock and sand said by stretch, in metres (T369, `../place/lignes.md` LI16) | medium | phone and server together | 2 | **done** |
| 4 | Phone proposes « jusqu'ici » by itself | medium | bad place accepted by habit | GPS test on a real line | after |
| 5 | Settings and calculation, formula visible | medium | wrong width = wrong everywhere | 1, answers of §10 | after |
| 6 | Profile drawing with the stretch of the day | small | none | 1 | after |
| 7 | Accept or correct with a reason, both figures kept | medium | right to accept own work (R13) | 5 | after |
| 8 | Attachement by metre or m³ from accepted stretches | medium | billed twice | 2, 7 | after |
| 9 | Real m³ for cost, sand and trucks | small | read as a bill | 5 | later |
| 10 | Slopes, manholes, two pipes | medium | rare cases slow the usual one | 5 | later |

The subcontractor has no account yet: our foreman says it for him, with the subcontractor's name on the entry. The same page works for him the day he has one (planned when three ask).

## 10. Questions for the owner and the client's engineer
| # | Question | Answer recommended |
|---|---|---|
| 1 | Is the trench paid by metre or m³? | Follow the article of the bordereau. Metre if nothing is written |
| 2 | Width for larger pipes: is the extra added to 0.60 or to the pipe? | Have it written: `max(0.60, DE + 0.40)` to work, the contract's sentence to be paid |
| 3 | Are the 10 cm of bed paid, and in all grounds? | Dug everywhere; paid only if an article says so |
| 4 | Who decides that it is rock, with which proof? | Photo the same day; the client's agent signs the list of stretches before the pipe is laid |
| 5 | Deeper or wider than the project: who pays? | Nobody without a written agreement. Keep both volumes |
| 6 | From which depth: slopes or support? | The engineer decides before work starts. Real section for cost, theoretical for the bill |
| 7 | Two pipes in one trench: counted on which line? | Once, on the deeper line |

## 11. Not sure
- No Tunisian public text was found; the Tunisian safety rule for trenches is not checked.
- EN 805 (water pipes) was not read; it is sold. EN 1610 values come from a technical site, not from the standard itself.
- The GPS part is a calculation. No phone was tested on a real line.
- The formulas give the volume of the drawing. How far a real trench differs from it is not measured.

## Sources
[1] [Fascicule 71, 2003](https://www.bulletin-officiel.developpement-durable.gouv.fr/documents/Bulletinofficiel-0030524/F71_2012-05-30.pdf), art. 37.3.6, 37.3.7, 66 ·
[2] [Fascicule 71, May 2021](https://www.bulletin-officiel.developpement-durable.gouv.fr/documents/Bulletinofficiel-0032078/F71_2021-10-07.pdf), table 2, art. 6.8.3.1 ·
[3] [Mauges Communauté](https://www.maugescommunaute.fr/wp-content/uploads/Prescriptions-Techniques-reseaux-AEP-MC.pdf) ·
[4] [SIVOM SAGe](https://data.geopf.fr/annexes/gpu/documents/DU_31580/6c5119de45cdc03f0f68a4683914ab4e/31580_info_lin_19_01_aep_20220602.pdf) (search summary) ·
[5] [Trench width, Unitracc](https://www.unitracc.com/technical/books/rehabilitation-and-maintenance-of-drains-and-sewers/structure-and-limiting-conditions-of-sewer-systems-historical-outline/methods-of-construction-en/open-cut-methods-en/trench-width-en) (search summary) ·
[6] [Qualiroutes, chapter P](https://qc.spw.wallonie.be/fr/qualiroutes/doc/Qualiroutes/Chapitre%20P.pdf) (search summary) ·
[7] [Code du travail R4534-24](https://code.travail.gouv.fr/code-du-travail/r4534-24) ·
[8] [Swelling values](https://travail-industrie.com/outils/calculateur-terrassement-foisonnement) (a tool, not a standard) ·
[9] [UVCW](https://uvcw.be/environnement/vos-questions/art-7817) ·
[10] [gps.gov](https://www.gps.gov/systems/gps/performance/accuracy/) (4.9 m; search summary, page not opened) ·
[11] [Sensors 2024](https://pmc.ncbi.nlm.nih.gov/articles/PMC11055102/) ·
[12] [Sensors 2022](https://www.mdpi.com/1424-8220/22/24/9879) (search summary).
