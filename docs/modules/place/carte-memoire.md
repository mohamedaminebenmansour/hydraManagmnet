# The map that remembers (proposal)

**Study of 29/12/2026, nothing is built.** No task or decision number is taken here. All examples are invented.
It continues [`carte.md`](carte.md) (CA1 to CA9), [`voix-carte.md`](voix-carte.md) and [`pieces.md`](pieces.md). Quantities: [`../line/metre-tranchee.md`](../line/metre-tranchee.md).

## 1. The answer
**Yes, and half of it exists.** HYDRA already keeps a story of a stretch or a piece: work seen, photos, problems, special points.
What is missing: voices and deliveries in that story, before and after side by side, « checked » and « on an attachement », and filters that answer a question.

**Where the idea fails**: if every photo becomes a node, 500 photos make 500 nodes and nobody finds anything.
So a node is a **place of the work**. A photo is a line in its story. Nobody creates a node by hand on site.

## 2. What a node is
| Node | Comes from | Example |
|---|---|---|
| Stretch between two points | the plan of the line | P5 to P6 |
| Special point | the plan | valve, drain, air valve, manhole |
| Crossing | the plan | road, wadi |
| Piece of a structure | the list of pieces | reservoir, wall, level 2 |
| Stock place | the list of depots | pipe store |

- A stretch goes from one named point to the next. If a day stops in the middle, the story keeps the exact metres.
- One place can show several events, but **one state**: the worst one.
- What has no place stays in a list « Sans endroit ». It is never put on the nearest node in silence.

## 3. How a photo or a voice finds its node
In this order, the first that answers wins:
1. **The entry it belongs to.** A photo taken inside « Travail, ligne A, jusqu'à… » has the line and metres of that entry. No GPS needed.
2. **The place chosen on the page**, when the person came from a node.
3. **One line near**: the position is within 15 m of one line only.
4. **Several lines near, or a weak signal** (accuracy worse than 20 m): HYDRA asks « Ligne A ou ligne B ? ». Yesterday's line is written first, not chosen in silence.
5. **Nothing near**: « Sans endroit ». The office places it.

Two lines 3 m apart: position alone is wrong one time in three (simulation, see the other document). Today a photo within 40 m is shown on **each** near line; rule 1 repairs that.
**Correction**: one press « Pas ici ? », then the place. The old place stays in the history with the name of the person.

## 4. One node, one story
On top: name, state, « Dernière nouvelle : aujourd'hui 10:42 ». Then two photos, **before and after**. Then the lines, newest first.

| Line of the story | Already in HYDRA? |
|---|---|
| Photo | yes |
| Work done: day, metres, who, for which subcontractor | yes |
| Problem, its state, who has it, how it was solved | yes |
| Checked by whom | the entry knows it, the story does not show it |
| Voice, with « Écouter » | on the map, not in the story |
| Material delivered or taken | stock knows it, **not the exact place** |
| On which attachement | can be found through the proof of the paper |
| Paid | **only for the whole décompte**, never for one metre |
| Video | no |

**« Payé » honestly**: a client pays a décompte, with retention and advances. One place is not paid alone. So the node says « Sur l'attachement 3, décompte payé », only to people with the right.

**Material**: a delivery note names a site, seldom a place. Show it only when the person said the place. Do not guess.

## 5. States and filters
Colour + icon + word, always the three. The four state colours of HYDRA, and grey.

| State, the worst wins | Colour | Icon |
|---|---|---|
| Problème ouvert | red | triangle |
| À vérifier | amber | clock |
| Fait, pas facturé | blue | circle i |
| Fini, facturé | green | tick |
| Pas commencé | grey | none |

**Five choices, one at a time**: Tout · À vérifier · Problème ouvert · Rien depuis 7 jours · Fait, pas facturé. Each shows its number.
- « Rien depuis 7 jours » counts only places started and not finished. Otherwise the whole line not started is an alarm. The number of days is a setting.
- On a phone, a person without the right to bills sees four choices.
- Date, subcontractor and kind of event are for the office, behind « Plus ».

| Size | What the map shows |
|---|---|
| 5 nodes | all, each with its word |
| 5 km of pipe | the line coloured by state; nodes only where something waits |
| 500 nodes | groups with a number and the worst state; a press opens the group. With a filter, only the groups concerned |

On a phone the words do not fit on the map: the legend is under it, and the chosen node shows its word. **Below the map, the same places as a list**: in the sun, a list is easier.
The present map without a library is enough up to 2,000 points ([`carte.md`](carte.md)). Nothing to change now.

## 6. Who sees what
| Person | Sees | Never sees |
|---|---|---|
| Foreman | places, photos, voices, metres, problems of his sites | attachement, paid, prices |
| Office, with the right to check | the same, and « Vérifier » | amounts without `COST_READ` |
| Finance, gérant | also attachement and state of the décompte | — |
| Subcontractor, later | **only his entries** and their state | other subcontractors, their names, the client's bill, voices not meant for him |

- The server removes what is forbidden. Hiding it on the screen is not enough.
- **Numbers too**: « 3 autres envois ici » already tells a subcontractor that another one works there. He gets no hint.
- One photo may show another team's work. A photo belongs to its sender; sharing it is an act of the office.
- No names of the subcontractor's workers and no following of people (CA8).

