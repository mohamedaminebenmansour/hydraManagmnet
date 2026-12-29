# The big works, their steps, and a work without a plan (T393 to T395)

## Why
On site a person thinks « le réservoir », not « étape 2 de la ligne ». A step of a pipe shown on a reservoir makes them doubt, and what is not drawn by the office could not be said at its place.

## Rules
| Rule | What | Where |
|---|---|---|
| GO1 | Four big works for the site: « Conduite », « Réservoir », « Station », « Autre ouvrage ». The office keeps its nine types of ouvrage: CONDUITE and BRANCHEMENTS are a pipe, RESERVOIR a tank, STATION_POMPAGE a station, the others « Autre ouvrage »; COMMUN is not a work | `place/WorkKind` |
| GO2 | The phone asks it **only when the chantier has several**. It proposes the one of the last time on this chantier, else the pipe where the person stands. One touch changes it, and what was said of the first work goes with it | phone `big_work.dart` |
| GO3 | One place of this kind: it is that one, the step comes next. Several: the list opens by itself, with this kind only | phone `big_work.dart` |
| GO4 | A person who worked on the reservoir is not proposed a pipe because it passes near | phone `place_field.dart` |

An older server does not say the kind: the phone shows « Autre ouvrage ».

Touches: a pipe among two works 6 (Travail, photo, Conduite, Pose, jusqu'où, Envoyer); the reservoir 6; one work only: 7 as before, 5 like the last time.

Tests: `MobilePlacesTest.eachStructure_saysWhichBigWorkItIs`; phone `big_work_test.dart`. Contract: `places-response.json` (`structures[].kind`).
