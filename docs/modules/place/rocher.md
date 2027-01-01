# The rock: from where to where, and in which state (T398 to T400)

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
| RC16 | **Refused by the office: the stretch and its rock go, until somebody corrects it** (T406). Nothing is erased: the lists read `hydra_seen_away`. The other side waits again: a beginning on « Accueil » of every phone, an end as « Finit, sans début ». A correction with a place replaces it (RC7); one without a place brings the same metres back. Another mark may also take the free side. What the office measured itself stays: it is its own word | `Rocks.ALONE`, V229 |
| RC17 | **Nobody has to accept a mark** (T415). It is a place, never a quantity. Its entry stays `PENDING` in the database, so nothing old is rewritten; every list of what waits leaves it out (« Saisies », « Accueil », « Mes actions », the month, the end of a chantier) and the pages say « Notée ». The office may still refuse it (RC16); accepting it answers `ENTRY_NOTED`. The phone says « Noté au bureau »; a phone of before still says « Au bureau » | `common/NotedEntry`, `step = NOTED` of `GET /api/mobile/entries`, V243 |

### Four states (T399)
| Rule | What | Where |
|---|---|---|
| RC8 | **Dit, mesuré, accepté, refusé.** The site says, the office measures, the agent of the client accepts or refuses. A piece is in one state; the four metres are shown side by side and never added (RO2). A colour **and** a pattern, the same on the map, on the line and in the list: dots, dashes, full, dash and dot. The black edge says « rock » | front `rock-words.ts`, `rock.scss`, `map-layers.ts` |
| RC9 | **The office measures between two points of the plan** (`PERM_FIELD_CHECK`). The measure is a row of `lin_ground` on its own `lin_seen`, `measured`, that answers one piece (`over_from`, `over_to`) and takes its place. What the site said stays, and comes back if the measure is taken back. The same metres are never measured twice (`ROCK_TWICE`). Rock that nobody said may be measured too | `RockPieces.measure`, `POST /api/places/rocks/measures` (V228) |
| RC10 | **The answer of the client**: accepted or refused, the name of who signed, the reason of a refusal, the photo of the signed page if there is one. One answer for all the pieces of a page. HYDRA proposes no answer. Who measured does not write it (control `ROCK_SELF`, T401); once on an issued paper it stays (`../line/prix-du-rocher.md` RP4, RP5) | `RockPieces.answer`, `POST /api/places/rocks/answers` |
| RC11 | Accepted: it is not measured again and not taken back (`ROCK_SIGNED`) before a new answer is written. Refused: it may be measured again. Every answer stays in the history | `RockPieces`, `LineWork.cancel` |
| RC12 | **One list.** The map, the line, the tab « Rocher » and the printed page read `RockPieces.of`: the last word wins (the day, then the marks, then the measure), so no metre is in two pieces, and their sum is the rock of the step | `RockPieces.cuts`, `Grounds.of` |

### Before the pipe hides it (T400)
| Rule | What | Where |
|---|---|---|
| RC13 | **« La page à signer »**: the week chosen, what is measured and waits, from this week and from before, then what was said and not measured, then what was answered. One place for one name and one signature (R13-3). No amount. Who sees the chantier prints it | `RockPage`, `GET /api/places/rocks/page` |
| RC14 | **« Pose » or « Remblai » over a rock not measured asks a reason**, whatever the setting « Avant de couvrir ». On the phone one picture of three: « On ne peut pas attendre », « Le client l'a vu », « Le bureau le sait » (`NO_WAIT`, `CLIENT_SAW`, `OFFICE_KNOWS`). **The site is never stopped**: sent without an answer, HYDRA writes « Dit au téléphone, sans raison ». At the office the reason is required. A test hides nothing | `StepOrder.look`, `LineWork.seen`, `PhoneWork.WHY`; phone `rock_over.dart` |
| RC15 | **The office sees it before it is covered**: « Ce soir » says « Rocher à mesurer » and « Rocher à faire signer » from the same day, with the metres; it becomes urgent when something is already over it. The list says « Déjà couvert, sans signature du client » with the reason | `LineAlerts.toSign`, `RockPieces.Piece.covered` |

Touches: the reason 1 more; nothing more where there is no rock.

Played in the real application, from the photo to the signature: `frontend/e2e/stories/398-rock.mjs`.

No quantity to pay and no amount is born here: only the accepted metres will reach the bill (RO2, step 17).

What is rock is written in the contract (RO4): HYDRA keeps what the site says and decides nothing.

Touches: begins 4 (Travail, photo, « Le rocher commence ici », Envoyer). Ends 3 (« Le rocher finit ici » on « Accueil », photo, Envoyer). Without a position 6.

## Not done
- The list of the kinds of ground of the company (« terrain dur », « eau », RO5) comes with the prices, step 17 (T401): alone it would say nothing.
- A rock said by this phone without network, and not sent yet, is not known by the question of RC14: it comes with the next answer of the server. The office sees it (RC15).
- The client does not sign on a screen: a name, a signature on paper, and its photo.
- An older server says no `rocks`: the phone offers nothing.

Tests: `RockMarksTest`, `RockStatesTest`; front `rocks.spec.ts`, `rock-list.spec.ts`; phone `rock_test.dart`. Contract: `rock-entries-request.json`, `places-response.json` (`rocks`, `rockToMeasure`, `hidesRock`).
