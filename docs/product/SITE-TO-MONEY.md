# From the site to the money: the whole idea on one page

> Task T264. Written on 27/12/2026 by account2 from a conversation with the owner. **The same day the owner asked to build its first ten steps: `ROAD-6.md` says what is built, this page keeps the idea and its open questions.** §11 is the state before that work.
> It is written for **another account that must analyse it** without the conversation. Its questions are in §13.
> « Owner » marks what the owner said. « Proposal » marks what Claude added. Every name, quantity and price of an example is **invented**.
> `TASKS.md` says what may start. This page replaces no specification; §11 says where it differs from the older ones.

## 1. The idea in seven lines

1. *(owner)* The people on site keep the gesture they have today with WhatsApp: a photo, a voice, send. Nothing more to learn.
2. *(owner)* The photo, its position and the chosen step say how far the work went. The day after, a new photo gives the difference.
3. *(owner)* Each day we want **good enough visibility**, not perfection. An error of 20 m does not matter to see a site.
4. *(owner)* When a real paper is made (attachement, décompte, payment), **a person makes the real measure**.
5. *(owner)* The gérant sees everything on a map, and sends a message on a place to the subcontractor or the team leader.
6. *(owner)* The subcontractor uses it because it protects him from unfair blame and makes his own work easy.
7. *(owner)* The gérant uses it because the daily report arrives without calling anybody.

**In one sentence: see every day, be exact when we pay.**

## 2. The two levels, never mixed

| | Every day: **see** | When a paper is made: **pay** |
|---|---|---|
| Question | Does the site move? Where? What blocks it? | How much exactly? |
| Source | Photo, position, step | Measure by a person, checked and signed |
| Error of 20 m | Accepted | Refused |
| Work for the team | A few seconds | The normal work of the métreur |
| Words on the screen | « environ 50 m » | « 48,00 m acceptés » |

**The rule that protects the money**: « environ » never pays anybody. If an advance is given after looking at the map, HYDRA says that the metres are not measured yet.
This is LN1 of `docs/modules/line/spec.md` (three quantities never mixed) in simple words.

## 3. Who gives, and what each one gets back

| Person | Gives | Gets the same day |
|---|---|---|
| Team leader | One photo at the end of the day, the step | Proof of the work; fewer calls |
| Subcontractor | Photo, step, voice when something is wrong | Proof of what was asked and when; metres accepted; what is still owed |
| Site manager | Accepts or corrects | The papers half prepared; sees every message sent to the team |
| Office | Listens to the voices, answers | A clear request on the right site instead of a lost message |
| Métreur | The real measure | Starts from a draft with photos, not from an empty page |
| Gérant | Decides | One screen in the evening |

**Fair to both sides** *(proposal)*. The application records facts with their hour; it never says who is guilty. Example: « Tubes demandés lundi 08:10. Livrés jeudi 14:00.
Équipe en attente : 3 jours. » The same page protects the subcontractor when we are late, and protects us when he is late. A tool that protects one side only is refused by the other.

A subcontractor never sees the prices of the client, a margin, or the data of another subcontractor.

## 4. Four gestures for every kind of work *(proposal)*

| Gesture | For | The phone asks | What gives the quantity |
|---|---|---|---|
| **Line** | Pipe, cable, road | « Où êtes-vous arrivés ? » | Position along the route |
| **Piece** | Reservoir, valve chamber, building | « Quelle pièce, quelle étape ? » | The plan of the piece, calculated once |
| **Count** | Manholes, valves, connections, equipment | « Lequel est fini ? » | One = one |
| **Trucks** | Excavation, backfill | « Combien de voyages ? » | Trips × volume of the truck, then a survey |

One person must do any of the four in less time than a voice message. If a fifth gesture seems necessary, first try to say it with one of the four.

## 5. The line (pipes)

