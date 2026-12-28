# Spec — A cash box without enough money says what to do (T325)

> `docs/product/ROAD-11.md` step 6, `docs/product/REAL-WORKFLOW-GAPS-2026-12-27.md` G7. No migration, no setting. Decision **D360**.

## 1. Purpose
HYDRA refuses a payment above the money of the box. The refusal is right, but the person did not know what to do next, and went back to Excel. Two causes are normal: the box is new and nobody said what it held, or
the money came in and was not written yet. The form now asks the right question and gives the button. Click budget: 1 to open, 2 to write the entry, and the payment is still there.

## 2. Rules
- **CV1 — The refusal stays.** No box goes below zero, whatever the date. The message ends with « Une entrée d'argent manque ? Écrivez-la d'abord. », also for who approves.
- **CV2 — « Quel était l'argent au départ ? »** A box never counted, where no money ever moved, asks it on its page, in « Ma caisse » and in the payment form. The answer is its first count.
- **CV3 — The money of the start is never a gain.** The first count of such a box stays to decide, even under the tolerance of the company. Who may decide the gaps, and does not hold the box, says it in the same window
  (« Oui, argent du départ »); the owner may for his own box. For the others: « Le gérant confirmera ». It becomes a « solde de départ », not verified (T118).
- **CV4 — « Une entrée manque ? »** opens the entry of money for this box in a panel. The payment typed behind stays, and is checked again when the panel closes. An entry above the limit of the person waits for another one:
  the payment stays refused until then.
- **CV5 — Boxes only.** A bank account gets its balance from its statement; a current account is a debt. The question is not asked to a person who may not read the box.

## 3. Where
| What | Where |
|---|---|
| Back | `cash/count/NewBox`; `missing` of `GET /api/cash/operations/check`; `untouched` of the box and of « Ma caisse »; `start`, `mayKeepStart` of a count |
| Front | `operation-form`, `count-dialog`, `cash-box-card`, `field/my-box-card` |
| Tests | `cash/count/NewBoxTest`, `operation.spec.ts` |
