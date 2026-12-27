# The next thirty steps: the place holds everything

> 27/12/2026, claude (account2). Asked by the owner after road 6: work that jumps, the order of the steps, the problems (time, cost, how often, solution), a warning before a difficult place, a map that carries everything without becoming heavy, the map without network, « make plan for next 30 steps, then code the next 10 ». It follows [`ROAD-6.md`](ROAD-6.md). Rules of the screens: [`suite.md`](../modules/place/suite.md), [`problemes.md`](../modules/place/problemes.md), [`carte.md`](../modules/place/carte.md), [`hors-ligne.md`](../modules/place/hors-ligne.md). Invented names and figures only.

## 1. The verdict
| Seen by | What it says |
|---|---|
| **Business man** | The memory of problems is the first thing here that a competitor cannot copy: no source we found gives the time and the cost of a problem by kind. After one year, the company of the first test owns numbers that nobody has. The danger: ask ten questions for one problem and get none. So: **one photo, one kind, one place**; time is counted by HYDRA; hours and cost are asked only when it is solved |
| **Hydraulic engineer** | « Step 2 is done, so step 1 is done » is true for **work** (a pipe cannot lie in a trench that is not dug). It is **false for a test**: backfill does not prove that the pressure test was made. HYDRA deduces work, never a proof. This is the most dangerous mistake of the idea, and it is closed by step 1 |
| **Subcontractor** | A problem says **what, where, since when**. It never says « whose fault ». The page shows who waits for whom, for both sides |
| **Architect** | One place = one line + two distances. Progress, photo, problem, difficult place, test and measure all meet there. No new graph database: the « knowledge map » is a question asked to tables that already exist |
| **Map expert** | A map dies from too much, not from too little. Few layers open, near points grouped, the oldest left out, and a list beside it. The server sends limits, the browser draws only what is seen |
| **Designer** | One colour = one meaning (blue seen, green measured, red problem, orange to prepare). Everything on the map is also in words under it |

**Where the idea is weak, and what we do**
| Idea | Why it can fail | Choice |
|---|---|---|
| « The owner sees the times of the workers and who is not on site » | Following people by GPS destroys the trust of the teams, and a declaration to the INPDP may be required. A phone left in a car also lies | HYDRA keeps the time and the place of a **photo that a person sends**. It never follows a person. Hours stay on « Pointage » |
| « Recommend what to do » | A machine that recommends without knowing the ground is wrong with confidence | HYDRA shows **the last solutions that worked here**, with their time. A person chooses |
| « Everything on the map » | 5,000 pins are not information | Layers, groups, limits, 60 days |
| « Map offline » | OpenStreetMap forbids to download its streets in advance | Our own data works offline; streets only with a file we have the right to use (step 24) |

## 2. The problems of laying a pipe
From the pages read (§3) and from the practice of the trade; **an engineer of the company must correct this list** (question Y-20). « HYDRA » = what the steps of this page keep.

| Problem | First sign | What avoids it | HYDRA |
|---|---|---|---|
| Existing network not on the plan (water, electricity, telecom, gas) | Warning net, cable, humid ground | Ask the owners of the networks, dig by hand to find it before the machine | Difficult place + warning |
| Rock | The machine stops, the bucket slips | Trial pits; breaker reserved; price of rock in the contract | Difficult place, problem, hours |
| Water in the trench | Soft bottom, walls that move | Ground water survey, pump and outlet ready | Difficult place, problem |
| Trench that collapses | Cracks at the edge, earth stored too near | Shoring or slope, earth away from the edge. **Danger of death: stop first, write after** | Problem « urgent » |
| Bottom soft or wet after rain | Boots sink | Check again after rain, replace the bad ground | Photo before laying |
| Bad bed, stones against the pipe | Stones visible | Sand or selected earth, photo before the pipe | Photo before covering |
| Wrong slope or level (gravity) | Water stands, level different from the plan | Check the level of the two ends **before** starting; laser each day | Difficult place « Raccordement » |
| Joint badly pushed or dirty, gasket out | Mark of the socket visible | Clean, grease, mark the depth | Problem kind « Joint ou soudure » |
| Bad weld (PE) | Bead not regular, weather | Welder qualified, record of the welds, test | Same |
| Bend or tee without anchor | The pipe moves at the test | Concrete block dry before the pressure | Difficult place « Butée » |
| Pipe that floats | Empty pipe, water in the trench | Partial backfill, ballast | Problem |
| Pipe damaged by the bucket or in storage | Scratch, crack | Look at each pipe before it goes down | Problem + loss of material |
| Test that fails | Pressure drops | Look first at valves, plugs, manholes, air: the pipe is often not the cause | Test never deduced |
| Backfill before the test | Nobody can find the leak | Hold point before covering | Step 8 |
| Compaction too low, road that sinks | Settlement after rain | Layers, test of compaction | Existing « Essais » |
| Material missing (pipe, gasket, valve) | The team waits | Need by line, days of stock | T257, step 18 |
| Machine broken | — | Rental ready, maintenance | Existing « Engins » |
| Road or river crossing without permit | Police, stop | Permit asked weeks before | Difficult place + warning |
| Neighbour or owner who refuses | Access closed | Paper signed before | Problem « Accès » |
| Plan different from the ground | Points do not fit | Survey before, plan corrected | Problem « Erreur de plan », extra work |
| Jump: a piece left behind | Two teams, a hole between them | Write why, look at it each week | Step 2 |
| Connection of two pieces (tie-in) | Levels or diameters differ | Survey both ends before closing | Hole + difficult place |
| Late answer of the client or the engineer | — | Date of the question written | « Qui attend quoi » |
| Weather | — | Contract: days of bad weather | Existing « Arrêts » |

