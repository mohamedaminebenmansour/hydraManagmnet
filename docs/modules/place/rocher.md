# The rock: from where to where, and in which state (T398, T399)

## Why
Rock is often paid at another price, and the pipe hides it the next day. The five pieces of « Les deux » (LI16) are pieces of 20 m in a day of 100 m: too rough. Here the site says two places, with a photo each, when it sees them.

## Rules
| Rule | What | Where |
|---|---|---|
| RC1 | **« Le rocher commence ici », « Le rocher finit ici »**: one touch and one photo each, at two moments, sometimes on two days. Each is an entry « Travail » without a quantity | `place: {rock: BEGIN or END}`, `lin_rock_mark` (V227), `Rocks` |
| RC2 | **A mark is a place, never a length.** Once both are said, the stretch is written in `lin_ground` on `lin_seen` like every other: it alone has metres (RO1). The trench is open there, so the step « Tranchée » is seen there too | `Rocks.close` |
| RC3 | **Nothing is assumed between.** A rock begun and not ended has no metres. It stays on the « Accueil » of every phone of the chantier, on « Avancement » (« Rocher à finir ») and, from the next day, in « Ce soir » | `Rocks.marks`, `LineAlerts.rocks` |
| RC4 | The position finds the place **on the line of the plan**, at the metre; the page says « entre P4 et P5, à 12 m de P4 » and the person confirms, or moves it one metre more or less. Without a position the person says the place. It is never a measure to pay (RO3): the office measures | phone `rock_field.dart`; `found`, `accuracy_m` |
| RC5 | What was marked at its two ends is not moved by the rough pieces of a day, whatever the order. To change it: correct the entry, or take the mark back | `Grounds.of` |
| RC6 | The end closes the beginning that it names. When it names none, the only one open before it. Several open, or none: HYDRA does not choose, the office sees « Finit, sans début ». An end that arrives first (two phones without network) finds its beginning later | `Rocks.beginOf`, `endFor` |
| RC7 | Correcting one side keeps the other, and the old metres go. « Retirer »: by who said it, or by who checks the chantier. It stays in the history | `Rocks.say`, `DELETE /api/places/rocks/{id}` |

### Four states (T399)
| Rule | What | Where |
|---|---|---|
| RC8 | **Dit, mesuré, accepté, refusé.** The site says, the office measures, the agent of the client accepts or refuses. A piece is in one state; the four metres are shown side by side and never added (RO2). A colour **and** a pattern, the same on the map, on the line and in the list: dots, dashes, full, dash and dot. The black edge says « rock » | front `rock-words.ts`, `rock.scss`, `map-layers.ts` |
| RC9 | **The office measures between two points of the plan** (`PERM_FIELD_CHECK`). The measure is a row of `lin_ground` on its own `lin_seen`, `measured`, that answers one piece (`over_from`, `over_to`) and takes its place. What the site said stays, and comes back if the measure is taken back. The same metres are never measured twice (`ROCK_TWICE`). Rock that nobody said may be measured too | `RockPieces.measure`, `POST /api/places/rocks/measures` (V228) |
| RC10 | **The answer of the client**: accepted or refused, the name of who signed, the reason of a refusal, the photo of the signed page if there is one. One answer for all the pieces of a page. HYDRA proposes no answer | `RockPieces.answer`, `POST /api/places/rocks/answers` |
| RC11 | Accepted: it is not measured again and not taken back (`ROCK_SIGNED`) before a new answer is written. Refused: it may be measured again. Every answer stays in the history | `RockPieces`, `LineWork.cancel` |
| RC12 | **One list.** The map, the line, the tab « Rocher » and the printed page read `RockPieces.of`: the last word wins (the day, then the marks, then the measure), so no metre is in two pieces, and their sum is the rock of the step | `RockPieces.cuts`, `Grounds.of` |

No quantity to pay and no amount is born here: only the accepted metres will reach the bill (RO2, step 17).

What is rock is written in the contract (RO4): HYDRA keeps what the site says and decides nothing.

Touches: begins 4 (Travail, photo, « Le rocher commence ici », Envoyer). Ends 3 (« Le rocher finit ici » on « Accueil », photo, Envoyer). Without a position 6.

## Not done
- The list of the kinds of ground of the company (« terrain dur », « eau », RO5) comes with the prices, step 17 (T401): alone it would say nothing.
- An older server says no `rocks`: the phone offers nothing.

Tests: `RockMarksTest`, `RockStatesTest`; front `rocks.spec.ts`, `rock-list.spec.ts`; phone `rock_test.dart`. Contract: `rock-entries-request.json`, `places-response.json` (`rocks`).
