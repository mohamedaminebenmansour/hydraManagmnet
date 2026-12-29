# The rock: from where to where (T398)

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

What is rock is written in the contract (RO4): HYDRA keeps what the site says and decides nothing.

Touches: begins 4 (Travail, photo, « Le rocher commence ici », Envoyer). Ends 3 (« Le rocher finit ici » on « Accueil », photo, Envoyer). Without a position 6.

## Not done
- The list of the kinds of ground of the company (« terrain dur », « eau », RO5) comes with the prices, step 17 (T401): alone it would say nothing.
- An older server says no `rocks`: the phone offers nothing.

Tests: `RockMarksTest`; front `rocks.spec.ts`; phone `rock_test.dart`. Contract: `rock-entries-request.json`, `places-response.json` (`rocks`).
