# The next twenty steps: see the work every evening

> 27/12/2026, claude (account2). Asked by the owner: read everything, search what exists, « take the best plan … 20 new steps as business man, architect and designer, and make the first 10 ». It follows [`ROAD-5.md`](ROAD-5.md) and turns the idea of [`SITE-TO-MONEY.md`](SITE-TO-MONEY.md) into an order of work. Invented names and figures only.

## 1. The verdict
| Seen by | What it says |
|---|---|
| **Business man** | The gérant does not buy software to manage. He buys an **answer every evening** without calling anybody. This is the page that makes him open HYDRA each day; the caisse is the reason he pays. The danger: the team works for his page and gets nothing back. So « Qui attend quoi » says also what the **office** owes the site |
| **Architect** | Two levels, never mixed: **seen** (each day, 20 m wrong is fine) and **measured** (a person, a tape, then the existing door `site_entry`). The report reads; it stores nothing. The map needs no library, no key and no paid service. The old specification of lines (T84) was right and too big to start: a light version now |
| **Designer** | One question on the phone: « Jusqu'où ? ». People say « P9 », not « 510 metres ». Hatched = seen, full = measured: the drawing itself says how sure it is. No new button in the menu: a line on « Accueil », only where a line exists |

**What I would not promise.** The metres are not calculated from the photo: the photo gives the place and the proof, a person says the step and yes. And no tool, this one included, makes a team send its evening if nobody answers it.

## 2. What others do, and what we take
Read on 27/12/2026. Mostly pages of sellers: they say what exists, not that it works.

| Seen | Where | HYDRA |
|---|---|---|
| Progress of linear works on a map, for large road companies | [Infrakit](https://www.infrakit.com/construction-field-reporting/) | Steps 2 and 4, without a machine or a surveyor |
| Photos with their place and time | [Workyard](https://www.workyard.com/product/construction-photo-documentation), [SiteCam](https://apps.apple.com/app/id1496710535) | Already in the phone app; step 2 shows them |
| A pin on a plan with a person in charge | [Procore](https://www.procore.com/fr-ca/plateforme/cartes), [Finalcad](https://www.orisha.com/fr/construction/logiciel/finalcad-compte-rendu/) | Step 3, on the ticket that exists |
| A messaging app that builds the daily report | [Kraaft](https://www.lafabriquedunet.fr/logiciel/kraaft) | The nearest one. We found no caisse, décompte or subcontractor account in its pages. Steps 1 and 7 |
| A line drawn against its steps | [Time–distance diagram](https://en.wikipedia.org/wiki/Time%E2%80%93distance_diagram) | Step 4: the strip, without the time axis, which few people read |
| A list before the pour | [Workyard](https://www.workyard.com/templates/concrete-pre-pour-checklist) | Step 8: one photo and one question, not a form of 30 lines |
| Free map server with rules | [OpenStreetMap](https://operations.osmfoundation.org/policies/tiles/) | Off by default, its name written |

We found no product that joins the metres of a pipe, the photo with its place, the evening report **and** the caisse. That is not proof that none exists.

## 3. The twenty steps
| # | Task | Step | Who gains | State |
|---|---|---|---|---|
| 1 | T249 | **« Ce soir »**: all the chantiers on one page, silence said, text for WhatsApp | Gérant | built, `feature/route-6` |
| 2 | T250 | **« Carte »**: photos and their age, the chantier, the lines | Gérant, conducteur | built, `feature/route-6` |
| 3 | T251 | **A message left on a place**, for a person | Gérant, chef | built, `feature/route-6` |
| 4 | T252 | **« Lignes »**: the points of the plan pasted from Excel, a strip for each step | Conducteur, métreur | built, `feature/route-6` |
| 5 | T253 | **« Jusqu'où ? »**: the photo or the phone proposes, the person says yes | Chef | built, `feature/route-6` |
| 6 | T254 | **« Mesurer »**: the real number, to check, never twice the same metre | Métreur | built, `feature/route-6` |
| 7 | T255 | **A reservoir in its pieces**, with steel, form and concrete of the plan | Conducteur | built, `feature/route-6` |
| 8 | T256 | **Ferraillé, coffré, coulé**: the photo of the steel before the concrete | Chef, bureau | built, `feature/route-6` |
| 9 | T257 | **Days of stock left** on the chantier | Magasin, chef | built, `feature/route-6` |
| 10 | T258 | **Three alerts at most, and « Qui attend quoi »** with its days | Site and subcontractor | built, `feature/route-6` |
| 11 | T259 | « Jusqu'où ? » and the pieces **in the phone app, without network** | Chef | built, `hydra_v0` `feature/site-place`; not on a real phone |
| 12 | T231 | **Three people, five timed tasks**, faults corrected | All | needs people |
| 13 | T232 | **One real month** beside the Excel | Company | the real server, and the agreement (O6, O9, O12) |
| 14 | T260 | « Ce soir » sent as a notice at an hour chosen by the gérant | Gérant | after 13: is it read? |
| 15 | T261 | Truck by truck: a count with one touch, against the delivery note | Chef, magasin | asked by one site |
| 16 | T262 | Concrete delivered against the plan of the piece | Conducteur | T256 used |
| 17 | T263 | The attachement with its coloured line, printed | Métreur, client | T254 used |
| 18 | T180 | The personal link of a subcontractor: he sees what he said and what he waits for | Sous-traitant | three who want it, the lawyer |
| 19 | T233 | What it saved, and the price tested with three companies | Owner | after 13 |
| 20 | T194 | The second company | Owner | after 19 |

T224 (touch pointage on the phone) and the other open steps of ROAD-5 keep their place there.
**Steps 12 and 13 are worth more than the ten built today.** With what is built, the next useful act is not code: it is one chef, one real trench, five evenings.

## 4. How we know it is good
| Measure | Goal | If it fails |
|---|---|---|
| Evenings with news, for each chantier | 4 of 5 working days, in the second week | Ask the chef why before adding anything |
| Time to say « Jusqu'où ? » | under 20 seconds on a real phone | Remove a field |
| Seen against measured, on the same part | under 10 % | The points of the plan or the positions are wrong |
| Calls of the gérant to ask for the news | half of the first week | The page does not say what he asks: change it |

## 5. For the next AI who reviews
One branch, `feature/route-6`. Try to break these: a number « environ » that reaches an amount or a paper; the same metre measured twice; a chantier, photo or ticket of the map shown to somebody who may not open it; a stock forecast from one exit; a line changed after work was said on it; the page « Ce soir » with 30 chantiers.
Not checked: a real phone, a real position, a real plan, the streets with a real network of the site.