## 3. What others do, and what we take
Read on 27/12/2026, partly pages of sellers and summaries: they say what exists, not that it works.

| Seen | Where | HYDRA |
|---|---|---|
| Hold points of a buried pipe: bottom, bed, line and joints, test **before** final backfill, after | [What the backfill hides](https://www.wateronline.com/doc/what-the-backfill-hides-why-hold-points-are-an-owner-s-only-real-window-into-a-buried-sewer-0001) | Step 8 |
| Expose the crossings and survey the connections before the first bucket | [Before the first bucket](https://www.wateronline.com/doc/before-the-first-bucket-part-three-readiness-checks-that-move-a-sewer-project-s-costliest-surprises-out-of-the-trench-and-back-to-the-desk-0001) | Step 7 |
| Ground, water, unknown networks as the first causes | [Top ten challenges](https://www.wateronline.com/doc/top-ten-challenges-in-water-and-wastewater-construction-projects-0001), [National Academies](https://www.nationalacademies.org/read/27860/chapter/3), [SMABTP](https://www.smabtp.fr/sma/upload/docs/application/pdf/2023-03/desordre_meconnaissance_reseaux_enterres_n2-v3_fiche_tp.pdf) | Default kinds, step 3 |
| Teams that jump lose time, and the connections are the slow part | [CII RT-334](https://www.construction-institute.org/rt-334), [PHMSA](https://www.phmsa.dot.gov/technical-resources/pipeline/pipeline-construction/phases-pipeline-construction-overview) | Step 2. We found no reliable number of the loss |
| Few causes make most of the delay | [47 studies compared](https://www.emeraldinsight.com/insight/content/doi/10.1108/ECAM-01-2019-0024/full/html) | Step 5: the kinds sorted by lost hours |
| Near points become one, with a number; not at the closest view; a touch opens them | [Google Maps](https://developers.google.com/maps/articles/toomanymarkers?hl=en) | Step 10, same idea, own code |
| Streets: no download in advance, name written, may stop | [OpenStreetMap](https://operations.osmfoundation.org/policies/tiles/) | `hors-ligne.md` |
| Offline streets from an own file | [flutter_map](https://docs.fleaflet.dev/tile-servers/offline-mapping) | Step 24, licence to check |
| GPS: about 5 m under open sky, worse near walls and in a trench | [GPS.gov](https://www.gps.gov/systems/gps/performance/accuracy/) | The accuracy is always written beside the place |
| Progress, photos and problems by distance on a pipe | [Epilogue](https://projectconsulting.com/epilogue/pipelines-facilities) | Same idea exists for large pipelines. We did not find it joined with a caisse and a décompte |

## 4. The thirty steps
| # | Task | Step | Who gains | State |
|---|---|---|---|---|
| 1 | T265 | **The order of the steps**: work before is said with it, a test never | Chef | built, `feature/route-7` |
| 2 | T266 | **Jump and hole**: continue, fill the hole, or start elsewhere and say why | Chef, conducteur | built, `feature/route-7` |
| 3 | T267 | **A problem at its place** on the line, with kinds chosen by the company | Chef, sous-traitant | built, `feature/route-7` |
| 4 | T268 | **From « it happened » to « solved »**: time, hours lost, cost, what worked | All | built, `feature/route-7` |
| 5 | T269 | **« Problèmes »**: how often, how long, how much, Excel | Gérant | built, `feature/route-7` |
| 6 | T270 | **« Déjà vu »**: what worked last time, said when the problem is written | Chef | built, `feature/route-7` |
| 7 | T271 | **Difficult places** on the line, what to prepare, a warning before the team arrives | Conducteur | built, `feature/route-7` |
| 8 | T272 | **Before covering**: the test and the photo that are missing | Chef, bureau | built, `feature/route-7` |
| 9 | T273 | **Touch a place**: everything that happened there | Gérant, métreur | built, `feature/route-7` |
| 10 | T274 | **The map by layers**, near points grouped, filters | All | built, `feature/route-7` |
| 11 | T275 | **The control tower**: all the chantiers on one map, inside « Ce soir » | Gérant | built, `feature/route-7` |
| 12 | T231 | Three people, five timed tasks, faults corrected | All | needs people. **Before more code** |
| 13 | T259 | The phone app: « Jusqu'où ? », problem, pieces, without network (`hors-ligne.md`) | Chef | built, `hydra_v0` `feature/site-place`; not on a real phone |
| 14 | T276 | The voice of the owner on a place of the map | Gérant | built, `feature/road-7-site` |
| 15 | T232 | One real month beside the Excel | Company | the real server and the agreement |
| 16 | T277 | A problem and a difficult place on a **reservoir**: on its piece | Conducteur | built, `feature/road-7-site` |
| 17 | T278 | One page of strategy: every choice of the follow-up, « simple » or « strict » in one touch | Gérant | after 15: which choices are really changed? |
| 18 | T279 | Material needed for the metres that come, against the stock of the chantier | Magasin | needs « Besoins » for each article |
| 19 | T263 | The attachement with its coloured line, printed | Métreur, client | T254 used |
| 20 | T280 | The money of a metre: measured, in an attachement, in a décompte. Paid is known for a décompte, not for a metre | Gérant, métreur | after 19 |
| 21 | T281 | Dates on the line: planned against seen | Conducteur | T235 used |
| 22 | T282 | The papers of a difficult place: permit, letter, plan of the network, with its date of end | Conducteur | T271 used |
| 23 | T283 | Lines from a file: KML, GPX, DXF, national coordinates | Bureau d'études | one real file |
| 24 | T284 | Streets without network, from a file with a clear licence | Chef | 13, licence |
| 25 | T260 | « Ce soir » sent as a notice at an hour chosen | Gérant | 15: is it read? |
| 26 | T262 | Concrete delivered against the plan of the piece | Conducteur | T256 used |
| 27 | T261 | Trucks counted with one touch | Magasin | asked by one site |
| 28 | T180 | The link of a subcontractor: his metres, his problems, what he waits for | Sous-traitant | three who want it, the lawyer |
| 29 | T233 | What it saved, the price tested with three companies | Owner | after 15 |
| 30 | T194 | The second company | Owner | after 29 |

## 5. How we know it is good
| Measure | Good | Bad: what we do |
|---|---|---|
| Problems written each week by a team that has some | 1 or more | None: too many questions, or fear. Ask them |
| Problem said from the phone | under 40 seconds | Remove a question |
| Problems solved with a solution written | 7 of 10 | The solution is asked by voice |
| Warnings of a difficult place followed | half | The number of days is wrong: change the setting |
| Holes older than ten days without a reason | 0 | Said in « Ce soir » |
| Opening the map with 200 points | under 2 seconds on a phone | Fewer days |

## 6. For the next AI who reviews
1. What is **deduced** or **seen** never pays: no amount reads `lin_seen`.
2. The cost of a problem is an estimate of a person. It is in no account, no margin and no décompte. Test: `SiteProblemTest`.
3. A test is never deduced (`StepNature.PROOF`). Do not « simplify » this.
4. A problem is a ticket. Do not make a second system: `plc_problem` only adds the kind, the place and the numbers.
5. No person is followed on the map, no score of a person or a subcontractor is shown.
