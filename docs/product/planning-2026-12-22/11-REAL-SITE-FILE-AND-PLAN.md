# What a real site file teaches, and the plan

Written on 23/12/2026 (account2). Documents only, **nothing here is approved**. Two questions of the owner:
is the specification of the line (T84, `docs/modules/line/spec.md`) correct, and what is the plan of an expert from today to the future?

I compared the specification with the complete paper file of one water network, almost finished: map, plans, long profiles, factory tests, delivery notes, reports,
measures, pressure and concrete tests, planning. The file is private. **Only general lessons are here; every figure of an example is invented.** Counts of points and files are real.

> **State of 23/12/2026, evening:** stage 1 is finished (T87, T79, T88, T85, T65) and a part of N4 is built (T96). See [12-STATE-2026-12-23.md](12-STATE-2026-12-23.md) §6.

## 1. The answer in seven lines

1. The idea of the line is **right**: site, measure, bill and money are one chain, and the real papers follow the same chain.
2. The specification is **not ready to be coded**. Ten points must change (§4). Three would give wrong money: supply is missing, an over-billed quantity is hidden, a partly signed quantity is lost.
3. The real unit is not the distance. It is **« from point 12 to point 35 »** of a profile, one short segment after another.
4. The first useful thing is **not a map**. It is a list of the sections with what is laid, tested, billed. The site already keeps it in Excel, in three copies that differ.
5. Half of the story happens **before** the trench: pipe tested at the factory, delivered, checked, billed. HYDRA does not see it.
6. Now: finish what is open, in this order: T87, T79, T88, T85, T65. If the trial site works under a main contractor, **T26 comes before the closed month**.
7. Then five small steps (N1 to N5) give the network without a phone and without a map. Phone and map come after, and are cheaper then.

## 2. How a real pipe project works

```mermaid
flowchart TD
  A[Long profile, approved: points, levels, depth, pipe] --> S((Segment: point 12 to 13))
  F[Factory test: lot, metres] --> L[Delivery note: lot, metres]
  L --> R[Report of the client: metres seen on site]
  R --> B1[Bill: SUPPLY of pipe]
  L --> K[Pipe on site]
  K --> S
  S --> T[Trench, sand bed, laying, backfill]
  T --> P[Pressure test: point 1 to 35]
  T --> M[Measure: segment by segment]
  P --> M
  M --> PL[Coloured plan of the attachement]
  M --> B2[Bill: WORKS]
  M --> ST[Attachement of the subcontractor]
  B1 --> D[Décompte]
  B2 --> D
  D --> C{Who pays?}
  C -->|the client| BK[Our bank]
  C -->|a main contractor| MC[His account: our share, minus his supplies]
  MC --> BK
  ST --> O[What we owe]
  K --> X[Balance: delivered - laid - counted]
  M --> X
```

Two rivers of money meet in one décompte:
- **Supply**: proved by the lot, the delivery and the report. It has **no place on the map**.
- **Works**: proved by the segment, the test and the measure. It has a place.

T84 describes the second river only.

## 3. What the papers say

| # | Seen in the real papers | What HYDRA must learn |
|---|---|---|
| 1 | The measure sheet has one row per point: number, distance to the last point, trench, laying, sand, tested. 99 % of the rows are « done » or « not done », almost never a part | The segment between two points is the natural grain. No need to type distances |
| 2 | Points are about 26 m apart. A network has thousands of them, in tens of sections | Typing by hand is impossible: **import first** |
| 3 | Numbers start again at 1 on each branch, and even inside one profile when the pipe changes | A point has a number **inside its section**, never alone |
| 4 | The same small branch has one number on the drawing and another in the list | A section needs its own id. A name is only a label |
| 5 | One profile exists in several versions (« updated », « final », « new »), and most files exist twice | One version in use, the others « replaced », with date and who approved |
| 6 | The profile already gives ground level, pipe level, depth and running distance. I recalculated the depth of 5,368 points: **9 are wrong** | A computer check at import is quick and finds real errors |
| 7 | Two pipes in one trench: the trench is paid once, the laying twice | A metre of trench is not a metre of pipe |
| 8 | Under a road the pipe is pushed: no trench, no sand on these segments. Sand bed: on some segments only | The steps are chosen **per segment**, not only per section |
| 9 | One pressure sheet covers one or more groups of segments: points, length, pressure, times, result, two signatures | A test is a record with figures, not only a coloured step |
| 10 | Some concrete results at 28 days are not in the file. Nobody is told | A list « tests missing » is worth more than an archive |
| 11 | The attachement is drawn on the plan: blue = billed, red = laid since, black = to do, with a table per diameter | This picture is the goal of the strip. The client already knows it |
| 12 | The map file has the shape only: no name, no diameter, all heights at 0 | A KML is a background, never a source of quantity |
| 13 | The plan uses the **national coordinates**, not GPS. Converted, the plan and the map differ by 13 to 29 m on the three nodes I checked | About one segment. GPS can propose a place, never decide it |
| 14 | The total laid is a little above the market, but one diameter is far above and another far below | Say it **per article**, or the total hides the avenant |
| 15 | Pipes come in bars of 12 m or coils of 100 m | « 8 pipes of 6 m » must use the length of the article |
| 16 | Delivered minus laid can be recalculated per diameter from the papers, and it closes within about 1 % | The balance is possible with papers that already exist |

