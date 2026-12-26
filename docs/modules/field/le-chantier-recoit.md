# The site is answered (T210, ROAD-3 step 48)

A person who sends photos every day and never hears anything stops. This is the first reason why field apps die. So HYDRA answers with facts, never with a game.

| Rule | What HYDRA does |
|---|---|
| SR1 | « Accepté par … »: the name of who answered. « Entreprise », « Téléphones »: the company may say only « Le bureau ». Then the person reads it nowhere: not on the phone, not on his page, not in « Historique ». The office always reads the name |
| SR2 | One true sentence when what was sent was good for something. It is read from the records at the moment and kept nowhere: cancel the invoice and the sentence goes |
| SR3 | No amount in the sentence (a price on site is still an open choice, O6) |
| SR4 | **Refused**: points, medals, a ranking of people, « bravo ». Nobody is compared |

| What was sent | When | The sentence |
|---|---|---|
| An invoice | its invoice is validated | « Votre photo a servi : la facture est validée. » |
| A delivery | an invoice of this delivery is validated | « … la facture de cette livraison est validée. » |
| An expense | paid, not cancelled | « … la dépense est comptée. » |
| Work of a subcontractor | in an attachement validated **after** the check, for the same line and period | « … ce travail est dans l'attachement n° 3. » |
| A problem | done or closed | « Votre message a servi : le souci est réglé. » |
| A voice message | its request is served, or its problem is solved | « … la demande est servie. » |

« Votre photo » only when there is a photo, else « Votre saisie ».

**As built**: V183 `mobile_setting.say_who`; `field/SiteAnswer`; field `used` in `GET /api/mobile/entries` and `/api/field-entries/{id}`; `PUT /api/phones/names`; `timeline/HistoryController`. Front: `phones.component.ts`, `field-detail.component.ts`. **Tests**: `SiteAnsweredTest`, `phones.spec.ts`.
**Not done**: the phone app does not show `used` yet (it ignores a field it does not know); it is part of step 57. Work done by our own teams has no sentence: no record of HYDRA proves yet what it was good for.
