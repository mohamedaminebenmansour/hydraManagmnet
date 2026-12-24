# Spec — Sign-in of the site app on a phone (T128)

> Decision **D255**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 for steps 0 to 4 of the phone app.

## 1. Purpose
On site nobody types a password every morning. A person signs in **once** on the phone and stays signed in. If the phone is lost, the office stops it in two presses.
Click budget (DS-03): the person, 2 fields and 1 press, once. The office, 2 presses to stop a phone.

## 2. Rules
- **TP1 — The same doors as on a computer.** Same password, same code when the person has the second step (`connexion-deux-etapes.md`), same limit of tries (5 in 15 minutes, counted together with the browser). A person who must change the password, or set up the second step, does it first in a browser.
- **TP2 — One token per phone, for the app only.** It opens `/api/mobile/**` and no office page; the session of a browser does not open `/api/mobile/**`. The server keeps only a print. The token never appears in the history or in a second answer.
- **TP3 — Nothing about rights is in the phone.** Rights, roles and the state of the account are read at each call: a right removed at 10:00 is gone at 10:00.
- **TP4 — What stops a phone**: « Arrêter » by a person with `USER_UPDATE`; sign-out on the phone; a new password; a closed account; « Déconnecter mes autres appareils »; a reset of the second step. Entries not sent stay on the phone and leave after a new sign-in of the same person.
- **TP5 — A silent phone stops alone** after the days the company chose, counted from the last contact (30 by default, 1 to 90). The server never sees days without network, so the list shows « vu le ».
- **TP6 — In the journal**: sign-in, stop, change of the setting. Not each contact: `last_seen_at` is left out of the history.

## 3. Where
| What | Where |
|---|---|
| Back | `auth/phone/` (`PhoneSignIn`, `PhoneTokens`, `PhoneTokenFilter`, `PhoneService`, `PhoneController`), `mobile/MobileStart`, first chain of `config/SecurityConfig` |
| API of the phone | `POST /api/mobile/sign-in` (200 token, 202 a code is needed, 401, 403 with `PASSWORD_CHANGE_REQUIRED` or `SECOND_STEP_REQUIRED`, 429), `POST /api/mobile/sign-out`, `GET /api/mobile/start`. Header `Authorization: Bearer …`, no cookie, no CSRF |
| API of the office | `GET /api/phones`, `POST /api/phones/{id}/stop` (`USER_UPDATE`), `PUT /api/phones/setting` (`ORG_SETTINGS`) |
| Front | « Entreprise », tab « Connexion », « Téléphones de chantier » (`features/entreprise/phones.component.ts`) |
| Tables (V136) | `mobile_setting`, `mobile_phone` |
| Tests | `auth/phone/PhoneSignInTest`, `phones.spec.ts` |

## 4. When something goes wrong on site
| What happened | What to do |
|---|---|
| Phone lost or stolen | « Entreprise », « Connexion », « Arrêter » beside the phone. Change the password too if it may be known |
| New phone | Sign in on the new one, stop the old one |
| The app asks for the password again after a long absence | Normal (TP5). Nothing is lost, sign in again |

## 5. Not done
The fingerprint of the phone to open the app: done inside the app (`hydra_v0`), the server does not know it. Shared phones: one person signs out, the other signs in.
