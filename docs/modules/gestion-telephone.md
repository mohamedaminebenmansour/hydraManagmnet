# « Gestion » on the phone (T382)

**For whom:** the conducteur and the gérant, and everybody who checks entries (right `FIELD_CHECK`). **Where:** last tab of the phone app, `hydra_v0/lib/features/manage/`.
**Why:** a payment or a stretch waits because its person is on the road. Two touches, and the chantier goes on. What needs thought stays at the office.

## Page, from top to bottom
1. Four figures at most: chantiers without news, works to check, late decisions, money in the bank (only for who reads it at the office).
2. « À décider »: payments, orders and requests that wait for **this** person, then the works of the site, the oldest first.
3. « Encore N à voir au bureau »: what the phone cannot decide.
4. « Avant que ça bloque »: three warnings at most, those of « Accueil » (T385, `platform/trois-alertes.md`).
5. Photos of the day, with chantier, person and hour.
6. « Vu le … »: the hour of the copy that is read.

## Rules
| | Rule |
|---|---|
| GT1 | The list, the warnings and the figures are those of the office (`DecisionQuery`, `StretchChecks`, `SiteEntryQuery`, `Evening`, `HomeMoneyQuery`). The phone calculates nothing |
| GT2 | The start answer says `manages: true`. Without it (another person, a server of before), there is no tab |
| GT3 | Behind the lock of the phone, like « Mon argent » |
| GT4 | A work is accepted here only when nothing is left to choose: the team is known, each article has its quantity, there is a photo, and no check asks for a reason. Else the card says what is missing (`why`: `TEAM`, `QUANTITY`, `PHOTO`, `REASON`) and only « Refuser » is there. Two marks of a rock are never here: it is measured |
| GT5 | Two touches: « Accepter » then « Oui, accepter »; « Refuser » then a reason of the list of `refus.md`. Never one |
| GT6 | With internet only. A decision is **never** kept to be sent later. Reading shows the last copy and says so |
| GT7 | Each item carries a `seal` of what was shown. When the amount, a quantity, the team or a warning changed since: 409 `MANAGE_CHANGED`, nothing is decided, the person reads again |
| GT8 | Already decided by somebody: 409 `MANAGE_DECIDED`, « Déjà décidé par … » |
| GT9 | The decision is taken by the services of the office (`ProcessService`, `StretchDecision`, `SiteEntryService`): same rights, own entry refused, same history |
| GT10 | A photo is read when it comes on the screen, never kept on the phone. Without internet: a grey square |

## Addresses (right `FIELD_CHECK`)
`GET /api/mobile/manage` (ETag) · `POST /api/mobile/manage/decide` `{kind: STEP|WORK, id, yes, code, reason, seal}` · `GET /api/mobile/manage/photos/{id}` · `GET /api/mobile/manage/papers/{step}` · `POST /api/mobile/manage/warnings` `{back, kind, projectId, subjectId, mark}`.
Examples read by both repositories: `contract/mobile/examples/manage-response.json`, `manage-decide-request.json`.

## Not here, on purpose
To pay, to correct a quantity, to name a team, to choose a source of money: at the office. No notification of its own: « Être prévenu » of the phone is enough for now.

## Proof
Server `mobile/manage/ManageTest` (same figures as the office, two people at once, refused to the foreman and to another company). Phone `test/features/manage_test.dart` (two touches counted, without internet nothing leaves later). **Never tried on a real phone.**
