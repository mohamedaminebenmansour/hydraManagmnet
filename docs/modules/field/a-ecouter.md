# « À écouter »: the voice of the chantier (T176, D293)

**The site keeps talking. HYDRA collects. One person in the office listens, and turns the voice into a real request or a real problem.**
Today the chantier sends a WhatsApp voice or calls. Asking it to fill a form is a second job, so the form (`besoin.md`) stays for who prefers it, and nobody has to change a habit.

How one person treats ten of them quickly (next message, keys, « Confier à… », known speakers, WhatsApp answer): `ecouter-vite.md` (T185).

**« Dire » is the main door, for everybody, also for who listens (T197, D304).** The others stay, as plain buttons. Which door is used is counted in « L'essai » (`docs/modules/trial/spec.md` TR13). Closing the form while somebody speaks asks first: nothing said is lost without a word (also « J'ai besoin de… » and « Un souci ? »).

## The four doors
| Door | Who | Presses |
|---|---|---|
| « Dire »: speak, « Envoyer » (it also ends the recording) | who has HYDRA open | 3 |
| Share from WhatsApp (Android, HYDRA installed from Chrome): « Partager », HYDRA, who spoke, « Ajouter » | who received it | 2 in HYDRA, and the name |
| « Ajouter une voix WhatsApp »: one or several files, on a computer or a phone | office, chef de chantier | the button, the file, who, « Ajouter » |
| « Noter un appel »: who called, one line. The message opens at once | who took the call | the button, who, « Enregistrer l'appel » |

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| VO-1 | A message changes nothing alone: no stock, no order, no money. Several files sent together are one message | `VoiceIntake` |
| VO-2 | Always an owner: the person named for the chantier, else for the company; away or not named: everybody with « Écouter les messages du chantier » on this chantier; nobody: the gérant | `hydra_message_turn` |
| VO-3 | Late after 4 h (urgent or danger) or 24 h: a colour and a line in « À faire ». The company changes both | view `site_message_now`, `voice_setting` |
| VO-4 | Playing it takes it in hand. Another person sees who has it, and may take it in his place: it is written. So one voice never becomes two orders | `VoiceDesk.take` |
| VO-5 | A request goes through `SiteRequestAsk`, a problem through `TicketService`: same checks, rights and circuit as a typed one. The record and its link are kept together or not at all | `VoiceDesk.need`, `problem` |
| VO-6 | One voice may give several records (« Ce message parle de plusieurs choses », then « C'est tout »). « Déjà connu » joins it to a record that exists | `VoiceDesk.join`, `finish` |
| VO-7 | « Je n'ai pas compris » sends the question back. A person with an account answers there; for a WhatsApp sender the office asks on WhatsApp and adds the answer to the same message | `VoiceDesk.ask`, `reply` |
| VO-8 | Closing without a record needs a reason, and the sender reads it | `VoiceDesk.close` |
| VO-9 | The sender always sees where it is: sent, heard by, become, never an amount | `VoiceQuery.where` |
| VO-10 | The hour said and the hour received are both kept, with who added it, and whether the hour comes from the file or was typed. HYDRA never takes the date of the file on the disk | `voice-words.saidIn` |
| VO-11 | Who hears it: who said it, who added it, who listens on this chantier, who serves the request made from it, the gérant. Never another subcontractor | `hydra_sees_message` |
| VO-12 | The same sound twice on a chantier is one message: the first one opens. Known by its bytes, not by its name | `VoiceIntake.known` |
| VO-13 | A sound is known by its first bytes; 2 MB each, 10 files a message. It is stored as received and only added, never changed | `VoiceParts` |
| VO-14 | The request says « Dit par… », with the sound one press away | `GET /api/voices/of/{id}` |
| VO-16 | Finished too early, or the request made from it was withdrawn (100 typed for 10): « Rouvrir ». The message comes back in my hand, what was made stays written on it, a withdrawn request is no longer counted in « Devenu » (T182) | `VoiceDesk.reopen` |
| VO-15 | HYDRA never listens (D160): no transcription, no guess. The search reads the words people wrote | — |

## Short plan (as built)
- Data: V166 (`voice_setting`, `site_message`, `site_message_part`, `site_message_link`, a view, three functions, right `VOICE_LISTEN`). The sounds are outside the history (`hydra_history_excluded`).
- Back: `voice/` (`VoiceIntake`, `VoiceQuery`, `VoiceDesk`, `VoiceSettings`), `/api/voices`. `need/` does not know `voice/`.
- Front: `features/voice/`, page `/a-ecouter`, tab « À écouter » of Chantiers; button « Dire » of the chef d'équipe and the mechanic, first link under the buttons of the chef de chantier; « Noter un appel » for the office.
- Share: `public/manifest.webmanifest`, `public/share-worker.js`, `core/shared-files.ts`. The worker answers one address and keeps **no page**, so nobody works on an old version. A share made before the sign-in waits one day in the browser.
- Permissions: say and add `FIELD_CREATE` or `VOICE_LISTEN`; listen `VOICE_LISTEN`; make a request also `FIELD_CREATE`, a problem also `TICKET_WRITE`. Given at the start to every role with `FIELD_CHECK`, and to Bureau, Achat, Magasin, Chef de chantier. « Rôles et accès » changes it.
- Tests: `voice/SiteMessageTest`, `VoicePartsTest`, `voice.spec.ts`, `home.spec.ts`, `places.spec.ts`; tried in the real application with a true Ogg/Opus file, at 1280 and 390 px.

## Not done, and why
- **To try on a real Android phone**: HYDRA in the « Partager » list of WhatsApp. It needs an https address and « Installer l'application » in Chrome. The receiver was tried here with a simulated share.
- An iPhone web page cannot receive a share: use the file. An old iPhone may not play a WhatsApp sound: « Télécharger » is there.
- A sign-in that ends while somebody writes no longer empties the page: the password is asked over it, then the same act is sent once (T182, `AuthService.signedBack`).
- No network: the page keeps what was said while it is open, and nothing after. The phone app keeps it and sends it later (T183, `dire-telephone.md`).
- A WhatsApp number of the company (T195) waits until the count of « L'essai » shows it is needed. Deleting after a delay and « Message privé »: done (`sons-gardes.md`). Calls are never recorded.