## 7. Video: later
A video of 30 seconds, 720p at 2.5 Mbit/s, weighs about **10 MB** (calculated).

| Question | Answer |
|---|---|
| Sending | about 80 seconds at 1 Mbit/s, 7 minutes at 0.2 Mbit/s |
| Storage | 10 videos a day, 250 days: 25 GB a year for one site |
| Price | one public price is 0.015 USD per GB and month [1]: about 0.40 USD a month after a year. Not checked for a host in Tunisia |
| Real cost | battery, data of the worker, a full phone, and **time to watch** |

A photo and a voice say most things in five seconds of looking. Video is worth it for a moving fact: a leak, a pressure test, a pump.
**Verdict: later**, when people ask three times. Then: 30 seconds at most, only sent on Wi-Fi unless the person says yes, only for « Problème » and « Essai ».

## 8. Other tools
| Tool | What it does | Copy | Leave |
|---|---|---|---|
| Fieldwire | task pinned on a plan, filters by status and category; a different sign when the place is not exact [2][3] | the photo lives in the task; an honest « place not exact » | creating a task before talking |
| Procore Maps | photos on a map by the position inside the file; an « Unmapped » group, placed by hand [4] | « Sans endroit » | trusting the position of the file: it can be lost |
| OpenSpace | two dates of the same place, side by side [5] | before and after | 360° camera, a walk each day; computer vision (D160) |
| QField, Mergin Maps | photo, video, sound on an object of the map, works offline [6][7] | the object comes first, photos hang on it | forms, layers, GIS words |

These are pages of the sellers: they show what exists, not that it works on a site like ours. I used none of them.
The nine video files given as « transcripts » contain only titles and descriptions, no spoken text. Nothing was taken from them.

## 9. Extremely easy screens
The look stays the one already chosen. Only the number of questions changes.

| Screen today | Too much for the site | Proposed |
|---|---|---|
| App, « Travail » | place, then a list with a mark every 10 m, article, quantity, all on one page | one page: photo, place already found, ground, one button. Article and quantity leave the phone when a line is known |
| Web « Jusqu'où ? » | up to 10 controls | stays for the office; on a phone, the page above |
| Web « Mesurer » | 6 fields for each article | one stretch gives all articles; the office accepts |
| Map | 5 layers to understand and switch | one filter, one question |

**Touches from the home page** (today: counted by reading the code of the app; proposed: counted by pressing the model)

| Task | Today | Proposed |
|---|---|---|
| Same line, same step as yesterday | 5 | **3** |
| First time on the line | 7 | 3, or 4 when two lines are near |
| All in rock | not possible, only by voice | 4 |
| One part in rock | not possible | 5 |
| Correct the place | 2 more | 2 more |
| Add a voice | 2 more | 2 more |
| Office: accept a stretch and its articles | « Mesurer » once for each article, 6 fields | 2 (open, accept) |

No typing on site in any of these cases. Fewer touches is not proof: « Jusqu'ici » accepted without looking is the danger. So the page shows the place in large letters and the metres **on the button**.

## 10. Steps, in order of value
| # | Step | Effort | Risk | Needs first | When |
|---|---|---|---|---|---|
| 1 | A photo keeps the line of its entry; near two lines, ask | small | old photos keep their old place | — | after, first |
| 2 | Before and after, side by side | small | two photos not of the same spot | 1 | after |
| 3 | Voices in the story of the place | small | who may listen | rights of voices | after |
| 4 | « Vérifié » and « Sur attachement » in the story, by right | medium | money shown to the wrong person | tests by role | after |
| 5 | Five filters, last news, « rien depuis N jours » | medium | counts that disagree with the lists | 4 | after |
| 6 | « Travail » in one page on the phone | medium | habits of the first users | the test, 1 | after |
| 7 | « Pas ici ? », one press, with history | medium | a checked metre moves | 1 | after |
| 8 | Material at a place | medium | nobody says the place | stock | later |
| 9 | Subcontractor's own view | large | one sees another | three of them ask | later |
| 10 | Video | medium | phone and network | people ask | later |

**Nothing of the map must come before the test by three people.** The test should show the model beside HYDRA: it tells which steps to keep. Only two repairs are wanted before, both in [`../line/metre-tranchee.md`](../line/metre-tranchee.md) §9.

## Sources
[1] [Cloudflare R2 prices](https://developers.cloudflare.com/r2/pricing/) ·
[2] [Fieldwire, plan view](https://help.fieldwire.com/hc/en-us/articles/360049713811-Introduction-to-the-Plan-View-and-Markup-Tools-Mobile) ·
[3] [Fieldwire, filters](https://help.fieldwire.com/hc/en-us/articles/360018171011-How-to-sort-and-filter-Tasks) ·
[4] [Procore Maps](https://support.procore.com/products/procore-maps/tutorials/about-procore-maps) ·
[5] [OpenSpace Split View](https://support.openspace.ai/en/articles/3564992-split-view) ·
[6] [QField attachments](https://docs.qfield.org/how-to/project-setup/pictures/) ·
[7] [Mergin Maps photos](https://merginmaps.com/docs/layer/photos/). All read as search summaries.
