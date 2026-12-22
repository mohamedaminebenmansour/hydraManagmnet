# Spec — The open advance, said before the next payment (T37, lesson A2)

> Lesson: `docs/core/FIELD-LESSONS.md` A2. Decision **D175** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always
> as expert take best recommendation »): each choice is the recommended option, written here so the owner can change it.

## 1. Purpose
On real records, machine owners received an advance during the month and then the full amount at the end of the month. Nothing said that the advance was still open.

## 2. Rules
- **AP1 — Said to who asks.** « Payer » to a person or a supplier who holds an open advance: « Ce qui va se passer » gives the open amount, since when, and what stays to pay.
- **AP2 — Said to who approves.** The same sentence is on the bon, while the payment is not validated. It is calculated at each reading: an advance justified in between is no longer said.
- **AP3 — The sentence follows the amount.** Payment above the advance: what stays to pay. Payment covered by the advance: justify it instead of paying. One more advance: the new total.
- **AP4 — Not for a subcontractor.** Every payment already comes off his account (ST1); saying it twice would be wrong.
- **AP5 — Said, never blocked, and never deducted by HYDRA.** The advance may be for another work, and only the relevé (CB10) turns an advance into a cost. A lower amount typed without a
  relevé would leave the advance open and lose the cost. The lesson asked for a reason before the visa: not done, a required reason on each payment is soon filled with « ok ». An
  advance forgotten for good is caught by the alert `ADVANCE` and by the ceiling of « Deux preuves » (T38).
- **AP6 — One source.** Same rows as « Avances ouvertes » (`AdvanceQuery`, CB9). A person sees only the advances he may see: an advance outside his chantiers is not said.

## 3. API and tests
`GET /api/cash/operations/check` (new parameter `moneyKind`) · `GET /api/cash/movements/{id}/deliveries` (list `warnings`). No table, no migration.
Tests: `cash/batch/OpenAdvanceTest` (sentences), `cash/operation/DeliveryRefsTest` (before, at the visa, after the return, subcontractor), `operation.spec.ts`.
