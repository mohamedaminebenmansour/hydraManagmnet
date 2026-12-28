# Spec — « Prévenu tout de suite » (T184)

> Road step 23. Decision **D299**, migration **V171**. Next to the morning e-mail (`mail-du-matin.md`): same package `notice`, same table `notice_sent`.

## 1. Why
An urgent message is late after four hours, but only for the person who opens HYDRA. The e-mail leaves once a day. A person who must act can now be told in less than a minute, on the phone or the computer of his choice.
The site gives nothing more: the chef d'équipe is told by the app he already has, at each synchronisation.

## 2. Rules
- **PT1 — Off until each person says yes on his device.** « Mon compte », « Prévenu tout de suite », one press, then the question of the browser. Nobody decides it for another person. The yes is for this person on this device:
  another person who signs in on it is not told there, and the first one finds his yes again when he comes back.
  Removed from the list by another of his devices, it stays silent until he says yes on it again.
- **PT2 — No name, no amount, no chantier.** « Un message urgent attend. » A phone lies on a table (same reason as MM5). The notice opens the right page, where the rights are checked as always.
- **PT3 — What is told, nothing else** (changed by D353, T339; five things before): an urgent message to listen to · a question to me · an answer to me · a payment to decide ·
  « C'est à vous » : a step of any circuit reaches me (order, request of the chantier, signalement, document, contract), an accepted request is mine to prepare or to buy, a signalement is given to me, or is repaired and I said it ·
  « Votre demande a une réponse » : what I asked is accepted, ordered or closed · my request refused.
  « To me » is the rule of « À faire » (`MyActionsSql`): who has the turn, his replacement when he is absent. What I just did myself is never news for me. It is read from the step (`WaitingFor`), so a new kind of circuit is told without new code.
- **PT4 — The company chooses the hours**: 07:00 to 19:00 by default, no Sunday by default. What arrives outside waits for the next opening. One exception, always told: a message marked « danger ».
- **PT5 — Several in ten minutes = one notice.** The first leaves at once; what follows waits until ten minutes have passed and leaves together: « 3 choses vous attendent. » A danger does not wait behind something else.
- **PT6 — Never inside the act.** A clock looks every 20 seconds at what is already written in the database. The service of notices is down: the message, the payment, the refusal are kept as always; the notice is tried three times, then given up. « À faire » still shows it.
- **PT7 — Never twice.** One line per person and thing in `notice_sent`, written before the notice leaves (MM2). Two servers or a restart change nothing.
- **PT8 — Only what is new and still waits.** Nothing from before the yes, nothing older than three days, nothing that somebody finished in the meantime.
- **PT9 — Signed out = nothing more on this device**; its line is deleted. The same when the service says « gone », when the account is closed, when the sessions are ended (« Déconnecter mes autres appareils », new password).
- **PT10 — The app of the site** says it itself after a synchronisation: « Une question du bureau vous attend. », « Une de vos saisies a été refusée. », « Le bureau vous a répondu. » Off until the person says yes: asked once on « Mes envois », while his last entry waits, then changed in « Moi ».
  Same hours as the company (`news` in `GET /api/mobile/start`; null = stopped). While an answer is awaited, Android looks about every half hour, with network, at those hours only. Not told when he has the app in front of him. No outside service, no new address of a person sent anywhere.

## 3. Choices taken (each one easy to change)
| Question | Choice | Where to change |
|---|---|---|
| Which service carries it | The one of the browser (Google, Mozilla, Microsoft, Apple). Free, no account. The text is closed with the key of the device: the service cannot read it | — |
| Which addresses are accepted | A closed list of these four; `https` only; no redirection followed | `HYDRA_PUSH_SERVICES` |
| Keys of the server | One secret, `HYDRA_PUSH_KEY`; both signing keys are made from it at start. Empty: nothing leaves, and the page says so | `hydra.env` |
| Company switch | On (each person still has to say yes). The gérant can stop it for everybody | « Entreprise », « E-mails et notifications » |
| Danger at night | Always told, even at night and on Sunday | rule PT4 |
| What is « an answer to me » | The office answered or closed my message, or the site answered the question I asked. A request made from my message is not told: it is not a question of minutes | `PushQuery` |
| When a step counts as new | When it began, or when somebody gave it to me later (« Confier à… », replacement): a step given after five days is told | `WaitingFor` |
| What is « ordered » | The order made for my request is confirmed. A draft order is not an answer | `PushQuery` |
| What is « refused » | A request of the chantier, a site entry, a request for money, a payment or an order that I made | `PushQuery` |
| How far a phone switched off is told | Four hours; only the last notice is shown | `PushSender` |

## 4. Pages and API
| Where | What | Right |
|---|---|---|
| `/mon-compte`, « Prévenu tout de suite » | Yes on this device, « Essayer », my devices, remove one | signed in |
| `/entreprise`, « E-mails et notifications » | On or off, hours, Sunday, how many people said yes | `ORG_SETTINGS` |
| `GET /api/notices/push` · `POST /api/notices/push/devices` · `DELETE …/devices/{id}` · `POST /api/notices/push/here` · `POST /api/notices/push/try` | Me and my devices only | signed in |
| `GET`, `PUT /api/notices/push/settings` | The company | `ORG_SETTINGS` |

`share-worker.js` shows the notice and opens the page. It still keeps no page of HYDRA.

## 5. How it works
`PushClock` (20 s) → `PushJob`: the companies with a device (owner connection, `docs/core/DB-ROLES.md`) → `PushQuery`: what waits, for whom → `PushRules`: may it leave now → line in `notice_sent` → `PushSender`: closed (RFC 8291), signed (RFC 8292), sent.
`push_device`: person, address given by the browser, its two keys, « Chrome sur Android ». Outside the history: these are keys, and erased is erased.

## 6. Tests
`PushJobTest` (real server and database, false push service): the five things, the hours, ten minutes, twice, another company, signed out, gone, service down, three tries. `WebPushTest`: the example of RFC 8291, the signature. The address outside the list, `http` and the redirection are in both.
`TurnNoticeTest`: a request, an order, a payment, a signalement, a step given later, a refusal said once, another company.
Front: `push-choice.spec.ts`. App (`hydra_v0`): `test/core/sync/office_news_test.dart`, `test/features/news_test.dart`. Played: `docs/product/SCENARIOS-2.md`, step 23.

## 7. Limits
- The replacement of a person who becomes absent is told of the steps that arrive from then on; the steps already there are in « À faire » and in the e-mail of the morning.
- A counting of the cash box, a RIB to check and money asked for a box are not told: they are in « À faire ».
- **iPhone:** only when HYDRA is installed on the home screen (iOS 16.4 and after). The page explains the two presses.
- A phone in « do not disturb », or a brand that stops background work, may show it late.
- The app of the site is not told in the minute: at its next synchronisation (about every half hour while an answer is awaited, never exact on Android; some brands stop it).
- Never tried on a real phone nor with a real service (Google, Mozilla, Microsoft, Apple): only with a false service, which opens the letter as a browser does.
- « Sent » means that the service took it, not that the person read it.
- Public holidays are not known (as MM6).

## 8. Open questions (`docs/plan-metier/52`)
- Should a chef be told in the minute too? It needs a Google account of the company (Firebase) in the app.
- « Danger » at night to everybody who may listen, or only to one person on duty?
