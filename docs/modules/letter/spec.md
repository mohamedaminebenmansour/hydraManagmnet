# Spec — the register of letters (T95)

> Decision **D233** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026. Comes from `docs/plan-metier/54` R-54-03. Questions left, each with its default: `52` part V (V-06 to V-08).

## 1. Purpose
A public client answers papers, not telephone calls. In the file studied (doc 54), letters had no number, no copy with a stamp, and nobody knew which ones had an answer. With HYDRA a person writes a letter in one minute from a model that
is already filled, it takes its number, and **the register says each morning which letter is not proven or not answered**.

## 2. Rules
- **LR1 — The number** comes by itself, by company and by year, without a gap. It is taken when the letter is ready, never for a draft. A cancelled letter keeps its number and its reason. Letters received have their own series (`ARR-2026-0001`).
- **LR2 — A numbered letter does not change.** Its text, date, number and addressee are frozen, in the database too. A mistake = cancel, then write another one.
- **LR3 — The stamp is the proof.** The copy with the stamp (or the receipt of the post) and its date. Before that the letter is « à faire tamponner », late after n days. Closed without a stamp: the register says it is not proven.
- **LR4 — The delay to answer starts on the date of the stamp**, not on the date of the letter. No number of days = no answer is awaited.
- **LR5 — An answer is a letter** linked to the one it answers; it closes the wait. « Terminer » closes without a letter, with a reason (answer by telephone).
- **LR6 — Models.** The company changes the texts, adds some, hides some. HYDRA fills the market, the client, the chantier, the stop or the service order. The person reads it again and changes it. It is text replaced word by word, no AI (D160).
- **LR7 — What HYDRA does not know stays visible**: « [à compléter : lieu] ». A letter with such a hole takes no number.
- **LR8 — One action, both places.** The stamped letter of a stop says « asked to the client » on the stop, with the same paper, date and number. The stamped letter of reserves writes the date on the service order. A company that blocks a
  request without proof also blocks the number of its letter.
  **Cancelling the stamped letter undoes it**: the stop goes back to « à demander », the claim too, the date of the reserves leaves the service order. If another stamped letter asks the same thing, its date and number take the place. A stop the client has already answered keeps its story.
- **LR9 — Settings**: prefixes, writing of the number (`COU-2026-0021` or `021/2026`), next number (to follow a paper register; it only goes up), days for the stamp, usual days for an answer, signatory.
- **LR10 — Rights.** Reading: `LETTER_READ` on one's chantiers. Writing: `LETTER_WRITE`. Settings and models: `ORG_SETTINGS`. A letter about a stop or an order also needs `MARKET_WRITE`.

## 3. Example (tests `LetterRulesTest`, `LetterTest`)
Rain since 19/12. On 20/12 « Préparer la lettre » on the stop: the text is filled. Number `COU-2026-0001`. On 22/12 the client stamps the copy: the stop becomes « demandé le 22/12, COU-2026-0001 », the answer is awaited on 01/01 (10 days).
Their letter arrives, `ARR-2026-0001`, answers ours: both leave « À faire ».

## 4. Data (V123) and API
`let_setting` · `let_model` · `let_letter` (`direction` OUT or IN, `reply_to_id`, `stop_id`, `order_id`) · `let_file` (STAMPED, SCAN, ANNEX; the files are in the folder « Courrier » of the chantier). Company isolation and history on all.
`GET /api/letters`, `/export`, `/options`, `/{id}`, `/{id}/pdf`, `/{id}/files/{f}` · `POST /api/letters/prepare`, `POST /api/letters`, `PUT /{id}`, `POST /{id}/issue | stamp | files | close | cancel` · `PUT /settings`, `/models`.

## 5. Screens
`/courriers`: the register, filters, Excel, « Écrire un courrier », « Courrier reçu », « Règles ». The panel shows one next step. The PDF has the head of the company, and an empty frame for the stamp.
Home: « Courrier reçu, à répondre », « Courrier envoyé, sans cachet ou sans réponse ».

## 6. Not in this step
Sending the e-mail from HYDRA. A letter head for each company of a group. A signature drawn on the PDF. Reading a scan by a machine (D160: never).
