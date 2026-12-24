# The invoice of the subcontractor (T155, D273)

**The account says what is due; the invoice proves it.** A subcontractor's debt is born when his attachement is validated. His invoice is the paper of that debt, not a second debt.
Before, 34 000 of validated work and its invoice of 34 000 were both « à payer »: somebody could pay twice.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| FS1 | An invoice without order, whose supplier has a contract on this chantier, asks « Pour quelle situation ? ». The situation of the same amount is ticked, else all of them when their sum is the amount, else the oldest without invoice. A person confirms | `SubInvoices.propose`, `sub-answer.component.ts` |
| FS2 | An invoice joined to a contract adds no debt. What is left on it is read from the account and is never more than the paper | V148 `hydra_sub_invoice_left`, view `facture_balance` |
| FS3 | More or less than its situations: both amounts and the difference are said. Above the limit (1 %, « Facture différente de la situation ») a reason is asked | `Control.SUB_INVOICE_GAP` |
| FS4 | Validated work without invoice = « Facture à recevoir », on the tabs « Compte » and « Attachements ». Paying it: *say* by default, or *ask a reason*, or *block* (« Payer sans la facture ») | `Control.SUB_NO_INVOICE` |
| FS5 | « Autre chose » (a machine he rents to us, material he sold us) stays an ordinary invoice: its own debt, its own cost; its payment does not pay his work | `facture.sub_other`, `hydra_sub_counted` |
| FS6 | A payment of the account settles the joined invoices in the same act, the oldest first. The retention stays due on the account and is never a late invoice | `AllocationService.settleAccount` |
| FS7 | He gives no invoice: a normal case. The payment is accepted, the reason is written on it | money form, « Pas de facture » |

- One situation has one living invoice; a cancelled invoice frees it. One invoice may cover several situations.
- The invoice that comes first says « Situation pas encore validée »: nothing is due on it before the work is validated. « Accueil » asks to join it as soon as a situation is free.
- An invoice typed before T155 is **never classed by HYDRA**. It is listed on the contract (« Factures à rattacher ») and on « Accueil »; until a person answers, the figures stay what they were.
- An invoice that has a payment cannot move between « situation » and « Autre chose », and cannot be cancelled: reverse the payment first.
- What was done before HYDRA (« situation de départ ») waits for no invoice.

## Short plan (as built)
- Data: V148, table `facture_situation`, columns `facture.sub_contract_id` and `sub_other`, functions `hydra_sub_work`, `hydra_sub_left`, `hydra_sub_invoice_left`. `hydra_sub_left` is the SQL twin of `Account`: `SubInvoiceTest` keeps them equal to the millime.
- Back: `subcontract/SubInvoices`, `SubInvoiceController`; the validation of an invoice calls `SubInvoices.accept`.
- Front: `features/stock/invoice/sub-answer.component.ts` (the question), `sub-invoice-card.component.ts` (on the invoice), contract page.
- Rights: reading `INVOICE_READ` (contract page: `SUBCONTRACT_READ`), answering `INVOICE_WRITE`, always on the person's chantiers.
- Touches: a new invoice, 0 more when the proposal is right; an old one, 1 (« Enregistrer »).
- Tests: `SubInvoiceTest` (10), `sub-answer.spec.ts` (5).

## Not decided here (for the accountant)
H-15, K-22: the withholding. Which paper replaces the invoice when there is none. HYDRA invents no rate.
