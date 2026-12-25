# Ten voices in ten minutes (T185, D297)

**One hour a day of listening is where people give up.** `a-ecouter.md` says what a message is; this page says how one person treats ten of them without going back to the list.
Everything here helps the listener. The chantier has nothing more to do.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| EV-1 | A message that is finished opens the next one of the list, in the order of the list (danger, urgent, who waits the longest). It passes over what somebody else has in hand. « Suivant » and « Précédent » do the same by hand; « Suivant (3) » says how many are left. A box « Ouvrir le message suivant tout seul » stops it, on this computer | `voice-queue.ts` |
| EV-2 | **The next sound does not play alone**: playing it is taking it (VO-4), and nobody must hold a message he did not ask for. One press on the space bar plays it | `voice-panel` |
| EV-3 | Keys: space = play or stop, 1 to 4 = the four big buttons. Read by the place of the key, so it works on a French keyboard, where 1 needs « Maj ». Nothing happens while somebody writes | `voice-queue.ts` |
| EV-4 | « Confier à… »: a person who listens on this chantier, with a word. The message waits for him alone; when he is away it goes back to the others. The clock of late does not start again. The word is part of the message: who spoke may read it, and the form says so | `VoiceDesk.give` |
| EV-5 | Known speakers: a name typed once is proposed again with his subcontractor and his last chantier. « Le chef (ST-A) »: a subcontractor has several people. The wrong person is corrected in « Corriger », until something was made from the message, and never for who spoke in HYDRA with his own account | `VoiceQuery.start`, `VoiceDesk.correct` |
| EV-6 | « Peut-être déjà demandé »: the requests not finished of the same person, or of the same subcontractor, on this chantier in the last 7 days (the company changes the number). « C'est la même » joins, and makes no second request | `VoiceHelp` |
| EV-7 | The same **thing**, asked by anybody, is said in the form when the article is chosen: HYDRA does not know the thing before, because it does not listen (D160). The name of who asked only to who may open that request | `SiteRequestAnswers.twins` |
| EV-8 | « Ce qu'il demande d'habitude »: the last things this person asked on this chantier. One press writes the thing and the unit, **never the quantity**: it is shown beside, and typed again | `VoiceHelp`, `need-ask` |
| EV-9 | « Répondre sur WhatsApp »: the listener writes, WhatsApp opens with the text, the listener presses send there. HYDRA keeps the text on the message; it does not know whether it was sent, and the form says it | `voice-say` |
| EV-10 | The number is optional; without it WhatsApp asks to whom. It is read only by who listens to a message of this person. It is not in the history, not in the audit, not in an export; erased, it is gone. The history says nothing | `voice_phone` |
| EV-11 | A proposal is never chosen alone: nothing is ticked, nothing is sent before a press | — |

## Choices taken (the owner is away)
- One word for who speaks everywhere: function `hydra_speaker` (list, « À faire », dossier, history, Excel).
- 8 digits are a number of Tunisia (216 is added). Another country is written with + or 00.
- A request asked in « the same person » counts his account, his subcontractor, and the requests made from his earlier voices.
- No table of contacts: a speaker is what was typed before. Less to keep, nothing to clean.

## Short plan
- Data V168: `site_message.given_by/given_at/given_word`, a name together with a subcontractor, `voice_phone` (outside the history), `voice_setting.again_days`.
- Back: `VoiceHelp` (`GET /{id}/help`, `PUT /{id}/phone`), `POST /{id}/give`, `correct` with `who`.
- Front: `features/voice/`. Presses for a simple message, from the list: line, space, « Créer une demande », thing, quantity, « Créer la demande »; the next one is open.
- Tests: `voice/FastListenerTest`, `voice-queue.spec.ts`, `voice.spec.ts`; story `e2e/stories/24-fast-listener.mjs` (ten messages, with the time).

## Open questions
- **Law (question for the lawyer)**: may the office keep the private number of a chef of a subcontractor, for how long, and must he be told?
- « Done » of the road step asks a person who saw the page once: a person must try. The story measures the machine and the presses only.
