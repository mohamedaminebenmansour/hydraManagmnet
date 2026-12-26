# Spec — Where the sounds live, « Message privé », how long (T186)

> Road step 25. Decision **D300**, migration **V172**. Corrected by T197 (**D304**, **V176**): SK3, SK9, SK10. Continues `a-ecouter.md` (T176), `dire-telephone.md` (T183).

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

- **SK9 — The other voices follow SK3 too (T197).** A voice also answers a refusal, comes with a request of the chantier, or says « Un souci ? ». The delay never counts from the day of the voice, but from the end of the thing:

| Voice of | The delay counts from | Kept, whatever the delay |
|---|---|---|
| « Un souci ? » | the day it was « Réglé » | while it is open; opened again, it counts from the next « Réglé » |
| A refused entry | the refusal | while it is « À corriger », and while what was sent again after it waits or is refused in its turn. « Déjà envoyé » asks for nothing more |
| A refused request of money | the refusal | — |
| A request of the chantier | the last thing that happened to it | while it waits or is served, while an urgent one must be explained, while its subcontractor contests a line on this chantier |
| Anything HYDRA does not know | never | always |

  One function says it (`hydra_old_answers`); the number shown before choosing the delay reads the same one. After the deletion the line stays and says « Son supprimé »: on the entry, the request, the souci, « Dit par… » and in the phone app. Never a play button that fails.
- **SK10 — A sound that cannot move (T197).** Three tries, then once a day. It stays in the database and is played from there. The gérant reads one line in « À faire »; « J'ai compris » in « Qui écoute ? » takes it away. One breakdown is said once, also when other sounds join it; it is said again only after everything had moved.

## 3. Choices taken (each one easy to change)
| Question | Choice | Where to change |
|---|---|---|
| Can the gérant hear a hidden sound? | No. He puts it back first, and the journal says it | `VoicePrivate` |
| One sound or the whole message? | One sound: the others of the message are often about the work | — |
| A private photo | Not here: a photo is a document of the folder, hidden or deleted there with its own rights | — |
| Voices of the office in a refusal (`answer_voice`, T141) | They stay in the database, as decided in T141: a few a week. The delay deletes them by SK9 | `hydra_old_answers` (V176) |
| When does the delay start? | When the message, the request or the souci is finished, or at the refusal | V172, V176 |
| A refused entry that nobody ever sends again | Its voice stays: HYDRA still shows it « À corriger ». Question Y-11 | `hydra_old_answers` |
| How often is a stuck sound tried? | 3 times in 3 minutes, then once a day | `SoundJob.TRIES` |
| How fast are the old sounds moved? | 20 a minute for each company | `SoundJob` |
| Stop the move | `HYDRA_JOBS=false`, as for the other clocks | `hydra.env` |

## 4. Screens
- One message: under each sound, « Message privé »; two ready reasons and a free one. Then the line « Message privé, masqué par … : … »; for the gérant « Remettre » and « Supprimer pour toujours ». « Écouté par » for the gérant.
- « Qui écoute ? », last part, the gérant only: « Supprimer les sons », « Jamais » by default.

## 5. API and data
`POST /api/voices/{id}/parts/{part}/hide` (who listens) · `POST …/show`, `POST …/erase` (the gérant) · `GET /api/voices/{id}/heard` (the gérant) · `GET`, `PUT /api/voices/keep`, `POST /api/voices/keep/stuck-seen` (the gérant).
V172: `site_message_part` gets `storage_key`, `size_bytes`, `hidden_*`, `erased_*` and `playable` (calculated: neither hidden nor erased, the only word every other page asks); a trigger keeps the rules of SK5 and SK7 whatever the program does; `sound_heard`; `voice_setting.erase_months`, `erase_from`.
V176: `answer_voice` keeps its line after a deletion (`erased_at`; nothing may delete a line any more), `hydra_old_answers`; `site_message_part.move_tries`, `move_next`, `stuck_at`; `voice_setting.stuck_seen_at`.
A file is `org/<company>/voix/<id of the part>`. Back: `answer/SoundStore`, `voice/VoicePrivate`, `voice/SoundJob`, `voice/SoundClock`.

## 6. Backup
`hydra backup` already copies the files after the database, so every sound named by the database is in the copy. `hydra proof` and `hydra restore` compare each sound with its fingerprint. `prove-restore.sh` plays it: a voice is said, the server is lost, the voice is heard again.
A deleted sound stays in the older backups until they are thrown away (`docs/REAL-SERVER.md`). An old backup brings it back: the delay deletes it again, but a sound the gérant deleted by hand must be deleted again by hand.

## 7. Tests
`SoundStoreTest`, `VoicePrivateTest`, `VoiceStillNeededTest`; `voice.spec.ts`, `voice-first.spec.ts`. Played: `docs/product/SCENARIOS-2.md`, step 25.

## 8. Limits
- Before T197 the delay deleted the voices of SK9 by their age only. It was never merged nor used by a company; a sound already deleted would not come back.
- PostgreSQL uses the freed place again but does not give it back to the disk alone; the backups become smaller at once.
- Who has already heard, or saved, a private message has it. HYDRA can only stop the next person.

## 9. Open questions (`docs/plan-metier/52`)
- After how many months may, or must, a voice be deleted? (lawyer)
- Must a person be told that his voice was hidden, or deleted? Today he sees the line on his own message.
- Is a voice behind a **payment** a proof to keep as long as the invoice? Today the delay may delete it when the request is finished. (lawyer, accountant)
