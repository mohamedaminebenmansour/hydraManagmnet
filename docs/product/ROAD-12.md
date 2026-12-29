# ROAD-12 — from the photo to the money, without typing (29/12/2026)

> **After part B the order of work is `ROAD-13.md`.** Steps 17 to 30 are placed there with their status; their detail stays here.

> **The order of work from today.** It follows ROAD-11, whose parts A, B, C and C2 are merged.
> Asked by the owner on 29/12/2026: judge the idea of two modes on the phone, then thirty steps of code.
> The steps of ROAD-11 part D (three people, one real month) stay: they are the two stops of §4.

## 1. The idea of the owner, judged
| Idea | Verdict | Why |
|---|---|---|
| First the whole chain, from the subcontractor to the money | **Yes, first** | On 29/12 a test from the photo to the payment found 37 of 39 numbers right. The two worst faults: the same metres counted twice, and the levels lost |
| Two modes: « Chantier » records, « Gestion » shows | **Yes, in one application** | Already the plan of the app (`hydra_v0/docs/PLAN.md` §2). The role opens its mode; a person who has both gets one switch. Two applications would double the work |
| Photo and voice instead of typing | **Yes** | « Travail », « Livraison », « Problème », « Papier », « Dire » and « Équipe » exist, without network. Missing: ask for material, take material, several photos in a row |
| The reports, the metre, the attachement and the décompte make themselves | **Yes, with one correction** | HYDRA **prepares** them; a person **accepts**. An estimate is never paid (`PROGRESS-AND-METRE.md` §5) |
| A good first impression first, bugs later | **Half** | An ugly page is forgiven. A lost photo, a wrong amount or no answer is not: early errors weigh more in what an expert believes afterwards ([study on trust](https://arxiv.org/abs/2008.09100)) |
| Every role must believe that it helps | **Yes, three roles first** | The site (foreman, subcontractor), the conducteur, the gérant. The others follow |
| Video | **Later, step 30** | 30 seconds weigh about ten photos, and somebody must watch it. Several photos and one voice do the same work |
| The subcontractor adds workers, sees stock, fuel, progress and money | **Yes, in two parts** | First he **reads** his metres and his money. Then he **proposes** people by trade and machines, and our foreman confirms. No name and no wage (OM1) before the lawyer |

### What makes a person believe
1. **It gives something back.** The site gets its money and its answer; the conducteur gets the report already written; the gérant sees the day in one minute.
2. **Somebody answers within one day.** Without that the application dies, however good it is.
3. **The first minute works.** One button, one photo, « Vu par … ».
4. **It is never used against them.** No ranking, no following of people, no automatic deduction.

This is a judgement drawn from `hydra_v0/docs/RESEARCH.md` and `ADOPTION.md`. Only the test on site can prove it.

## 2. The largest risk
**The phone application is built and has never been used on a real phone on a site.** Its microphone, its camera in the sun and its sending in the background are not proven. This is why step 9 comes before any new button.

## 3. The thirty steps
One step = one task = one commit or more on the branch of its part. The status is written here only.
Size: S small, M medium, L large. Place: **O** office (`hydraManagmnet`), **P** phone (`hydra_v0`).

### Part A — the chain tells the truth (`fix/site-and-subcontractor`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 1 | T360 | O, L | **The same metres count once**: day sheet, « Jusqu'où ? » and « Mesurer » read the same stretch, step and line, whatever the day | 140 m written twice give one quantity on the attachement; two teams that overlap: only the new part counts | done, PR of part A: D363, V216. A quantity without its place is asked (`SITE_PLACE`); read again: the same article under another step, or more metres than the place, are asked too (LI15) |
| 2 | T361 | O, S | **The levels are kept**: ground, pipe, depth, diameter pasted with the points; `ground − pipe = depth` is checked | Nothing pasted disappears without a word; an old line without levels still works | done, PR of part A: V217. If « fil d'eau » is inside or outside is asked at step 19 |
| 3 | T362 | O, S | Finance joins the PDF of an invoice; the office role imports the bordereau | A button that is shown works, tested by role | done, PR of part A: the right of the job files the paper; no folder opens wider |
| 4 | T363 | O, S | The conducteur closes a problem or gives it to somebody; the photo of a problem is seen in its file and at its place | From the list to « réglé » in two presses | done, PR of part A: `problemes.md` PB10. The few words that say what worked stay required (PB5) |
| 5 | T364 | O, S | « Reprendre l'équipe » works also when our own people have names; present with 0 hours on a rain day | The people of a subcontractor are never typed twice | done, PR of part A: V218, `pointage.md` PT-4b, FJ3 |
| 6 | T365 | O, S | A correction keeps its article and « Fait par »; one figure for the advance still to take back | Page of the chantier = page of the contract | done, PR of part A: AV8. An article said in the correction wins over the one kept |
| 7 | T366 | O, M | The attachement: waiting ones in « Mes actions », printed with its metres, the photos one press away; who approves the payment sees the metres. Never the price of the client on the paper of the subcontractor | Signed on paper without another file | done, PR of part A: `attachement-papier.md` AP1 to AP5. A draft is printed too, with « En attente de validation » |
| 8 | T367 | O, M | **The chain played by a robot**: photo, check, attachement, payment, décompte, with a correction, a hole, a refund | The same quantity and the same amount on every page; it runs before each release | done, PR of part A: `docs/core/SCREEN-TESTS.md`, in the job `screens` of GitHub. It found two faults, repaired: a corrected stretch kept the metres it took off; a payment showed an attachement validated after it |

### Part B — the site believes it (server first, `feature/site-mode`; then the same name in `hydra_v0`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 9 | T368 | P, M | **A test version on a real phone**: GitHub builds it, for a test server with invented data; a page of twelve things to try (sun, gloves, no network, screen off, application killed) | The owner installs it alone; what fails becomes the next task | in review: hydra_v0 PR 12. Not tried on a phone: needs the test server of the owner |
| 10 | T369 | O, M | Earth, rock and sand said by stretch, in metres (`docs/modules/line/metre-tranchee.md` step 3) | The same stretch gives metres of trench and metres of sand; an older phone still sends | done, not yet on a real phone (PR 346, hydra_v0 PR 13) |
| 11 | T370 | P, M | **« Travail » on one page**: photo, the place already proposed, « Terre / Rocher / Les deux », one button « Jusqu'ici : 100 m, envoyer » | 3 touches for the same line and step as yesterday; near two lines it asks | done, not yet on a real phone (hydra_v0 PR 13) |
| 12 | T371 | O+P, M | **« Matériel », one button with three pictures**: « Il me faut », « C'est arrivé », « J'ai pris ». It takes the place of « Livraison »: never six buttons. « Il me faut » writes the request that exists (`docs/modules/field/besoin.md`); its progress is in « Mes envois » | Ask in 4 touches: a picture or a voice, a number; nothing asked is lost without network | done, not yet on a real phone (PR 346, hydra_v0 PR 13) |
| 13 | T372 | O+P, M | « C'est arrivé »: the orders awaited here are proposed; « Tout est là », « Il manque », « Abîmé »; photo of the BL | The office opens the right order with its photo; a truck is never stopped | done, not yet on a real phone (PR 346, hydra_v0 PR 13) |
| 14 | T373 | P, S | **Several photos in a row**, then the voice; the photo taken before at this place shown in a corner; « Vu par … » and the result on each sending | Three photos and a voice in 6 touches | done, not yet on a real phone (hydra_v0 PR 13) |
| 15 | T374 | O+P, M | **« Fin de journée »**: HYDRA shows what it received today (people, machines, metres, deliveries, problems) and what is missing; one button « C'est ça » | The day is closed in 2 touches when nothing is missing | done, not yet on a real phone (PR 346, hydra_v0 PR 13) |
| 16 | T375 | O+P, S | **The first minute of each role**: one sentence, one button, one real result; no tour, no film. Site, conducteur, gérant | Each one does something useful within one minute, seen by the owner | done, not yet on a real phone (PR 346, hydra_v0 PR 13) |

### Part C — the papers prepare themselves (`feature/papers-by-themselves`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 17 | T376 | O, M | **Report of the day**: page, PDF and Excel made from the confirmed day, with its photos | Nobody types it; what waits for its check is said apart | todo |
| 18 | T377 | O, M | The report of the week and of the month (`rapport-du-mois.md`) in the order of columns of the company; rain and breakdowns of the day sheets appear in it | The file of the company and that of HYDRA say the same | todo |
| 19 | T378 | O, L | **Trench quantities**: width, bed, sand, unit are settings copied to each contract; excavation, rock, sand, pipe, backfill, with the formula shown (`metre-tranchee.md` §2, §5) | The worked example gives 96,00 · 19,30 · 3,92 · 90,07 m³; without levels: metres only, never an invented depth | todo |
| 20 | T379 | O, M | One page to **accept or correct** a stretch: all its articles at once; both figures and the reason are kept; who sent it does not accept it | 2 presses instead of six fields for each article | todo |
| 21 | T380 | O, L | **The drafts of the month**: attachement of each subcontractor and décompte of the client prepared from the accepted stretches, with the list of what is missing | Metre or m³ as in the contract; nothing is issued alone; never billed twice | todo |

### Part D — « Gestion » (`feature/management-mode`, server first, then `hydra_v0`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 22 | T381 | O, L | **Account of a subcontractor**: tied to one third party, sees only its own contracts; closed by default, opened by the company | For every address of the server a test says « refused » or « his own »; nothing of the client, of another subcontractor or of our prices | todo |
| 23 | T382 | P, L | « Gestion » for the conducteur and the gérant: « À décider », the photos of the day, four figures at most | A decision in 2 touches, with network only | todo |
| 24 | T383 | O+P, M | **« Mon travail, mon argent »** for the subcontractor: metres accepted and waiting, attachements, received, left, the next step and who holds it | His total equals the page of the office, to the millime | todo |
| 25 | T384 | O+P, M | He proposes his people by trade, his machines, his problems; our foreman confirms with one touch | Nothing counts before the confirmation; never a name | todo |
| 26 | T385 | O+P, M | Three warnings at most, each with its reason: stock for less than N days, fuel above the usual, machine without news | One press opens what to do; « Pas utile » hides it and is counted | todo |

### Part E — the map that remembers (`feature/map-memory`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 27 | T386 | O, M | The photo keeps the line of its entry; before and after side by side; voices in the story of a place | A place tells its story without another page (`docs/modules/place/carte-memoire.md`) | todo |
| 28 | T387 | O, M | Five filters: tout, à vérifier, problème ouvert, rien depuis 7 jours, fait et pas facturé; « Vérifié » and « Sur attachement » by right | The number of the filter equals the list; 500 places stay quick | todo |
| 29 | T388 | O, S | The profile: ground, pipe, depth, what is laid | Read from the levels of step 2 | todo |
| 30 | T389 | O+P, L | Video of 30 s, only for « Problème » and an essai, on Wi-Fi | **Only if the people of the test asked for it**; otherwise the money of a metre (T280) takes this place | todo |

## 4. Two stops that no code replaces
| When | What | If it is not good |
|---|---|---|
| After step 8 | The owner plays the chain alone, with invented data, from the photo to the payment | Repair before part B |
| **After step 16** | **T231: three people**, five tasks each, without help, on a real phone. Part C may go on meanwhile: it is office work and changes no button of the site | What blocked them comes first (T342). Parts D and E are ordered again with what they said |

After part C: one real month beside the Excel (T232), when the agreement, the lawyer, the server and the private repository are ready (O6, O9 to O12).

**The numbers that decide**, from `hydra_v0/docs/PLAN.md` §5: 8 working days of 10 with a sending; 9 sendings of 10 without help; 9 answers of 10 within one working day; 0 lost, 0 doubled.

## 5. How the parts fit
- **Order**: A, then B, then C. D and E after the test. One session at a time in the same folder of code.
- **Server first**: the server accepts the new field, optional; then the phone sends it. Both repositories share the examples `contract/mobile/`.
- **Phone**: it records and shows. It never calculates money or a paid quantity. No new kind of entry when an existing one is enough.
- **Server**: a quantity has one owner, the stretch (line, step, from, to). The day sheet, the attachement and the map read it; none keeps its own copy.
- **Web**: pages read ready values. No new module for steps 1 to 21: `place`, `field`, `need`, `subcontract`, `market` exist.
- **Data**: three quantities never mixed: seen by the phone, said by the site, accepted by a person. Only the last one reaches the money.
- **Speed**: the map loads what is on the screen; a report is made when somebody asks for it.
- **Company**: widths, limits, words, columns and rights are settings. Never code for one company.

## 6. Not in this road, on purpose
| Idea | Why |
|---|---|
| Names and wages of workers | Personal data: the lawyer first (O12) |
| Reading a voice or a photo by a machine | D160 |
| Paying from the phone | Payment stays at the office |
| A new look | After the test: we do not yet know what blocks people |
| A sixth button on the home page | Each button added makes the five others slower to find |
| iPhone | The test phones are Android |

## 7. Rules for the session that codes
1. Read the task and its document; run `hydra.py also`; write first a test that fails on today's code. If no test can fail, write « not found » in the status and go on.
2. One commit for each step, played at 390 px and 1440 px (a real phone or an emulator for P). Merge one part before the next one starts.
3. Migrations take the next free number on the day. Never edit an old one.
4. Stop and ask only for: two documents that tell a money rule differently, a deletion, the law, an existing test that must change. Then go on with a step that does not depend on it.
5. Every new address and every new list has its test « wrong person » and « other company ».
6. An open weakness of security is never described in a commit, a pull request or a document here.

## 8. Decision
- **D362** — The order of work is this page. One application, two modes chosen by the role. HYDRA prepares the reports, the metre, the attachement and the décompte; a person accepts. « Matériel » replaces « Livraison » on the home page of the phone. The account of a subcontractor is built at step 22 because the owner asks for it: this changes D356, which waited for three of them. It stays closed until a company opens it. Video waits for the test.

## 9. Questions for the owner
| # | Question | If no answer |
|---|---|---|
| R12-1 | Which three people, and which Android phones? | The test cannot start. The code of part C goes on |
| R12-2 | Does the subcontractor see the amount of an attachement before the gérant approves the payment? | Yes, with the word « en attente » |
| R12-3 | Which columns does the daily report of the company have? | Date, people by trade, machines, works and quantities, deliveries, stops, problems, photos |
| R12-4 | Is the trench paid by metre or by m³? | The unit of the article in the bordereau |
