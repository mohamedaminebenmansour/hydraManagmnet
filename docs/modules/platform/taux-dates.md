# Spec — legal rates with a start date (T85)

> Decision **D216** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's go of 23/12/2026 (« always make the best recommendation »). The rates themselves are **not confirmed by the accountant** (`52` H-15, K-02):
> HYDRA starts with those it used until now (TVA 19 %, retenue à la source 1,5 %, retenue de TVA 25 %) and each one can be changed on the page.

## 1. Purpose
A law changes a rate on 1 January. The bills of last year keep theirs, the next ones take the new one. Today the rates of a market lock after its first bill, so the new rate cannot be entered at all; and on a
subcontract, changing the TVA would change the account of works already validated.

## 2. Rules
- **TX1 — A rate has a first day.** Three legal rates: TVA, retenue à la source of the client, retenue de TVA of the client. What a contract fixes (retenue de garantie, avance) is not legal: it stays locked (MK6, ST12).
- **TX2 — Nothing old changes.** An issued décompte keeps its figures. A record that already has a paper after the first day takes the new rate **the day after that paper**, and the page says so.
- **TX3 — Typed once, applied by a person.** The page « Entreprise → Taux » shows the running markets and contracts it touches. Those with the old general rate are ticked; those with another one (0 % for a suspended TVA) are
  shown and not ticked. Nothing is applied that was not shown.
- **TX4 — General or special.** « Pour toute la société » also becomes the rate proposed on the next market or contract. Otherwise it only touches what is ticked (a suspension granted to one market).
- **TX5 — Which rate for which paper.** The rate in force on the **last day of the period**. When a rate starts inside the period, HYDRA says it: make one décompte up to the day before, then another. When a décompte takes back works
  billed at another rate, it says it too. (To confirm by the accountant: for the retenue à la source the day of payment may count.)
- **TX6 — Subcontractors.** TVA only, and only for prices HT: the works of each attachement carry the rate of the last day of its period. (The retenue à la source of subcontractors is T24d.)
- **TX7 — A mistake is cancelled, never erased**, and only while no issued décompte nor validated attachement used the rate. After, the correction is a new rate with its first day.
- **TX8 — Rights**: `ORG_SETTINGS`, as the other settings of the company. Reason and reference of the text are asked (« LF 2027, art. … »).

## 3. Example (test `TaxRateTest`)
Market at 19 % / 1,5 % / 25 %. Bill n°1 up to 20/12: 1 000 HT → TVA 190. TVA 20 % from 01/01. Bill n°2 up to 31/01: 1 000 HT → TVA 200. Bill n°1 did not move.
Subcontract HT: 1 000 validated in December, 1 000 in January → TVA 190 + 200 = 390.

## 4. Data (V109)
`tax_rate` (kind, rate, first day, general or not, reason, who, cancelled) · `tax_rate_use` (rate, market or contract, first day for this one). Isolation and history on both. A trigger refuses a use that would touch an issued paper.
The columns of the market and of the contract stay: the rates of its start.

## 5. API and screen
`GET /api/tax-rates` · `GET /api/tax-rates/targets?kind=&from=&rate=` · `POST /api/tax-rates` · `DELETE /api/tax-rates/{id}` · `GET /api/tax-rates/current` (forms).
« Entreprise », tab « Taux »: the three rates in force and the coming ones; « Changer un taux » opens a panel: rate, new value, first day, text, then the list of what it touches. The page of the market says « TVA 20 % depuis le 01/01/2027 ».
