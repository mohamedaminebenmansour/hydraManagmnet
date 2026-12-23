# Spec — money to claim from the client (T104)

> Decision **D234** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026. Comes from `docs/plan-metier/54` R-54-12. Questions left, each with its default: `52` part V (V-09 to V-13).

## 1. Purpose
The contract gives rights that nobody uses: an advance never asked, prices never updated, late payments without interest, days lost because of the client and never paid. HYDRA reads what it already has and says: **this can be asked**.
A person decides, the letter leaves, the answer is recorded. HYDRA never writes money here.

## 2. Rules
- **AR1 — HYDRA proposes, a person decides.** A proposal is calculated at each reading and never stored. « Réclamer » or « Ne pas réclamer », with a reason, and one can change one's mind.
- **AR2 — Advance**: the contract card says a percent, and no advance is written on the market. The amount is an estimate on the amount HT; the person writes the right one.
- **AR3 — Price update**: more than n days between the offer and the date of the order to start (without an order: the notification). n = 120, décret 2014-1039 art. 36, a setting. The formula is in each contract: the person calculates and types the amount.
- **AR4 — Late interest**, for each bill **accepted** by the client (art. 101 to 103). The last day is the acceptance + the payment delay of the market (CB9). Simple interest: each day counts the money still missing that day, at the rate of
  that day, divided by 365 (or 360). A bill sent back, or not accepted yet, counts nothing.
- **AR5 — Never twice.** What was already asked or given up is subtracted. Under the minimum (100 TND) it is not proposed.
- **AR6 — The request is a letter** (`docs/modules/letter/`). The amount, the reason and the calculation of each bill are in the text. The stamped letter says by itself that the request was made, with its date and number; cancelling that letter puts the claim back to « à demander », unless the client has answered. The calculation is frozen the
  day it is decided. « Accepté » is a promise of the client: the money comes through a décompte or a transfer.
- **AR7 — HYDRA knows no rate.** The company copies the rate of the central bank with its first day. Without a rate for one day, no amount: « taux à saisir ». A wrong rate is removed, and the history keeps it.
- **AR8 — Indemnity**: each stop whose cause is « causé par le client » (art. 86 asks for a costed request with its proofs). The person types the amount.
- **AR9 — Rights.** Reading: `MARKET_READ`. Asking: `MARKET_WRITE`, or `CASH_DRAFT` (finance follows the payment, as CB10). Finance therefore also receives `LETTER_WRITE`, to write and number the letter of its claim. The stamped copy is filed by who may add documents (office, project manager), or finance says « Demande faite au client » itself. The company can take it back in « Rôles ». Limits and rates: `ORG_SETTINGS`.

## 3. Example (tests `ClaimRulesTest`, `ClaimTest`)
Bill of 100 000 to pay before 31/03, rate 7.3 %, year of 365 days. 50 000 paid 10 days late: 100. 30 000 still missing after 91 days: 546. 20 000 paid in time: 0. Interest: **646 TND**.

## 4. Data (V124) and API
`mkt_contract_card.offer_on`, `advance_percent` · `mkt_claim_setting` · `mkt_interest_rate` (dated) · `mkt_claim` (what a person decided, the request, the answer) · `let_letter.claim_id`. Company isolation and history on all.
`GET /api/claims`, `/export`, `/options`, `/{id}` · `POST /api/claims`, `PUT /{id}`, `POST /{id}/asked | answer | undo | cancel` · `PUT /settings`, `POST /rates`, `DELETE /rates/{id}`.

## 5. Screens
`/a-reclamer` (tab « À réclamer » of « Chantiers »): proposals first, then what was asked, filters, Excel with the calculation of each bill. Home: « Argent à réclamer à un client ».

## 6. Not in this step
The formula of the price update and its indexes. Revision of prices. Writing the accepted sum in the next décompte.
