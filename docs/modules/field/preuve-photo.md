# What a photo proves (T392, V224)

## Why
A photo is worth something when everybody knows where it comes from. A photo of the application is taken by its camera, at that moment. A file added at the office may be a month old. Both are accepted; they are never shown the same way.

## Rules
| Rule | What | Where |
|---|---|---|
| PP1 | **One sentence, written once by the server**: « Prise dans HYDRA le 24/12/2026 à 08:42, reçue à 08:45. Position à 9 m près. » The hour of the phone, the hour when HYDRA had it, the position and its precision | `common/PhotoProof` |
| PP2 | A file of the web: « Fichier ajouté au bureau le … à … ». Never « Prise », even when the entry has a position | `site_media.imported`; a photo of a request without the id of a phone |
| PP3 | **Nothing is refused.** « Sans position », « Position simulée, à vérifier », « Heure du téléphone à vérifier » (more than ten minutes) are said, and the entry comes in | `PhotoProof.words`, `MobileIntake.from` |
| PP4 | « Il me faut » and « J'ai pris » keep the position too, like the other entries | `site_request.lat` … `clock_gap_seconds` (V224), `MobileNeeds` |
| PP5 | The same words on the page of the entry, on the map and in the story of a line, in the day, in the month printed in PDF, on the request, on the signalement, and on the phone under the photo and in « Mes envois » (without the hour of the server) | `proof` of each answer; phone `photo_proof.dart` |
| PP7 | A photo that no screen can read is refused by the phone at once, « Cette photo ne se lit pas. Reprenez-la. » (T396). A photo pressed opens large with its proof; « Reprendre » exists only before it is sent | phone `isWholePhoto`, `seePhoto` |
| PP6 | The application has no button to choose a photo of the gallery. On the web « Choisir » stays, and the file is marked | phone rule, guard « gallery » |

A photo of a request received before V224 has no hour of the server: it is not invented.

## Not done
- HYDRA does not read the hour written inside a file of the office: it can be changed by anybody.

Tests: `PhotoProofTest`, `PhotoProofPagesTest`; phone `photo_proof_test.dart` (the same sentences). Contract: `need-entries-request.json` (`position`).
