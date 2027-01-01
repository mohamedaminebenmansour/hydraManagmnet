# ROAD-13 — photo and voice first, and the rock that has its own price (29/12/2026)

> **From 01/01/2027 the order of work is `ROAD-14.md`.** Steps 8 and 12 to 30 are placed there with their status; their detail stays here.
> **The order of work once ROAD-12 part B is merged** (PR 346, hydra_v0 PR 12 and 13). It takes the steps of ROAD-12 that are left (T376 to T389) and puts new ones before and between them.
> Asked by the owner on 29/12/2026 after seeing the site mode: no number to type, only our camera, the big work first, rock with its beginning and its end.

## 1. The ideas of the owner, judged
| Idea | Verdict | Why |
|---|---|---|
| The number of the delivery note: only a photo | **Yes** | The office reads the number on the photo and writes it once. On site it stays possible, closed, under « Écrire (facultatif) » |
| Something is wrong: one button, then the voice | **Yes, and somebody must answer** | The button exists. Today « Abîmé » is only a word in a list: nobody is told |
| Writing is optional | **Yes** | In a [test with 13 health workers](https://commit.csail.mit.edu/papers/2009/patnaik-ictd09.pdf) errors were 4.2 % with forms and 0.45 % by voice. There a live person wrote what was said: so the office must listen. Small test, another trade |
| Nothing uploaded from the phone | **Already so in the app; keep it** | Rule C1 of `hydra_v0`: our camera only. The web is weaker: a browser may still offer a file. It must be marked |
| HYDRA is the only source of truth | **Half** | HYDRA knows who, when and about where. It does not know that the photo is true: a photo of a photo stays possible, a clock and a position can be false. So: mark, compare, and a second person accepts |
| Tranchée, Pose, Essai, Remblai are only for pipes | **Yes** | A reservoir already has its own steps (steel, form, concrete), but lines and pieces are mixed in one list, and a work without a plan has no step at all |
| Rock drawn on the map with its beginning and its end | **Yes, the best idea of this page** | T369 already keeps from and to, but only by fifths of the day: 100 m gives pieces of 20 m. Too rough for something paid at another price |
| Rock kept for the next estimates | **Yes, with care** | It shows what was found near a new line. It is a warning, never a proof: rock can change within a few metres |

## 2. What was read in the code of part B
1. « Tranchée » and « Pose » show the same picture (`place_steps.dart`, `_pic`).
2. « Il me faut » and « J'ai pris » do not keep the position (`position: false`).
3. « Il manque » and « Abîmé » are warnings of the list; no person is told.
4. A single awaited order is chosen alone: a truck of another supplier can be sent under it by habit.
5. The grey square is a photo that could not be shown. In the tests the photo is not a real one. **To be checked on a real phone.**

None of them loses data: part B is merged first, then repaired here.

## 3. The thirty steps
Same words as ROAD-12: **O** office (`hydraManagmnet`), **P** phone (`hydra_v0`); S, M, L. The status is written here only.

### Part 1 — photo and voice (`feature/photo-and-voice`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 1 | T390 | P+O, M | **No field to type.** « C'est arrivé »: photo of the paper, one picture, send. Number, supplier and note are together under « Écrire (facultatif) », closed, on every page of the site. The office sees the photo beside the fields and writes the number | No keyboard opens in the usual case of the five actions, counted by a test | done, not yet on a real phone |
| 2 | T391 | O+P, M | **« Il manque », « Abîmé »**: a large « Parler » and a photo appear at once. It becomes a problem of the delivery, given to who orders and to the store (a setting), open until answered. The answer comes back to the site | One touch and a voice; the truck never waits; nothing is refused without voice | done, not yet on a real phone |
| 3 | T392 | O+P, M | **The proof of a photo**: hour of the phone and of the server, position and its precision, « prise dans HYDRA » or « fichier ajouté au bureau ». « Il me faut » and « J'ai pris » keep the position too. A page of the site never offers the gallery in the app; on the web a file is accepted and marked | Same words on the phone, the map and the PDF. No position or a false one: accepted and marked | done, not yet on a real phone |
| 4 | T393 | P+O, M | **The big work first**: « Conduite », « Réservoir », « Station », « Autre ouvrage ». Shown only when the chantier has several; the one of yesterday or the nearest is proposed, one touch changes it | Same number of touches as today when there is one work; one more to change | done, not yet on a real phone |
| 5 | T394 | O+P, M | **Steps by kind of work**, a list of the company for each kind, each with its own picture. A pipe keeps its four steps, a reservoir its pieces | A pipe step is never shown on a reservoir; an older phone still sends | done, not yet on a real phone |
| 6 | T395 | O+P, S | A work **without a plan**: photo, step, voice. The office gives it its place later | Nothing is blocked because the office has not drawn | done, not yet on a real phone |
| 7 | T396 | P, S | **See the photo**: press to enlarge, « Reprendre ». A photo that cannot be read is said at once, not at the office. The screenshots use a real picture | No grey square on the test phone | done, not yet on a real phone |
| 8 | T397 | P, M | **What the real phone found**: the twelve things of `hydra_v0/docs/TEST-VERSION.md`, each fault with a test | The twelve pass, or are written here | todo |

### Part 2 — the rock, from where to where (`feature/rock`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 9 | T398 | O+P, M | **« Le rocher commence ici » · « Le rocher finit ici »**: one touch and one photo each, at two moments. It may finish another day. The place is the mark of the line; the person can say « entre P4 et P5, à 12 m » | Two touches and two photos; a rock left open is shown the next morning; nothing is assumed between | done, not yet on a real phone |
| 10 | T399 | O, M | **Rock on the map and on the profile**: colour **and** pattern, beginning, end, metres, photos, who said it. Four states: dit, mesuré, accepté, refusé | The metres of the map equal those of the list | done, not yet on a real phone |
| 11 | T400 | O, M | **The proof before the pipe hides it**: the list of the rock of the week, printed, signed by the client's agent. « Pose » or « Remblai » over a rock not measured asks a reason | The office sees what is not signed before it is covered; the site is never stopped | done, not yet on a real phone |

### Part 3 — the papers prepare themselves (`feature/papers-by-themselves`), from ROAD-12
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 12 | T376 | O, M | Report of the day: page, PDF, Excel | ROAD-12 step 17 | todo |
| 13 | T377 | O, M | Report of the week and of the month | ROAD-12 step 18 | todo |
| 14 | T378 | O, L | Trench quantities, **with rock apart** | ROAD-12 step 19 | todo |
| 15 | T379 | O, M | One page to accept or correct a stretch | ROAD-12 step 20 | todo |
| 16 | T380 | O, L | The drafts of the month: attachement and décompte | ROAD-12 step 21 | todo |

### Part 4 — the price of the rock, and what it teaches (`feature/rock-price`)
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 17 | T401 | O, M | **Its own price**, two separate ones: client and subcontractor. The office ties rock to the article of the contract (metre or m³, full price or supplement). No article: « pas de prix du rocher », before the work goes on. Only the accepted quantity is proposed | Never paid twice with the ordinary trench; the supplement is added, a full price replaces; nothing leaves alone | done (step 8 of `ROAD-14.md`) |
| 18 | T402 | O, M | **What it cost**: days, metres by day, machine hours and fuel, rock beside earth. What was not said is « pas dit », never 0 | Every figure opens its days | done, branch `feature/real-cost` |
| 19 | T403 | O, M | **What we met**: for each line finished, metres in earth and in rock, depth, place, year. By chantier and on the map. Metres nobody qualified are shown apart | « Rocher sur 18 % de 2 400 m dits, 600 m pas dits »: the sum is always right | todo |
| 20 | T404 | O, L | **Help for an estimate**: draw or choose a line, see the rock met near it (a distance of the company), low, middle, high, and **the number of cases**. Few cases: the cases are listed, no percentage. The person writes the figure | It always says « rien de connu ici » when it is so. Plain arithmetic, the rule is shown (D160) | todo |
| 21 | T405 | O, S | **Estimated beside real**, when the chantier ends: metres of rock, days, cost; the difference with its reason | The next estimate can read it | todo |

### Part 5 — « Gestion » (`feature/management-mode`), from ROAD-12
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 22 | T381 | O, L | Account of a subcontractor | ROAD-12 step 22 | todo |
| 23 | T382 | P, L | « Gestion » for the conducteur and the gérant | ROAD-12 step 23 | todo |
| 24 | T383 | O+P, M | « Mon travail, mon argent », **his rock said and accepted** | ROAD-12 step 24 | todo |
| 25 | T384 | O+P, M | He proposes his people, machines, problems | ROAD-12 step 25 | todo |
| 26 | T385 | O+P, M | Three warnings at most | ROAD-12 step 26 | todo |

### Part 6 — the map that remembers (`feature/map-memory`), from ROAD-12
| Step | Task | Place, size | What | Finished when | Status |
|---|---|---|---|---|---|
| 27 | T386 | O, M | Before and after, the story of a place | ROAD-12 step 27 | todo |
| 28 | T387 | O, M | Five filters | ROAD-12 step 28 | todo |
| 29 | T388 | O, S | The profile | ROAD-12 step 29; the rock of step 10 is on it | todo |
| 30 | T389 | O+P, L | Video of 30 s, or the money of a metre (T280) | ROAD-12 step 30 | todo |

## 4. Stops
- **After step 3**: the owner installs the test version and tries it. What fails goes first in step 8. The code of steps 4 to 7 goes on.
- **After step 11: T231, three people**, on a real phone, without help. Part 3 may go on meanwhile. Parts 5 and 6 are ordered again with what they said.
- Before real data: O6, O9 to O12, and T232, one real month beside the Excel.

## 5. Rules of the rock
| Rule | |
|---|---|
| **RO1** | One owner: the stretch (`lin_ground` on `lin_seen`). No second table of quantities; the map, the paper, the price and the history read it |
| **RO2** | Three quantities never mixed: said by the site, measured by the office, accepted with the client. **Only the last one reaches the money** |
| **RO3** | The position finds the place on the line, it never measures a length. A phone in the open is often [5 to 8.5 m wrong](https://www.cambridge.org/core/product/E1EE20CD1A301C537BEE8EC66766B0A9): on 20 m of rock that is far too much to pay |
| **RO4** | What is rock is defined by the contract. A written example: compact rock taken out with a breaker or explosive, [measured in m³ in place](https://www.falaise.fr/wp-content/uploads/2010/09/Bordereau-des-Prix_RESEAUX-HUMIDES.pdf). French text, a comparison only |
| **RO5** | The kinds of ground are a list of the company (« terrain dur », « eau »), each tied or not to a price. EARTH and ROCK stay the first two |
| **RO6** | Not said is not earth. Every percentage says how many metres were said |
| **RO7** | The history belongs to one company and shows no price to who may not see prices |

For step 20: the known method compares a new work with similar ones already done, and asks for [about 20 to 30 of them](https://assets.publishing.service.gov.uk/media/6093d448e90e0726f52fc54c/updating-the-evidence-behind-the-optimism-bias-uplifts-for-transport-appraisals.pdf). It was written for transport projects. HYDRA will have far fewer for a long time: it shows cases first.

## 6. Decision
- **D364** — On site nothing is typed in the usual case: a photo from our camera, a picture to press, a voice. Writing is optional and closed. A photo says where it comes from. Rock has a beginning, an end and its own price; only its accepted quantity is money. This page follows ROAD-12.

## 7. Questions for the owner
| # | Question | If no answer |
|---|---|---|
| R13-1 | Who is told when a delivery is damaged? | Who ordered, and the store |
| R13-2 | In your contracts, is rock a full price or a supplement? By metre or m³? | Asked for each contract; nothing is calculated before |
| R13-3 | Who signs for the client that it is rock? | The page prints a place for one name and one signature |
| R13-4 | Which other big works: station, forage, bâtiment, piste? | Station and « autre ouvrage »; the company adds |

## 8. Rules for the session that codes
Those of ROAD-12 §7, unchanged. An older phone still sends; the server comes first; no money and no paid quantity on the phone.
