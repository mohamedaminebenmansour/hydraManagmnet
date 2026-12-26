# A refusal that everybody understands (T141, D263, V142)

The office refuses an entry of the site or a request of money. The person may not read French, or not read at all.

## 1. Rules
- **RF1: a reason of a short list, in one press.** The phone knows each code and says it in French, Arabic or English with a picture. A word can be added, or written alone. One of the two is needed.
- **RF2: the voice of the office**, 60 seconds at most: touch to start, touch to stop, listen, erase. It is an addition, never the only answer: the exports, the history and a phone without sound need the reason. HYDRA keeps the sound and plays it, it never listens to it (D160).
- **RF3: the refusal and its voice are one transaction.** A bad sound refuses nothing.
- **RF4: heard by** the person who sent the entry or asked for the money, on the phone, and by who sees the entry at the office. It is never changed after; the delay of the company may delete the sound (`sons-gardes.md` SK9), and the page then says « Son supprimé ».
- **RF5: the French text is always kept** (`refuse_reason`: « Quantité à revoir : R1 fait 12 m »), for the lists, the exports and an app of before.

## 2. Where
`answer/` (`RefuseReason` = the list, `Refusal`, `AnswerVoice`), columns `refuse_code` of `site_entry` and `money_request`, table `answer_voice` (in the database, so it is in the same backup; insert only, no history). `POST …/refuse` takes `{code, reason, voice}`, voice in base64.
The phone: `reasonCode`, `reasonNote`, `reasonVoice`, `reasonVoiceErased` in `GET /api/mobile/entries`, the sound at `GET /api/mobile/answers/{id}/voice`. Front: `shared/refusal.component.ts`, `shared/voice-recorder.component.ts`. The browser gives the microphone only on a safe address (https); without it the button is not shown.
A new reason = `RefuseReason`, `refusal.component.ts`, and the words and the picture of the app. An app that does not know a code shows the French text.
Tests: `mobile/MobileTeamAndMoneyTest`, `cash/request/refusal.spec.ts`.
