# Spec — Sign-in of the site app on a phone (T128, T142, T146, T408)

> Decisions **D255** and **D264** (sign-in with a code), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 for steps 0 to 4 of the phone app.

## 1. Purpose
On site nobody types a password every morning. A person signs in **once** on the phone and stays signed in. If the phone is lost, the office stops it in two presses.
Click budget (DS-03): the person, 1 press and the camera, or 8 digits, once; with e-mail and password, 2 fields and 1 press. The office, 3 presses to connect a phone, 2 to stop one.

## 2. Rules
- **TP1 — The same doors as on a computer.** Same password, same code when the person has the second step (`connexion-deux-etapes.md`), same limit of tries (5 in 15 minutes, counted together with the browser). A person who must change the password, or set up the second step, does it first in a browser.
- **TP2 — One token per phone, for the app only.** It opens `/api/mobile/**` and no office page; the session of a browser does not open `/api/mobile/**`. The server keeps only a print. The token never appears in the history or in a second answer.
- **TP3 — Nothing about rights is in the phone.** Rights, roles and the state of the account are read at each call: a right removed at 10:00 is gone at 10:00.
- **TP4 — What stops a phone**: « Arrêter » by a person with `USER_UPDATE`; sign-out on the phone; a new password; a closed account; « Déconnecter mes autres appareils »; a reset of the second step. Entries not sent stay on the phone and leave after a new sign-in of the same person.
- **TP5 — A silent phone stops alone** after the days the company chose, counted from the last contact (30 by default, 1 to 90). The server never sees days without network, so the list shows « vu le ».
- **TP6 — In the journal**: sign-in, stop, change of the setting. Not each contact: `last_seen_at` is left out of the history.
- **TP7 — A code in place of the password (T142).** The office shows an image and 8 digits; the phone scans the image, or the person types the digits. For people who have no e-mail or do not write. It enters even before the first password was changed: nobody typed one.
- **TP8 — Who makes a code.** Each person for their own phone, in « Mon compte ». A person with `USER_UPDATE` for somebody of the same company, never for the gérant. The same right already gives a new password.
- **TP9 — What the code is worth.** One phone, 10 minutes, one code at a time for each person. The server keeps only a print. It stops with a new code, a new password, a closed account, « Déconnecter mes autres appareils ». When somebody else made the code, the second step is still asked if the person has it, and the person gets an e-mail when the phone enters. A company that asks for the second step: the person sets it up first.
- **TP10 — Trying codes.** 5 wrong codes in 15 minutes from one address, then it waits. The same answer for a wrong, used or old code: « Ce code n'est plus bon ».
- **TP13 — One box for every code (T435).** The code of a subcontractor has 10 digits and always begins with 9; the code of a person of the company has 8 and never begins with 9. The app knows at the first digit how many boxes to draw, and the last digit sends. Nobody chooses « I am a subcontractor ». Codes live 10 or 15 minutes, so an older code is no longer there the day after the update.
- **TP11 — The office is told when a phone gives no more news (T146).** After 2 working days without contact (the company chooses 1 to 15, or never; Sunday does not count, public holidays are not known), « À faire » and the morning e-mail say « Téléphone de chantier sans nouvelles » to who has `USER_UPDATE` and `ORG_SETTINGS`, and the list shows « Sans nouvelles ». Only the last phone of each person, still connected: not a stopped one, not a closed account, not one that must sign in again (TP5). The server cannot know if entries wait on the phone: it says to call, never that something is lost.
- **TP12 — « État du téléphone » (T408).** The phone says how it is: version, model, system, free space, the rights given (camera, place, microphone; « not known » is allowed), how many entries and files wait and since when, how many were refused in the last 7 days, and at most 5 last failures in closed words. It says it when the person presses the button of « Moi » (one press), and **alone** when something does not leave: waiting for more than one day, or refused. Alone: at most every 12 hours, and once more when all is right again. **Never a photo, a text, a position or an amount**: the server keeps numbers, hours, yes or no, and words of its own list; the rest is left out, never refused. Only the last state of each phone is kept. Hours are counted from the time between two hours of the phone, because its clock can be wrong. The office reads one line for each phone, « Saisies bloquées » when something does not leave, and « À faire » says « Téléphone de chantier où des saisies ne partent pas » to the same people as TP11. A phone that never reaches HYDRA cannot say it: that is TP11.

## 3. Where
| What | Where |
|---|---|
| Back | `auth/phone/` (`PhoneSignIn`, `PhoneCodes`, `PhoneTokens`, `PhoneTokenFilter`, `PhoneService`, `PhoneSilence`, `PhoneStates`, `PhoneController`), `mobile/MobileStart`, first chain of `config/SecurityConfig` |
| API of the phone | `POST /api/mobile/sign-in` with `email` and `password`, or `phoneCode` (200 token, 202 a code is needed, 401, 403 with `PASSWORD_CHANGE_REQUIRED` or `SECOND_STEP_REQUIRED`, 429), `POST /api/mobile/sign-out`, `GET /api/mobile/start`, `PUT /api/mobile/state` (TP12, example `contract/mobile/examples/phone-state-request.json`; a server from before answers 404 and the app says nothing). Header `Authorization: Bearer …`, no cookie, no CSRF |
| API of the office | `POST /api/me/phone-code` (each person), `POST /api/phones/codes` `{person}` (`USER_UPDATE`): `{personName, code, rows, until}`, `GET /api/phones`, `POST /api/phones/{id}/stop` (`USER_UPDATE`), `PUT /api/phones/setting`, `PUT /api/phones/silence` `{days}` (`ORG_SETTINGS`). `GET /api/phones` gives `told` for each phone (TP12) |
| Front | « Entreprise », tab « Connexion », « Téléphones de chantier » (`features/entreprise/phones.component.ts`, `phone-state.ts`); « Mon compte »; the panel of a person, « Sécurité ». All use `shared/phone-code.component.ts` and `shared/ui/qr.component.ts` |
| Tables | `mobile_setting`, `mobile_phone` (V136), `phone_code` (V143); `mobile_setting.silent_days` (V146); `mobile_phone_state` (V230) |
| Tests | `auth/phone/PhoneSignInTest`, `auth/phone/PhoneCodeTest`, `auth/phone/PhoneSilenceTest`, `auth/phone/PhoneStateTest`, `phones.spec.ts` |

## 4. When something goes wrong on site
| What happened | What to do |
|---|---|
| Phone lost or stolen | « Entreprise », « Connexion », « Arrêter » beside the phone. Change the password too if it may be known |
| « Ce code n'est plus bon » | Make a new one: it lasts 10 minutes and works once |
| « Sans nouvelles » | Call the person: no network, empty battery, or a holiday. If the phone is no longer used, « Arrêter »: the line goes away |
| « Saisies bloquées » | Call the person: open « Mes envois », press « Envoyer ». The line says why: refused, no free space, a right not given |
| New phone | A new code on the new one, stop the old one |
| The app asks to sign in again after a long absence | Normal (TP5). Nothing is lost, sign in again |

## 5. Not done
The fingerprint of the phone to open the app: done inside the app (`hydra_v0`), the server does not know it. Shared phones: one person signs out, the other signs in.
