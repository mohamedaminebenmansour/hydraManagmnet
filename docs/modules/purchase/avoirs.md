# Spec — « Avoir »: the credit note of a supplier (T451)

Why: `docs/product/CASH-FAULTS.md` CF3, CF4. A credit note could not be written at all: HYDRA refused a negative invoice, so the company paid the whole invoice.

| Rule | What it says | Where |
|---|---|---|
| AV1 | A credit note is written from the invoice it lowers, never alone. It keeps the supplier, the chantier and the order of this invoice | `CreditNotes.write`, `facture.credit_of` (V253) |
| AV2 | The person types the amounts of the paper, without the minus sign. The TVA is proposed with the rate of the invoice | `credit-note.component` |
| AV3 | It never takes off more than what is left to pay (`CREDIT_TOO_HIGH`). Above it, or on a paid invoice, it is a refund: money received from the supplier | `CreditNotes` |
| AV4 | Left to pay = TTC less withheld, less paid, less its credit notes. One source: `facture_balance`, `facture_paid` | V253, `AllocationService.left` |
| AV5 | It is a validated invoice with negative amounts: the chantier costs less. It is never paid (`FACTURE_IS_CREDIT`) and owes nothing itself | `cost_document` |
| AV6 | It is cancelled alone, and the invoice owes this part again. An invoice with a living credit note is not cancelled (`FACTURE_HAS_CREDIT`) | `FactureRules` |
| AV7 | A negative draft typed as an invoice is not validated: the message says where to write it. Before a payment to this supplier, it is said (`PAY_CREDIT`, warns on the first day) | `FactureRules.checkComplete`, `PayChecks.credit` |
| AV8 | Not for a subcontractor: his account is corrected by an attachement or a deduction | `CREDIT_SUBCONTRACT` |

`POST /api/factures/{id}/credits` `{reference, date, amountHt, amountTva, reason}`, right `INVOICE_WRITE`. Clicks: 2 and the amounts. Test: `CashRepairsTest`.