## 4. Is the specification of the line (T84) correct?

**Correct, keep it:** three quantities never mixed (LN1), people speak in points (LN3), never twice (LN5), the signed paper wins (LN8), corrections by a new entry (LN10), no AI (LN12),
no paid map tool at first, strip before map, office before phone, no price in this module. Its calculations are right: I redid 960, 576, 57.600, and the dates of 25 March and 30 June.

**To change before any code:**

| # | In T84 | Problem | Change |
|---|---|---|---|
| 1 | Nothing on supply | A large part of a pipe market is billed on delivery. **The proposed attachement would forget it** | A separate chain, step N3. Not in `line` |
| 2 | LN9: work not yet billed is « never below 0 » | If we billed more than we laid, the page shows 0. **The danger is hidden** | Show the negative: « 40 ml facturés de plus que posés » |
| 3 | `lin_use`: one quantity goes into one paper | The client signs 390 of 400. The 10 m left can never enter the next bill | `lin_use` holds a quantity. The sum of the uses never passes the quantity |
| 4 | `lin_point.code` unique in the site | False: every branch has a point 1 | Unique inside the section and its version |
| 5 | Lines without links | One valve chamber joins three branches: counted three times, or never | A table of **nodes**. A structure belongs to one node, so it is counted once |
| 6 | One factor per section | Wrong for sand, pushed pipe and shared trench | Section gives the default; a segment may say « no trench », « no sand », « trench shared with… » |
| 7 | A line has a version number only | The metres accepted on version 1 must survive version 2 | Versions kept. Import of version 2 shows what moved; accepted work keeps its points |
| 8 | National coordinates refused | These are the coordinates of the real plans | A person chooses the system from a short list; HYDRA shows three points on the map to confirm. Stored as given **and** converted |
| 9 | A test is a step in metres | It loses pressure, time, result, signatures | Record « Essai » (step N4) linked to the segments |
| 10 | Uses the site's text key of the article | A name that changes breaks the link. T86 now protects the bills already made; the link itself stays weak | Wait for T87 and keep the **id** |

**Its six open questions, answered by the papers of this one site:**

| # | Question | Answer |
|---|---|---|
| 1 | Format of the plans? | PDF and DWG from the drawing software, lists in Excel, one KML. No DXF seen. **First import: Excel** |
| 2 | Paid at once or by stages? | By separate articles: supply, trench, sand bed, backfill, laying with its test. No percentages |
| 3 | Depth measured or planned? | Here the trench is paid by the metre: no depth. Another market may pay m³, so the factor stays |
| 4 | Who signs? | Report of supply: client, control office and contractor. Pressure sheet: contractor and client. The final measure: **ask the owner** (`52` U-06) |
| 5 | « Vu sur place » compulsory? | Not decided by the papers. Keep: no, but its absence is written |
| 6 | Do teams say « R3 to R4 »? | Papers say « profile 6, branch 3-1, point 1 to point 35 ». Listen on site before drawing the screen |

## 5. Where HYDRA stands

| Part of the chain | State |
|---|---|
| Purchase, delivery, invoice, payment, cash, bank | Built |
| Site entries: photo, article, quantity, acceptance | Built, without place |
| Client décompte, frozen when issued | Built. Since T86 (merged) a new bordereau does not change old bills |
| Subcontractors: contract, attachement, account | Built, typed by hand |
| One identity for an article | **Missing** (T87): the first stone |
| Filing and payment dates of a client bill | **Missing** (T88) |
| Account with a main contractor | Specified (T26), not built. Waits for the accountant |
| Sections, points, nodes | Missing |
| Lots, supply report, balance delivered / laid | Missing. Deliveries and stock exist, without lot |
| Tests | Missing. A paper can be stored, nobody knows it is missing |
| Proof on one real month | **Missing. The largest risk of all** |

HYDRA is strong in money and has no picture of the network. Both are normal at this stage. The order below keeps the first and prepares the second.

## 6. The plan

### Stage 1: finish what is open (now)

