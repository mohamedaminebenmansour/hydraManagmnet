# Spec — « Son compte »: what we owe a supplier, and his own statement beside ours (T451)

Why: `docs/product/CASH-FAULTS.md` CF5, CF11. The supplier page said what was paid, never what is left, and nobody could compare his statement (relevé) with ours.

| Rule | What it says |
|---|---|
| CO1 | « Son compte » lists his invoices and credit notes, with the rest and the paper of each. The rest is `facture_balance`, the same as « À payer » |
| CO2 | The balance counts validated invoices only. A draft is said beside it, with its amount |
| CO3 | The person types the balance written on his statement. HYDRA says the difference and what explains it. Nothing is stored |
| CO4 | Money paid without an invoice is said apart. It is not taken off alone: a person links it |
| CO5 | First the one paper that is exactly the difference; then two papers together; then the papers that go the same way. Sums only, no guess |
| CO6 | Two rights: `INVOICE_READ` and `CASH_READ`. Invoices of a chantier that the person does not see are not counted |

`GET /api/parties/{id}/account`, `GET /api/parties/{id}/account/compare?balance=`. Back: `cash/payable/PartyAccountQuery`. Front: `cash/party/party-account.component`. Test: `CashRepairsTest`.
