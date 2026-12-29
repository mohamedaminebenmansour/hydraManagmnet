# Spec — Money given back is counted, once (T295, D357, V203)

> Asked by `docs/product/ROAD-11.md` step 2; found by `docs/product/SECOND-OPINION-2026-12-27.md`.

## 1. Purpose
The client paid too much and we gave a part back. A subcontractor gave back an advance. Before, the box moved and the account did not:
« reste à payer » and « reste à encaisser » were wrong, and the refund to the client was read as a cost.

## 2. Rules
- **AR1 — What it is.** Client: a validated payment **to the client of a market of this chantier**, without a nature, an invoice, an order or a « pour qui ».
  Subcontractor: a validated receipt **from a subcontractor who has a contract on this chantier**. A reversed movement is never money given back: the first one is already erased by its reversal.
- **AR2 — It is not a cost and not an income of work.** The cost of the chantier does not move for a client; it goes down for a subcontractor.
- **AR3 — A nature chosen is an expense.** The company buys something from its client: the person chooses the nature, and nothing is taken off the bills.
- **AR4 — An advance given back closes the advance.** The person says « Avance » in the form. HYDRA says it before the save when an advance is open. The share or fixed amount taken on the next situations follows what is left of it.
- **AR5 — Client bills.** The refund is taken off the last receipts, first those of the same day or before. A bill already « payé » may be open again: this is the truth. A refund cannot be marked as the retention.
- **AR6 — Said before the save.** « Ce qui va se passer » gives what will be left on the contract or the market after the refund.
- **AR7 — The box says the chantier (T358).** Money paid or received from the box of a chantier, with no chantier said, is written on the chantier of the box, also when a draft is moved to this box.
  The form, the contract, what is left to pay and the cost then read the same thing: `movement/MovementWriter.projectOfBoxes`.

## 3. Where
- `V203`: view `money_given_back` is the **only** place that says which movement is money given back; `hydra_sub_given_back`, `hydra_sub_left`, `hydra_sub_advances`, `hydra_sub_advance`, `cost_document`, `cost_part` read it. Every new sum of receipts of a market or payments of a contract reads it too.
- Back: `market/MarketBills.afterGivingBack`, `MarketQuery.known` (state `GIVEN_BACK`), `subcontract/AccountQuery.back`, `cash/operation/ClientDue`, `SubcontractorDue`.
- Front: « Rendu au client » in the receipts of the market, « Rendu » in the payments of the contract. The statement of the subcontractor has the same line.
- Test: `cash/MoneyGivenBackTest`.

## 4. Choices the owner may change
- A supplier who gives money back: his balance already followed it (T291), nothing here.
- V203 also gives back to the cost of a chantier the tax withheld on a subcontractor, which V170 had lost: the paid part was too small, never the total.
