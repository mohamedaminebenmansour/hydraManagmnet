# Courriers — start page

**What it does.** The register of the letters of the company: ours take a number by themselves and are proven by the copy with the stamp of the one who received them; those we receive take an arrival number. It says which letters have no
stamp, which wait for an answer, and which we must answer. Decision D233 (T95). Rules LR1 to LR10: `spec.md`. « Relancer » a client, a supplier or a subcontractor, in French or Arabic (T191, D307): `relancer.md`.

**Page.** `/courriers` (tab « Courriers » of « Chantiers »). `?courrier=<id>` opens one; `?modele=STOP&arret=<id>` or `?modele=RESERVES&ordre=<id>` prepares one from another page.

**Code.**
- Back `backend/src/main/java/tn/hydra/letter/`: `LetterRules` (pure: state, dates, writing of the number), `TextFill` (pure: the words between braces), `LetterModels` (model texts), `LetterDraft` (a letter ready to read again),
  `LetterService` (every change), `LetterQuery` (register, Excel), `LetterSettings`, `LetterPdf`, `LetterHome`, `LetterController` (`/api/letters`).
- Tables (V123): `let_setting`, `let_model`, `let_letter`, `let_file`. Trigger `hydra_letter_guard`: the text and the number of a numbered letter never change.
- « Relancer »: `RemindFacts` (what is late, read from `market/LateBills`, `subcontract/LateWorks` and the orders), `RemindService`, `RemindRules` (pure), `RemindHome` (« Accueil »), `RemindController` (`/api/reminders`); front `remind.component.ts`,
  one tag `<app-remind kind id>` on the order, the contract and the décompte.
- Front `frontend/src/app/features/letter/`. Rights `LETTER_READ`, `LETTER_WRITE`.

**Rules not to break.**
- The number comes only from `DocumentNumbering.take`, inside the transaction that numbers the letter. Never for a draft.
- « Letters » reads `market/delay`; `market` never reads « letters ». A stop or a service order is moved only through `StopService.askedByLetter` and `DelayService.reservedByLetter`.
- A new kind of letter asked by a page = one model with a `code`, and a link with `?modele=`. A new word between braces = one `v.put` in `LetterDraft`, and `PLACES` in `letter-words.ts`.

- (T238, V188, D318) « Papiers à renouveler » (`/papiers`): `letter/dated/`, `features/letter/dated/`. Spec `papiers.md`.
