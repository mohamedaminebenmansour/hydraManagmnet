# Spec — Sign-in in two steps (T121)

> Decision **D250**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 24/12/2026 (« always the best recommendation, configurable from company to company »).

## 1. Purpose
A password can be seen, guessed or lent. With the second step, a stolen password alone opens nothing: HYDRA also asks the code shown on the person's phone. Free application, no SMS to pay, works without network.
Click budget (DS-03): at each sign-in, one field and one press more; none on a known device. To set it up: 4 presses, once.

## 2. Rules
- **DE1 — The company chooses** who must have it: nobody (default, each person may), the people with a money or administration right, or everybody. The rights are the list of `SessionRules` (T16). Who gives the rule has it first.
  The rule counts from the next sign-in: the work of today is not cut. Then the only page open is the one that sets it up.
- **DE2 — The password again** to start: an open screen on a desk is not enough. The same with a code, to stop or to get new paper codes.
- **DE3 — On only after a first good code.** A phone that did not read the image locks nobody out.
- **DE4 — Eight codes on paper**, each works once. The server keeps only their print; they are shown once.
- **DE5 — A code works once**, 30 seconds before or after its time at most. Wrong codes count with the wrong passwords: 5 in 15 minutes and the door closes, and a good password does not open it again.
- **DE6 — A known device** is not asked again for the days the company chose (30; 0 = ask every time). The person ticks the box. A new password, « Déconnecter mes autres appareils », a stop or a reset forget the devices, and stop the phones of the site app (`connexion-telephone.md`). A shorter time counts for the devices already known.
- **DE7 — Phone and paper lost**: a person with `USER_UPDATE` resets it, never his own and never the gérant's, after speaking with the person. The person is signed out everywhere and receives an e-mail. For the gérant: `hydra second-step-off <e-mail>` on the server.
- **DE8 — The secret of a phone is encrypted** (AES-GCM) with a key that is only on the server (`HYDRA_SECRET_KEY`), so a copy of the database gives no code. It never appears in the history or in an answer after the setup.
- **DE9 — Every event is in the journal**: on, off, reset, new codes, paper code used, wrong code, rule changed.

## 3. Where
| What | Where |
|---|---|
| Back | `auth/SignIn` (end of the sign-in), `auth/second/` (`Totp` = RFC 6238, `SecretBox`, `SecondStepService`, `SecondStepRuleService`), `security/PasswordChangeRequiredFilter` (the setup page is the only one open) |
| API | `POST /api/auth/login` answers 202 when a code is needed, `POST /api/auth/login/code`; `/api/me/second-step` and `/start`, `/confirm`, `/codes`, `/stop`; `/api/second-step/rule` (`ORG_SETTINGS`); `/api/second-step/people/{id}/reset` (`USER_UPDATE`) |
| Front | `features/login/`, `features/account/second-step*` (« Mon compte », page `/deux-etapes`), « Entreprise », tab « Connexion » |
| Tables (V133) | `second_step_setting`, `second_step`, `second_step_code`, `known_device` |
| Tests | `auth/second/SecondStepTest`, `TotpTest`, `login.spec.ts`, `second-step.spec.ts` |

## 4. When something goes wrong on site
| What happened | What HYDRA says | What to do |
|---|---|---|
| The clock of the phone is wrong | « Code incorrect… vérifiez que l'heure du téléphone est automatique » | Automatic time in the phone |
| The phone is in the car or broken today | « Tapez un code de secours » | One of the eight codes on paper |
| New phone | « Mon compte », « Changer de téléphone ou arrêter » | Stop with the old phone or a paper code, start again |
| Phone and paper lost | The person cannot enter | « Entreprise », « Connexion », « Téléphone perdu » |
| Somebody else knows the password | Wrong codes in the journal | Change the password: known devices are forgotten |

## 5. Not done
A physical key and the fingerprint of the phone (passkeys): later, the same place receives them. A code by SMS: not planned, it costs money and is easier to steal.
