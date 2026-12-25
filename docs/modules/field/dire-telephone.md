# « Dire » in the phone app, without network (T183, D298)

**A chantier often has no network, and the web page keeps nothing once closed.** `a-ecouter.md` says what a message is; this page says how the phone (`hydra_v0`) sends it. The phone records facts, the server decides.

## Rules
| Rule | What happens | Where |
|---|---|---|
| DT-1 | The phone makes the id. Sent ten times, it is one message | `VoicePhone.receive` |
| DT-2 | The message arrives before its sound, like every entry of the phone. « À écouter » says « La voix est encore sur le téléphone de … ». The clock of late starts again when the sound arrives | `site_message_phone.files_expected` |
| DT-3 | A sound that arrives after the message was finished opens it again: a voice is never put away without being heard | `VoicePhone.receiveFile` |
| DT-4 | « Dit le » is the hour of the phone, never in the future; the gap with the server is kept. More than 5 minutes: « Heure du téléphone à vérifier » | `clock_gap_seconds` |
| DT-5 | No message without a chantier: refused | `PROJECT_REQUIRED` |
| DT-6 | The phone sends the print of each sound with the message. The same WhatsApp voice shared from two phones, or added in the web page, is one message, even before the sound arrives | `VoiceIntake.known` |
| DT-7 | A sound shared from WhatsApp was said by somebody else: the app asks who, and nothing more. Proposed without network: the people and the subcontractors of the chantier, and the names used before | `start`: `sites[].speakers` |
| DT-8 | « On vous demande une précision »: the question is played, the answer is a voice. An answer made without network can arrive when the office has finished: it opens the message again, it is never lost | `repliesTo` |
| DT-9 | The phone shows: not heard yet, heard, a question, what it became, answered, closed and why. **Never an amount** | `GET /api/mobile/entries`, `message` |
| DT-10 | « Dire » is the fifth big button. « Équipe » is said once a day: it becomes a line under the five. Still one touch | `hydra_v0`, `EntryAction.daily` |
| DT-11 | « Danger » makes it urgent (VM-3). Nothing else is asked: a kind, a photo and a word are optional | — |

## What the phone sends and receives (SV15 of `terrain-mobile.md`)
- `POST /api/mobile/entries`, kind `MESSAGE`: `category` (`MATERIAL`, `MACHINE`, `PEOPLE`, `PROBLEM`, `DANGER` or nothing), `source` (`SAID` or `WHATSAPP`), `speaker` `{userId, partyId, name}` for `WHATSAPP`, `saidFrom` (`FILE` when the day comes from the name of the file), `prints` (SHA-256 of the sounds), `repliesTo` (the message whose question is answered), `files`, `note`.
- `PUT /api/mobile/media/{id}`: a sound of 2 MB at most, M4A, OGG or WebM; a photo.
- `GET /api/mobile/entries`: items of kind `MESSAGE` with `message` `{heard, asked, answer, became, closed}`. The voice of the office: `GET /api/mobile/answers/{id}/voice` with the id written in `asked` or `answer`.
- An app of before T183 does not know the kind and passes over it.

## Choices taken (the owner is away)
- The share of WhatsApp is a small native receiver (20 lines of Kotlin): no plugin documents the sounds of WhatsApp, and one dependency less.
- Only sounds may be shared into the app. A photo shared would be a photo from the gallery, which the rules of the app refuse.
- The question arrives when the app reads the server; the notice on the phone is step 23.
- No list of the office in the app.

## Short plan
- Data V169: `site_message_phone` (one line per sending: message or answer), `site_message_part.phone_entry_id`.
- Back: `voice/VoicePhone`, `mobile/MobileIntake`, `MobileFiles`, `MobileMine`, `MobileStart`.
- Front: « À écouter » says that the voice is on its way, and the wrong hour.
- App: `features/say/`, 3 touches: « Dire », the microphone, « Envoyer ».
- Tests: `voice/VoicePhoneTest`, the examples of `contract/mobile/`, and in the app: 20 messages without network, the app killed in the middle, a shared file.

## Tried in the real application (`SCENARIOS-2.md`, step 22)
The server and the browser with 27 lines, then the **real outbox of the app** (`hydra_v0/testing/live/say_live.dart`): 20 voices kept without network, then sent to this server. The Kotlin of the share is compiled; it was never run on a phone.

## Open questions
- A real Android phone must try: the WhatsApp share, the battery manager that stops the sending in the background, the microphone with gloves.