| Order | Task | Finished when |
|---|---|---|
| 1 | Correct T84 with §4 (T89). The vision and the roadmap are merged | The ten changes are in `line/spec.md` |
| 2 | **T87** one identity for the article. Alone: nobody else in these modules | A renamed article keeps its history in site, market, cost and subcontract |
| 3 | **T79** « someone else changed this »; T80 and the real server beside | No figure can be lost in silence |
| 4 | **T88** life of a client bill, then T85 (rates with dates), then T65 (forecast) | The forecast shows the client's money at his real delay |

### Stage 2: the proof

| Order | Task | Finished when |
|---|---|---|
| 5 | **T26**, only if the trial site works under a main contractor | « Reste à recevoir » equals the paper signed by both |
| 6 | One closed month, then one live month (T12). In the same weeks: M0, the test on paper with « profile, from point, to point » | Same totals as the Excel, to the millime; 8 entries of 10 complete |

**Why T26 moves.** With a main contractor the client does not pay us: he pays the main contractor, who gives us a share and takes off his supplies.
A closed month without this account can never equal the bank. The other choice is a trial site with a direct client. The owner chooses.

### Stage 3: the network, in the office, without map or phone

| Step | What | What the user gets the first day | Size |
|---|---|---|---|
| **N1** | **Register of the network**: sections, versions, points, nodes, structures. Import from Excel with checks | One list instead of three Excel files. Errors of the profile found at import | Two or three branches |
| **N2** | **Measure by segment**: « section 6-3-1, point 1 to 35, trench, sand, laying », by subcontractor, accepted by a person | Progress per section; both attachements prepared from the same rows | Three branches; touches money code |
| **N3** | **Pipe balance**: lot, delivery, client's report, laid, counted. Per diameter and pressure | « 1,000 delivered, 940 laid, 50 counted: 10 missing ». The supply part of the bill | Two branches |
| **N4** | **Tests**: pressure and concrete, with « missing » and « failed » | No bill sent with a test missing; the final file is ready before the end | One or two branches |
| **N5** | **Coloured plan of the attachement**: strip per section, blue / red / black, table per article | The page the client's engineer already asks for, made in a minute | One or two branches |

N3 does not need N1 or N2 to start: deliveries exist today. Without N2, the laid metres are read from the accepted entries of the article.

### Stage 4: the future (the owner's dream)

| Step | What | Needs |
|---|---|---|
| F1 | Real map from the coordinates of N1, « Fiche du lieu » | N1, N2 |
| F2 | Phone without internet: choose the section, first point, last point, photo | N2, M0 |
| F3 | Hours of people and machines, cost against work done (T59, T63) | N2 |
| F4 | At most three dangers, each with an amount, a date and an action | T65, N2, N3, F3 |
| F5 | Maintenance after the works: the client receives the network with its history | F1, N4. Perhaps a second product |

Every step gives something useful even if the next one never comes. That is the test of a good order.

## 7. The records to build (N1 to N4), in short

Names are proposals. Every table has `org_id`, row security and history. This replaces §6 of T84 where they differ.

| Record | Holds | Rule |
|---|---|---|
| `net_section` | site, label, parent section, start node, end node, version in use | The id never changes; the label may |
| `net_section_version` | file, date, DRAFT / IN_USE / REPLACED, approved by | One in use. Never deleted |
| `net_point` | version, number, distance from start, ground level, pipe level, coordinates as given, system, GPS | Number unique in the version |
| `net_segment` | version, from point, to point, length, **pipe article**, no trench / no sand / shared with | Length = difference of the distances |
| `net_node` | site, label, kind (valve, pressure reducer, tank, end…) | Joins sections. A structure is counted here, once |
| `net_work` | site entry, section, from point, to point, step, party, metres | Accepted by a person; never edited |
| `net_work_use` | work, article id, paper, **quantity** | Sum of uses ≤ accepted quantity |
| `pipe_lot` | article, supplier, lot, factory test paper, metres accepted | A delivery line points to a lot |
| `supply_report` | client's report: date, lines with lot and metres, who signed | The base of the supply bill |
| `site_test` | kind, date, segments or structure, figures, result, paper | FAILED and MISSING are visible |

Checks at import: distance always grows; last distance = length; depth = ground − pipe, within 5 cm; no two sections with the same label; the pipe exists in the bordereau.
They show an error with its row. They never repair alone.

### One example, all the way

Market: supply 1,000 m at 50, trench 1,000 m at 10, sand 400 m at 5, laying 1,000 m at 8. Branch B2 has 41 points; points 1 to 21 make 500 m; 40 m of them are pushed under a road; 200 m have sand.

| Paper | Quantity | Amount before tax |
|---|---|---|
| Client's report: 1,000 m delivered | 1,000 supply | 50,000 |
| Measure, points 1 to 21 | 500 laying | 4,000 |
| | 460 trench (500 − 40) | 4,600 |
| | 200 sand | 1,000 |
| **Décompte** | | **59,600** |
| Balance: 1,000 − 500 laid − 495 counted | **5 m missing** | |

