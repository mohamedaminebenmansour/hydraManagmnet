# Spec — « Payé pour quoi ? »: every payment has a document, or a written reason (T57)

> Decision: **D191** (`39` §9.3). Written on the owner's words of 22/12/2026 (« make the 6 steps automatically and always choose the best recommendation as expert »): each choice is the
> recommended option, written here so the owner can change it. Every figure below is invented.

## 1. Purpose
The proof of a payment (bank line, signed bon) says **that** the money left. It does not say **for what**. A company loses money in the payments nobody can explain three months later.
HYDRA finds the document behind each payment by itself, asks for one word when there is none, and gives the owner one figure per month.

## 2. Roles and permissions
| Role | When | What | Clicks |
|---|---|---|---|
| Finance, chef de projet (`CASH_DRAFT`, `CASH_SUBMIT`) | Each payment | Nothing when the document is there; else one reason | 0, or 1 |
| Finance (`CASH_DRAFT`) | Once a week | Opens the list, adds the paper or the reason | 3 per payment |
| Who approves | Each visa | Reads « Aucun document lié. Raison : … » on the bon | 0 |
| Gérant | Each month | Reads one share on the dashboard and in the Monday PDF | 0 |

No new permission. What a person sees of the money is unchanged (`hydra_sees_money`).

## 3. Rules
- **PS1 — Which payments.** Money that leaves for good: « Payer » of kind REAL. Not a transfer, a receipt, an advance to justify (its tickets do it, CB8), a caution or a loan. A cancelled payment asks for nothing.
- **PS2 — HYDRA finds the source itself**, the first that fits: 1 the invoice, for the part paid on it; 2 a cash ticket (relevé or « Ma journée »); 3 a decided cash gap; 4 the account of a subcontractor who has a contract on
  this chantier, paid himself or « pour lui »; 5 the number of a delivery note; 6 an order; 7 a paper added to the payment. One place decides: the view `payment_source`.
- **PS3 — A payment partly on an invoice is cut in two**: the invoice explains its part, the rest needs another source.
- **PS4 — No document: one reason.** Five usual ones in one click (salaire ou journée, impôt ou CNSS, frais de banque, petit achat sans ticket, document à venir) or a few words. It is typed with the payment or after it;
  the document can be added after too. The payment itself never changes; who wrote and when is kept, and the history keeps the older reason.
- **PS5 — It warns, it never blocks.** The form says « Aucun document lié … Le paiement part quand même ». The rules that already ask for something (supplier without an invoice, material without a delivery note) stay as they are, and nobody is told twice.
- **PS6 — The approver reads it** with the delivery notes on the bon.
- **PS7 — One figure per month**: money paid with a document ÷ « Payé ce mois ». Same lines, same filter as « Où va l'argent » (`SiteMoney`, D158), without the payments cancelled since. **A reason is not a document**: it does not raise the share.
  Rounded down, so « 100 % » is really everything. Nothing paid: no figure, not « 0 % ». Beside it, the same days of the month before.
- **PS8 — A click opens exactly the payments left**: « Où va l'argent », « Comme Excel », filter « Payé sans document ni raison »; the Excel file has the two columns « Source » and « Raison sans document ».

## 4. What is not a source, and why
- **The signed bon and the bank line**: they prove the payment (MT7), not the debt.
- **A reference typed by hand** (« Référence de la pièce »): nobody can open it.
- **Salaries and taxes**: HYDRA has no payslip and no tax return yet. Add the sheet or the receipt as a paper, or choose the reason.

## 5. Example (the test `theMonthOfTheSpec_hasTheTotalOfPaidThisMonth`)
| Paid | Why | Counts as |
|---|---|---|
| 5 000 to a supplier, 4 000 of it on invoice FA-1 | The rest has nothing | 4 000 document, 1 000 missing |
| 3 000 to ST-1, who has a contract on PRJ-A | His account | 3 000 document |
| 2 000 of day wages | « Salaires de la semaine » | 2 000 reason |
| **10 000 = « Payé ce mois »** | | **70 % with a document**, 1 payment left, 1 000,000 TND |

## 6. Where
Back: `cash/source/` (`PaymentSources`, `PaymentSourceController`), `SiteMoney.sources`, `OperationPreview`; V101 (`payment_reason`, `payment_source`, two columns on `money_flow`). Front: `features/cash/source/`. Test: `PaymentSourceTest`.

## 7. Later, not now
A target (« 90 % ») and an alert under it: after the trial month, with real figures. Payslips and tax returns as sources: with their modules.
