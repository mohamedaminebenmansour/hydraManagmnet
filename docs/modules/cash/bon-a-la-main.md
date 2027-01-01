# Spec: the bon written by hand is a real choice of the company (T432, ROAD-15 step 12)

> Why: story 428 and faults FF16 to FF18 of `docs/product/FINANCE-FAULTS.md`. A company that wrote its own paper n° 118 had two numbers
> for one payment (118 and « BP-2027-0004 »), and HYDRA filed a second paper beside the one that was signed.

## 1. Purpose
Some companies keep their own book of bons. HYDRA takes that paper as it is: its number, its photo, the same checks, the same place in « Le dossier ».

## 2. Rules
- **OP1, one choice for the company.** « Modes de paiement et modèle du bon », first question: « Qui écrit le bon ? » « HYDRA fait le bon » (default: nothing changes) or
  « Nous écrivons notre bon ». The right is `ORG_SETTINGS`. Bons already made never change.
- **OP2, one bon has one number.** With « Nous écrivons notre bon » and a number typed, this number is the number of the bon everywhere: card, list, Excel, PDF, replaced bon,
  « Où va l'argent », history. HYDRA takes no « BP » number for it, so its own sequence has no hole. Without a number typed, HYDRA makes its bon as usual: a forgotten number never stops a payment.
- **OP3, the photo is the bon.** The form asks the number and the photo together. The photo goes on the bon as its signed paper. Without it, the check « Bon écrit à la main sans sa photo »
  (`PAY_HAND_PHOTO`) speaks before the sending and once more after it, and the bon stays in « À compléter » until the photo comes. A line of the bank does not replace it:
  the bank proves that money left, not what was signed.
- **OP4, no second paper.** HYDRA files no PDF for it. « Résumé en PDF » draws a page that says it is only the summary of the paper written by hand.
- **OP5, the same checks.** Same amount, same cheque, same paper number (`PAY_PAPER`), more than what is left, other person, too much cash: nothing is skipped. The visas are the same.
- **OP6, tied to the contract** as any payment: by the invoice, or by the subcontractor and the chantier. « Le dossier » shows contract, attachement, then his paper.
- **OP7, found by its number** in Ctrl K: the line says « bon n° 118 ».

## 3. Not done, on purpose
- The number is not unique in the base: two chantiers may each have a book that begins at 1. The same number twice is said by `PAY_PAPER`. That check only warns: one paper may pay several lines (D359).
- HYDRA reads nothing in the photo (D160).

## 4. Data, API, tests
- V246: `payment_voucher_setting.own_paper`, `payment_voucher.own_number` (exactly one of `number`, `own_number`), view `payment_voucher_state` (`number`, `own_paper`).
- `GET/PUT /api/cash/payment-settings`: `own`. An older page that does not send it changes nothing. `GET /api/cash/vouchers/{id}`: `ownPaper`.
- Tests: `OwnPaperTest`, story `428-three-bons.mjs` way B.