With T84 as written, the proposal would be 4,000 + 5,000 + 1,000 = 10,000: 49,600 less than what can be billed. The supply is forgotten, and 40 m of trench that does not exist are asked.

## 8. Decisions that cost little today and a lot later

1. **An id for the article (T87)** before the first real month.
2. **An entry is added, never changed.** Already the rule of the site entries; it makes the phone possible.
3. **« Replaced by » on documents.** HYDRA has revisions; use them for profiles from the first day, not folders called « new ».
4. **A code for steps, chosen from a list**, not free text.
5. **Who did it: a party**, on each site entry. Without it, the subcontractor's attachement cannot be prepared.
6. **Keep the coordinates as received** beside the converted ones. A bad conversion can then be done again.

## 9. What I would not do

- **Read DWG files.** The format is closed and the tools are paid or fragile. Excel first. The text of a PDF profile can be read by a fixed program (I did it for §3 line 6), but each drawing office has its own layout: later, and only with several examples.
- **Trust GPS for the segment.** Points are 26 m apart and the conversion alone may be 6 to 14 m wrong ([EPSG 22391][epsg]). In a town, two pipes are 1 m apart.
- **Draw the network inside HYDRA.** The engineer has a tool for it. HYDRA reads the result.
- **Manage every fitting on the map.** Bolts and seals belong to the stock.
- **Start stage 3 before one real month.** The site keeps its Excel for that time; it works.
- **Let the bill block on a missing test** by default. Say it, and let the site choose to block.

## 10. Questions for the owner

The questions are in **one list**: `docs/plan-metier/52-QUESTIONS-GERANT-PAR-CATEGORIE.md`, part **U** (U-01 to U-14).
Each one has a default, the step that needs it, and the price of changing later. Answer in any order, one at a time.

### This plan is made to change

The owner does not have all the answers yet. So the plan is a proposal with defaults, not a contract.

| Step | May start without an answer? | Waits for |
|---|---|---|
| T87 one identity for the article | **Yes** | The owner's go only |
| T89 correct the specification of the line | **Yes**, documents only | The owner's go only |
| T79 « someone else changed this » | **Yes** | The owner's go only |
| T88 life of a client bill | **Yes**, specification first | T87 |
| T85 rates with dates | The specification, yes | The accountant (`52` H-15) |
| T65 client money in the forecast | No | U-04, T88 |
| T26 account with the main contractor | No | U-01, accountant (`52` K-15, K-16) |
| T12 one real month | No | U-01, U-03, O6 |
| N1 register of sections | After the real month | U-14 |
| N2 measure by segment | No | U-06 to U-09 |
| N3 pipe balance | After the real month | U-11, U-12 |
| N4 tests | After the real month | U-13 |

**Rules for the account that does the work:**

1. A question without an answer: use the default of part U and **write its number in the specification** (« default of U-08 »). Then everybody finds what to change.
2. A default which is a number, a yes / no or a person is a **setting** or a permission, never a value fixed in the code.
3. An answer becomes a decision (D number) in the module document, and its line goes to part Z of `52`. Change the plan in the same branch.
4. If an answer changes only the order, edit §6 and `TASKS.md`. No code changes.
5. Real names and amounts of an answer stay out of the repository.

**What does not change easily** once real data is inside: the identity of an article (T87), the price of work already billed (U-02), and « an entry is added, never changed ».
This is why they come first, before the real month.

## 11. What is sure and what is not

- **Sure**: §3 comes from the papers of **one** site. The depth check was calculated on the text of 30 profile files; some versions repeat the same points.
- **Not read**: the DWG files (no tool here), and most scanned papers were read by sample, not one by one.
- **One site is one site.** A sewer or a road will differ: chambers, slopes, m³. The model must be shown to a second site before N2.
- **Pressure tests**: a British water note says a simple pressure-loss test does not suit PE pipe, because the pipe swells ([Water UK][pe]). The method belongs to the contract; HYDRA stores the figures and does not judge them.
- **Versions of a line**: large pipeline software also separates « keep the place » from « keep the distance » when a route changes, and retires old events instead of deleting them ([Esri][esri]). Same idea as §4 line 7.
- **A public model exists** for water networks: the French RAEPA standard ([CNIG][raepa]). To read before N1, for the words only.
- **Sizes** are my estimate in branches, not a promise.

[epsg]: https://epsg.io/22391
[pe]: https://www.water.org.uk/sites/default/files/wp/2018/11/IGN-4-01-03-31-Nov-2015.pdf
[esri]: https://doc.esri.com/en/arcgis-pro/latest/help/data/linear-referencing/event-behavior-for-route-calibration.html
[raepa]: https://cnig.gouv.fr/IMG/pdf/covadis_standard_raepa_v1-1_cle2a51c9.pdf
