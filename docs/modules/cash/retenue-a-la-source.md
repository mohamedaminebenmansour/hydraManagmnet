# Spec — withholding tax on payments, debt to the State, certificates (T100 to T102)

> Decisions **D226** (rules), **D227** (payments and debt), **D228** (certificates), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3.
> Owner's words of 23/12/2026: « make it flexible if something can change », « when more than 1000 TND we need something like this », « code only what you are sure », « make it easy to change ».
> So: the mechanism is in the code, every figure is a setting with a first day. **The accountant has not confirmed the figures** (`52` K-19 to K-24).

## 1. What the law says (read on 23/12/2026)
| Point | Source | In HYDRA |
|---|---|---|
| The payer keeps 1.5 %, 1 % or 0.5 % « according to the tax regime of the **beneficiary** », on amounts of 1 000 TND or more, TVA included | note commune 6/2025 (jibaya.tn, official) | the rule is on the third party; minimum 1 000 |
| 1 %: company taxed at 20 %; 1.5 %: person, or company at 35 or 40 %; 0.5 %: company at 10 %; fees 3 % or 10 %; rent of premises 10 % | finco.tn, aisysnext.tn (guides) | first list, all editable |
| The minimum of 1 000 TND belongs to the withholding, **not to the stamp duty**. The stamp is 1 TND per invoice; since 01/01/2026 supermarkets have 1, 1.5 or 2 TND by amount (loi 2025-17, art. 20) | note commune 11/2026, gesty.tn | any tax may start from an amount and stop below another |
| Certificates are made on TEJ, for all payers since 01/01/2026; penalty 30 %, at least 50 TND | arrêté of 10/05/2024 and guides | HYDRA prepares the list and records the number given by TEJ. It never files anything |
| Monthly return on the 28th of the next month (companies) | guides | the day of « Déclaration mensuelle » in the tax calendar |

## 2. Rules
**Rules of the company (T100)**
- **RS1 — One list.** The withholding rules are lines of « Entreprise → Taux » like the purchase taxes (T93): name, rate, first day, reason; changed, cancelled, stopped the same way (PX1, PX2, PX4).
- **RS2 — From an amount, below an amount.** A value of any tax may have a minimum (included) and a maximum (excluded), on the total TTC. Empty: always.
- **RS3 — The third party carries its rule**: one line of the list, or « sans retenue » with the reason (exempt, attestation), or nothing yet. HYDRA never guesses a tax regime.

**On a payment (T101)**
- **RS4 — The form asks for the amount settled** (what the invoice says). HYDRA shows the tax withheld and the net that leaves the account. The day of the payment decides the value.
- **RS5 — Base.** The amount settled, without the taxes marked « hors retenue » (stamp duty), in proportion when the invoice is paid in parts. Rounded at the third decimal; the last part of an invoice takes the exact rest, so the parts add up to the tax of the invoice.
- **RS6 — Minimum.** With an invoice, the total of the **invoice** is compared with the minimum, so paying in parts changes nothing. Without an invoice, the payment itself.
- **RS7 — The third party is settled for the whole.** Money that left + tax withheld = what is paid on the invoice, and on the account of a subcontractor.
- **RS8 — The chantier costs the gross.** The tax withheld is not a saving, and paying it to the State is not a second cost.
- **RS9 — Proposed, never imposed.** The payer may choose another rule, no withholding, or another amount; a difference with the calculation asks for a reason. An invoice that already has a typed « Retenue » is not withheld twice: HYDRA says it and waits for the choice. A rule chosen for a third party that had none is kept for the next time.
- **RS10 — The debt to the State** is the tax withheld on validated payments, by month of payment, minus what was paid to the State. A cancelled payment leaves the debt alone. Nobody types the debt. A payment to the State is linked to a month (its chantier is « Siège »: the chantier decides who validates, and it carries no cost), for a part of it if it also pays the TVA.

**Certificates (T102)**
- **RS11 — To give.** Per supplier and month: the payments, base, rate, tax; « Attestation faite » records the number and the date. It says « en retard » after the last day of the next month, and « à refaire » when a payment of the certificate is cancelled after: the paper then says too much, until it is cancelled.
- **RS12 — To receive.** Each paid décompte with a withholding waits for the client's certificate: number, date, tax and TVA withheld. A difference with the décompte is said. Without this paper the tax already paid is lost.
- **RS13 — Cancelled, never erased,** with a reason; the payments or the décompte wait again.

## 3. Example (test `WithholdingTest`)
Invoice 1 190,000 + stamp 1,000 = **1 191,000** TTC, supplier at 1 %: base 1 190,000, withheld 11,900, the bank pays **1 179,100**. The invoice is paid, the State is owed 11,900, the chantier costs the whole HT.

## 4. Data (V116)
`purchase_tax` (kind `WITHHOLDING`, `withheld_on`), `purchase_tax_value` (`from_amount`, `below_amount`), `party` (`withholding_tax_id`, `withholding_none`), `payment_withholding`, `withholding_settlement`, `withholding_certificate`; view `payment_withholding_state`; `facture_balance`, `cost_document`, `cost_part` read them. Money that left stays `cash_movement.amount`: balances and bank matching do not change.

## 5. API, screens and rights
| What | Where | Right |
|---|---|---|
| Rules | « Entreprise → Taux », `/api/purchase-taxes` | `ORG_SETTINGS` |
| Rules to choose from | `/api/purchase-taxes/withholdings` | `PARTY_MANAGE` or `ORG_SETTINGS` |
| Rule of a third party | its page, « Rôles et conditions », `/api/parties/{id}/terms` | `PARTY_MANAGE` |
| On a payment | the one money form, `/api/cash/operations` (`withholding`) | `CASH_SUBMIT`, `CASH_DRAFT` |
| On a ticket of the site | « Saisies de terrain », the decision (`field-withholding`): the amount of the ticket is what the third party is settled for, the net leaves the box; « Sans retenue » when the whole amount was given. `cash/PaymentFacade` | `FIELD_CHECK`, `CASH_SUBMIT` |
| « Retenues à la source » | `/tresorerie/retenues`, `/api/withholdings` (and `/payments/{id}`: `CASH_READ`) | read `BANK_READ`; write `BANK_READ` and `CASH_SUBMIT` |
| Certificates to receive | same page, `/api/market-certificates` | `MARKET_READ`; write also `CASH_DRAFT` or `MARKET_WRITE` |

Click budget: 0 more click to pay a supplier whose rule is known; 1 to choose it the first time.

## 6. Not covered
Filing on TEJ or the XML file for it; the file of the certificate (attach it to the operation); fees and rents paid without an invoice are withheld only if the payer chooses the rule.
