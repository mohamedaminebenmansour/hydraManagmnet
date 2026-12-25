# Spec — Where the sounds live, « Message privé », how long (T186)

> Road step 25. Decision **D300**, migration **V172**. Continues `a-ecouter.md` (T176), `dire-telephone.md` (T183).

## 1. Why
The sounds of the chantier were in the database: about 2 GB a year for a company that speaks 40 times a day, copied whole in every backup. And a voice shared from WhatsApp can hold words that are nobody's business.
The site gives nothing more: nothing changes for who speaks.

## 2. Rules
- **SK1 — « Message privé ».** Who listens hides one sound, at once, with a reason. From this moment **nobody** hears it, the gérant neither: every address refuses it, also « Dit par… », the dossier and the phone app. The line stays: who, when, hidden by whom and why.
  The gérant alone may put it back, or delete it for ever. Two acts: hidden first, deleted after. A deleted sound does not come back, and its line says so. Nobody hears it from the press; its file leaves the disk two hours later, because a backup may be copying it.
- **SK2 — The delay is a setting, empty = never.** Only the gérant fills it (« Qui écoute ? », 1 to 120 months after the message is finished). HYDRA first says how many sounds it touches today; the first deletion comes **seven days later**, so that a mistake can be corrected. No value is proposed: the lawyer first.
- **SK3 — What is still discussed stays.** The delay never deletes a sound when its message is not finished, when a request or a problem made from it is still open, or when the subcontractor who spoke contests a line on this chantier.
- **SK4 — Who heard it.** One line per person, message and day. Only the gérant reads it, on the message.
- **SK5 — A sound is never lost by a move.** The file is written, read again, compared with its fingerprint; only then the database lets its copy go. Stopped in the middle, started twice, on two servers: the same result. A copy that is different is not trusted: the database keeps its own, and the move of this sound is tried again.
- **SK6 — Nothing moves to a storage that does not last.** Where HYDRA says « Stockage temporaire », the sounds stay in the database.
- **SK7 — The fingerprint stays for ever**, also when the sound is hidden or deleted: the same voice added again opens the first message. It says nothing of the words.
- **SK8 — A file changed outside HYDRA is not played** as the original: its fingerprint is compared at each reading.

## 3. Choices taken (each one easy to change)
| Question | Choice | Where to change |
|---|---|---|
| Can the gérant hear a hidden sound? | No. He puts it back first, and the journal says it | `VoicePrivate` |
| One sound or the whole message? | One sound: the others of the message are often about the work | — |
| A private photo | Not here: a photo is a document of the folder, hidden or deleted there with its own rights | — |
| Voices of the office in a refusal (`answer_voice`, T141) | They stay in the database, as decided in T141: a few a week. The delay of SK2 deletes them too | `SoundJob` |
| When does the delay start? | When the message is finished | `SoundJob` |
| How fast are the old sounds moved? | 20 a minute for each company | `SoundJob` |
| Stop the move | `HYDRA_JOBS=false`, as for the other clocks | `hydra.env` |

## 4. Screens
- One message: under each sound, « Message privé »; two ready reasons and a free one. Then the line « Message privé, masqué par … : … »; for the gérant « Remettre » and « Supprimer pour toujours ». « Écouté par » for the gérant.
- « Qui écoute ? », last part, the gérant only: « Supprimer les sons », « Jamais » by default.

## 5. API and data
`POST /api/voices/{id}/parts/{part}/hide` (who listens) · `POST …/show`, `POST …/erase` (the gérant) · `GET /api/voices/{id}/heard` (the gérant) · `GET`, `PUT /api/voices/keep` (the gérant).
V172: `site_message_part` gets `storage_key`, `size_bytes`, `hidden_*`, `erased_*` and `playable` (calculated: neither hidden nor erased, the only word every other page asks); a trigger keeps the rules of SK5 and SK7 whatever the program does; `sound_heard`; `voice_setting.erase_months`, `erase_from`.
A file is `org/<company>/voix/<id of the part>`. Back: `answer/SoundStore`, `voice/VoicePrivate`, `voice/SoundJob`, `voice/SoundClock`.

## 6. Backup
`hydra backup` already copies the files after the database, so every sound named by the database is in the copy. `hydra proof` and `hydra restore` compare each sound with its fingerprint. `prove-restore.sh` plays it: a voice is said, the server is lost, the voice is heard again.
A deleted sound stays in the older backups until they are thrown away (`docs/REAL-SERVER.md`). An old backup brings it back: the delay deletes it again, but a sound the gérant deleted by hand must be deleted again by hand.

## 7. Tests
`SoundStoreTest`, `SoundJobTest`, `VoicePrivateTest`; `voice.spec.ts`. Played: `docs/product/SCENARIOS-2.md`, step 25.

## 8. Limits
- PostgreSQL uses the freed place again but does not give it back to the disk alone; the backups become smaller at once.
- Who has already heard, or saved, a private message has it. HYDRA can only stop the next person.

## 9. Open questions (`docs/plan-metier/52`)
- After how many months may, or must, a voice be deleted? (lawyer)
- Must a person be told that his voice was hidden, or deleted? Today he sees the line on his own message.
- Is a voice behind a **payment** a proof to keep as long as the invoice? Today the delay may delete it when the request is finished. (lawyer, accountant)