**The day.** « Fin du travail » → step (yesterday's is proposed) → photo. Position and hour are saved without network. HYDRA answers « environ 48 m ».

Example: yesterday the end of the laying was at 1+200, today at 1+248 → about 48 m. The number of bars (4 × 12 m) is **optional** on a normal day.

**Why the position is weak for one day and strong for the whole.** The error does not add up, because the start stays the same. With 5 m of error on each point, the difference is
wrong by about 7 m (√2 × 5):

| Length | Possible error | Use |
|---|---|---|
| 48 m, one day | about 15 % | See |
| 1 000 m, a whole section | about 0,7 % | A good check of the total declared |

This is arithmetic, not a measure on site. **A real case may be worse**: planning document 11 §3 found 13 to 29 m between a converted plan and the map, with points about 26 m apart.
So the position **proposes** a segment, and a person confirms « du point 12 au point 14 ».

| Case | What HYDRA does |
|---|---|
| The route turns | Measures along the route, never in a straight line. Without a route: it shows the photos, no metres |
| Two teams on one line | Each team has its own start and end |
| A gap (road, rock, valve) | « J'ai laissé un trou ici » |
| No photo yesterday | Asks for the start, never guesses |
| Photo far from the work | Says the distance, asks why, never blocks |
| Depth, diameter, ground | Not visible from a position: a person or the plan |
| Supply of pipes | **Not on the line.** It is billed on delivery (planning document 11 §4, point 1) |

## 6. The piece (reservoirs and structures)

**Do not measure the reservoir. Cut it into pieces.** The engineer calculates each piece once from the plan. On site, the person touches the piece on a drawing, chooses the step, takes the photo.

Example: a round reservoir of about 500 m³, 10 pieces (base slab, 8 wall pieces, dome). Inside diameter 12 m, wall 0,25 m thick and 5 m high, so one wall piece is:

| Photo of the step | Quantity from the plan | Value (4 TND/kg, 30 TND/m², 350 TND/m³) |
|---|---|---|
| Steel fixed | 661 kg (110 kg/m³) | 2 646 |
| Formwork ready (two faces) | 48,1 m² | 1 443 |
| Concrete poured | 6,0 m³ | 2 105 |
| Finished | | **6 194** |

Rules proposed:

| # | Rule | Why |
|---|---|---|
| SM1 | The position finds the site; the person touches the piece | A phone cannot separate two walls |
| SM2 | A piece waits for the one under it (slab, low walls, high walls, dome) | A simple check without AI |
| SM3 | No photo of the steel → a warning before the pour | After the pour nobody can see it. This photo may be the most useful of the application |
| SM4 | A step gives money only if the contract has an article for it | Some price lists include steel and formwork in the m³ of concrete. Then the steel shows progress and gives **0** until the pour |
| SM5 | « Coulé » is not « accepté » | Strength and water tests come later. Their delays come from the contract |
| SM6 | The plan changes → the accepted work keeps its old quantity | Same reason as T86 |
| SM7 | 10 to 15 pieces, from a ready model (round, square, valve chamber) | If the preparation takes days, nobody does it |
| SM8 | Four painted marks around the structure, always the same view | Comparable photos, and a film of the construction |

## 7. A message on a place

*(owner)* The gérant touches the map, speaks or writes, and the message goes to the subcontractor or the team leader.

*(proposal)*
- HYDRA proposes who works there; the gérant confirms. **One responsible person**, never five.
- Three states: sent, answered, closed. It stays in the history of the place.
- The site manager sees every message sent to the team, or he loses his authority.
- It is **not a chat**. General talk stays in WhatsApp; what concerns money, material or proof has its place here.
- « Signalements » (`docs/modules/ticket/README.md`) already has photos, a timeline and states. **Add a place to it; do not build a second one.**

When something goes wrong on site: one button, photo, voice. Place, hour and team are added alone. **A person of the office listens** *(owner)*.

## 8. The evening report

| Line | Example |
|---|---|
| Work | About 48 m laid, 36 m yesterday |
| People and machines | 9 people, 1 excavator stopped since 10:00 |
| Material | Pipes for 2 more days |
| Problem | Valves expected since Monday |
| **To decide** | **1 payment, 1 order** |

- A site that sent nothing is written **« Aucune nouvelle aujourd'hui »**, with the age of the last photo. A map of five days ago that looks fresh is worse than no map.
- It is put together from facts already sent. Nobody writes it. A voice is not turned into text (D160), so the report says « 2 messages écoutés, 1 à écouter ».

## 9. Warnings *(owner: stock, machines, progress)*

| Warning | What must be true first |
|---|---|
| Material for less than N days | Deliveries **and** exits are really recorded. Before that it is wrong, and it loses the trust |
| Machine stopped | Exists (« Engins ») |
| Progress slower than planned | A plan of the week exists |
| Steel not photographed before the pour | The pieces exist (§6) |
| Delivered 7,5 m³, the plan says 6,0 | The delivery names the piece or the article |

At most **three a day**, each with one action. No score of a person or a subcontractor: facts (« 2 jours de retard »), as decided in planning document 8 §7.

## 10. From the gesture to the money

```mermaid
flowchart LR
  G[Photo + step + place] --> V[Seen: about 48 m]
  V --> R[Evening report and map]
  V --> D[Draft for the métreur]
  D --> M{A person measures and accepts}
  M --> A[Attachement of the subcontractor]
  M --> C[Décompte of the client]
  C --> P[Expected date of payment]
  A --> O[What we owe]
  G --> S[Material used, compared with the stock]
```

Inside the company, the draft of a paper can be ready **the same day**. The signature and the payment of a public client cannot be promised.

## 11. What exists today, and what is missing

Read in the code and documents of `main` at `b955a7fc`, of PR 314 (not merged on 27/12/2026) and of `hydra_v0` at `a8d2460`.
**« Built » means tested with invented data. No real site and no real phone has used it.**

| Part | State | Where |
|---|---|---|
| The phone sends work, delivery, problem, paper, photo, position; works without network | Built and connected | `docs/modules/terrain-mobile.md` §0; `hydra_v0` steps 0 to 4 |
| « Dire » and the voices heard by the office | Built | `docs/modules/field/a-ecouter.md` |
| Sheet of the day, machines, late material | Built | `feuille-du-jour.md`, `engins.md`, `horloge-du-materiel.md` |
| Notice on the phone when the office answers | Built | `docs/modules/platform/prevenu.md` |
| « Hier sur vos chantiers » on Accueil (T219): people, quantities, sheets missing | Merged (PR 314) | A large part of §8, but of yesterday and on the home page |
| Evening report of today, sent | **Not found** | §8 |
| The line, its steps, its map | **Specification only**; ten corrections wait (T89, T90) | `docs/modules/line/spec.md` |
| Pieces of a structure | **Nothing**; `PROGRESS-AND-METRE.md` §1 says « milestones with % » | §6 |
| Message on a place | **Missing**: the message exists, the place does not | §7 |
| Subcontractor on his own phone | **Not built** (T180; step 7 of `hydra_v0`) | Waits for three who want it, and the lawyer |
| Days of stock left | **Not found** | §9 |

**Where this page differs from older documents**

| Subject | Older | Here |
|---|---|---|
| Quantity each day | The team declares metres, HYDRA compares | Photo and step are enough; metres optional until a paper is made |
| Structures | Milestones with a percentage | Pieces with quantities of the plan |
| First thing to build | A list of sections (planning document 11 §1) | The owner is attracted by the map. **Not settled: see Q3** |

## 12. Prove it on paper before any code *(proposal)*

| Test, two weeks | Continue when | Otherwise |
|---|---|---|
| **Line**: one team, one section, an ordinary phone, a notebook | A photo on 9 days of 10; the gérant understands the site in 30 seconds without calling | Ask the team why, on site, before adding anything |
| **Piece**: a printed drawing of one structure, 10 numbered pieces, coloured each day | The gérant understands the progress from this sheet alone | The screen will not work either |
| **Message**: five questions of the gérant with a place, on paper or WhatsApp | An answer the same day | The problem is not the tool |

The limits are proposals, not figures of a study. The order stays the one of `TASKS.md`: caisse and payments on one real site first. The tests on paper can run beside it because they need no code.

## 13. Questions for the account that analyses this

Answer each one with: **agree / disagree / not enough proof**, the reason, the file or source read, and what you would change. Say what is wrong before what is good.

| # | Question |
|---|---|
| Q1 | Is « environ » each day and exact at the paper a safe line? Find a way for an estimate to become money by mistake in the code of today |
| Q2 | Is an optional quantity right, or does the métreur lose the detail he needs at the end of the month? |
| Q3 | Map first (it attracts the owner) or list of sections first (it prepares the attachement)? Compare with planning documents 9 and 11 |
| Q4 | Do the four gestures cover the articles of `docs/BORDEREAU-ANALYSIS.md`? List those that do not fit |
| Q5 | Pieces: which tables, beside `lin_*` or the same ones? Can one model hold a line and a structure without becoming heavy? |
| Q6 | Is SM4 (steel and formwork included in the concrete or paid apart) enough for real contracts? |
| Q7 | Message on a place: is « Signalements » plus a place enough? What about the rights of a subcontractor? |
| Q8 | Evening report: extend « Hier sur vos chantiers » (T219), or something else? At what hour, for whom? |
| Q9 | Stock warning: how many of the exits must be recorded before the number of days is honest? |
| Q10 | What here must be **removed**? HYDRA has many screens and no real user yet |
| Q11 | What did this page forget: safety, rain, night work, a phone shared by a team, people who do not read? |
| Q12 | Give the smallest first version, in at most five steps, each finished by a proof on site |

**Rules for the analysis**: read `AGENTS.md` and `CLAUDE.md` first. Documents only, no code. No AI inside HYDRA (D160): the owner said « maybe later »; it is not a decision.
No real name or amount in this repository. Write the answer in a new file beside this one and link it here.

## 14. Sources read on 27/12/2026

Short searches; the products were not tried.

- Products near the idea: [Aimsio](https://aimsio.com/industries/pipeline-construction/) (billing from metres reported on pipelines), [Pipelayer](https://apps.apple.com/us/app/pipelayer/id1643121766) (photo, hour, position),
  [Infrakit](https://www.infrakit.com/?p=7104) (photos on a map for linear works), [OnPlan](https://play.google.com/store/apps/details?id=com.novagoo.onplan&hl=en_NZ) (quantities by item and location),
  [Projul](https://projul.com/industries/concrete-contractor/) (concrete tickets against the estimate). None was found that joins all of this with the caisse, the subcontractor and a Tunisian décompte.
- Position of a phone: [ISPRS 2025](https://isprs-archives.copernicus.org/articles/XLVIII-1-W6-2025/67/2025/isprs-archives-XLVIII-1-W6-2025-67-2025.pdf), about 1 to 3 m in the open. Not a test in a trench.
- Volumes with a phone: [ASCE](https://ascelibrary.org/doi/10.1061/9780784487037.098), 11 to 15 % of error with photos, up to 22 % with iPhone LiDAR, on piles of material.
- Water test of a concrete reservoir: [Fascicule 74, France, 2021](http://piles.cerema.fr/IMG/pdf/fascicule_74_cctg_2021_construction_reservoirs_beton_et_rehabilitation_reservoirs_beton_ou_maconnerie_cle63dc25.pdf). French text: the Tunisian contract decides.
- Steel and formwork included in the concrete: [a Tunisian price list](https://tunisia.iom.int/sites/g/files/tmzbdl1056/files/inline-files/annexe-2-bordereau-des-prix-unitaires.pdf).

Older pages on the same subject: [PROGRESS-AND-METRE](PROGRESS-AND-METRE.md), [PROJECT-MAP](PROJECT-MAP.md), [ADOPTION](ADOPTION.md), [SUBCONTRACT-MODEL](SUBCONTRACT-MODEL.md),
[the vision reviewed](planning-2026-12-22/8-VISION-REVIEWED.md), [the roadmap](planning-2026-12-22/9-ROADMAP-BASE-MONEY-MAP.md), [the real site file](planning-2026-12-22/11-REAL-SITE-FILE-AND-PLAN.md).
