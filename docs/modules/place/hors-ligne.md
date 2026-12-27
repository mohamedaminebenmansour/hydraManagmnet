# The map and the site without network: the rules for the phone app (T259, T284, D340, D342)

The rules were written before the code. Built on 27/12/2026 (T259, repository `hydra_v0`, branch `feature/site-place`): « Jusqu'où ? », the steps of a piece, a problem at its place, « à savoir ici », « Déjà vu », the voices of the map. Tried with tests and invented data, **not on a real phone**.

| Rule | |
|---|---|
| **HL1** Which chantiers | Those of the person, 3 at most, plus the one opened last. Refreshed on Wi-Fi in the morning and when the app is opened |
| **HL2** What goes on the phone | Points of the lines, parts said, holes, difficult places, open problems, « Déjà vu » (20 last), names of the lists. **Text only: under 1 MB for a chantier.** Photos: small pictures of the last 7 days, 10 MB at most, the oldest leave first |
| **HL3** What never goes | An amount, a cost, a RIB, a chantier that the person does not see. A right taken away removes the copy at the next contact |
| **HL4** Streets | OpenStreetMap forbids to fetch them in advance: without network the map has a plain ground, with our lines, points and scale. That is enough to know where one stands. Streets offline only from a file with a clear licence (T284) |
| **HL5** Never ask before saving | Said offline = kept at once, id made by the phone, sent later in the order it was said. Sent ten times = written once: every door of `/api/places` already accepts an id |
| **HL6** The time and the place are those of the act | Hour of the phone and its difference with the server, position with its accuracy, « false position » said by the phone. Written once, never corrected silently |
| **HL7** Two phones, same metres | No conflict: metres said twice count once. A measure on metres already measured is refused at the arrival: it stays on the phone with the words of the refusal, to correct or to remove |
| **HL8** How old is what I see | « À jour de 07:40 » is always written. After 3 days, the app says it in orange |
| **HL9** A phone lost | The session is closed from « Appareils »; the copy is encrypted by the system of the phone. To check with the phone project |
| **HL10** Battery | The position is asked at the photo and at « Où je suis ». Never in the background |

## How it works
| | |
|---|---|
| Read | `GET /api/mobile/places` (ETag): 4 chantiers at most, the last used first; for each step of a line, where it goes on and its holes; pieces; difficult places; 100 open problems; 20 solved; messages for this person |
| Write | The normal entry of the phone (`POST /api/mobile/entries`) with one more field, `place`. The entry and the place are written together, once |
| Two entries without network | The phone starts the second where the first ended; the server counts metres said twice once |
| Work before (SQ3) | Always written too, marked « déduit »: there is nobody to ask |
| A reason that is missing (jump, before covering, before the concrete) | The phone warns, does not ask. The reason is written « Dit au téléphone, sans raison » |
| The place is gone when the entry arrives | Work: refused with a sentence, it stays on the phone. A problem: always kept, and it says that the place is gone |
| Correction | The new entry takes back the metres of the first |

**Not built**: small pictures without network (second half of HL2), the refresh in the morning on Wi-Fi (the phone reads at each contact), the map drawn on the phone, streets (T284), « Mesurer ». HL9: closing from « Appareils » exists; the encryption is the one of Android, not checked here.
