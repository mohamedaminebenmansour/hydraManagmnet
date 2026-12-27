# The map and the site without network: the rules for the phone app (T259, T284, D340)

Written before the code of the phone, so that every AI follows the same rules. **Nothing of this page is built in the phone yet.** What exists there: entries and problems that wait and leave when the network comes back (`docs/modules/terrain-mobile.md`).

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
