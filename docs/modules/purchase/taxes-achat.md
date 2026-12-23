# Spec — taxes of a purchase, a list the company changes itself (T93)

> Decision **D225** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Owner's words of 23/12/2026: « always make flexible things » (withholding, VAT and similar).
> The rates below are those HYDRA proposes on the first day. **The accountant has not confirmed them** (`52` K-04, K-08). The withholding of suppliers is not here: it waits for the accountant (`52` K-05).

## 1. Purpose
On a supplier invoice the buttons 19, 13 and 7 % were written in the code, and FODEC was hidden inside « Timbre, autres taxes ». A new law, a new tax or a supplier with another rate needed a programmer.
Now the gérant keeps the list, each value has a first day, and Finance ticks what the paper shows.

## 2. Rules
- **PX1 — The list belongs to the company.** A tax has a name, a kind (TVA or other), a value in % or in TND, and « entre dans la base de la TVA » or not. Page « Entreprise → Taux », right `ORG_SETTINGS`.
- **PX2 — A value has a first day and a reason.** The invoice takes the value in force on **its own date**. A wrong value is cancelled, never erased; a tax keeps at least one value.
- **PX3 — Old invoices keep theirs.** An invoice copies the name, the value, the base and the amount. Nothing in the list changes an invoice, and the database refuses a change once the invoice is validated.
- **PX4 — Stopped, not deleted.** From its day, a stopped tax is no longer proposed. It can be proposed again.
- **PX5 — One TVA, typed once.** « TVA, taux normal » follows the general TVA of the company (T85, TX4). The other rates have their own values.
- **PX6 — Proposed, never imposed.** Nothing is ticked alone. One tap adds a tax with its calculated amount. **The paper wins**: a person may write another amount; a difference with the calculation is said, it does not block.
- **PX7 — Order of the calculation.** Taxes that enter the base first (FODEC on HT), then TVA on HT + those taxes, then the others (stamp duty). Rounded at the third decimal, tax by tax.
- **PX8 — Several TVA on one invoice.** The amount HT of the second one is typed; the first one takes the rest. More than the total is refused by the form.
- **PX9 — A tax that is not in the list** is written by hand on the invoice, with its name. It does not enter the list. The same happens to a tax of the list when the date of the invoice moves to a day where it is not in force.
- **PX10 — One total.** TVA and TTC of the invoice are the sums of its taxes, made by the server. HT is needed as soon as there is a tax.

## 3. List of the first day
| Name | Kind | Value | From | In the base of the TVA |
|---|---|---|---|---|
| TVA, taux normal | TVA | the general TVA of the company (19 %) | — | — |
| TVA, taux intermédiaire | TVA | 13 % | 01/01/2018 | — |
| TVA, taux réduit | TVA | 7 % | 01/01/2018 | — |
| Sans TVA (exonéré ou suspendu) | TVA | 0 % | 01/01/2018 | — |
| FODEC | other | 1 % | 01/01/2018 | yes |
| Timbre fiscal | other | 1,000 TND | 01/01/2023 | no |

Sources read on 23/12/2026: code de la TVA, art. 6 (base « tous frais, droits et taxes inclus », TVA excluded); PwC Tax Summaries (19, 13, 7 %, stamp duty of 1 TND since 01/01/2023); gesty.tn (FODEC 1 % of HT, in the base of the TVA, not recovered by the buyer).

## 4. Example (tests `InvoiceTaxTest`, `invoice-taxes.spec.ts`)
HT 1 000,000 → FODEC 10,000 → TVA 19 % on 1 010,000 = 191,900 → stamp 1,000 → **TTC 1 202,900**.

## 5. Data (V114)
`purchase_tax` (the list) · `purchase_tax_value` (value, first day, reason, cancelled) · `facture_tax` (what one invoice carries). Isolation and history on the three. `facture.amount_tva` stays the sum of the TVA, so the comparison with the order (D157), the debt and the cost do not change.

## 6. API and screens
`GET /api/purchase-taxes?on=` (rows in force, for the invoice form: `INVOICE_WRITE`) · `GET /api/purchase-taxes/all`, `POST /`, `POST /{id}/values`, `DELETE /{id}/values/{valueId}`, `POST /{id}/stop`, `POST /{id}/resume` (`ORG_SETTINGS`).
`POST` and `PATCH /api/factures` take `taxes`; the answer carries them. A caller that sends none keeps the old behaviour.
Click budget: HT typed, then one tap per tax. On a phone the same buttons, one field per line.

## 7. Not covered
FODEC in the cost of the chantier (it is probably not recovered: the accountant decides, `52` K-18), taxes per line of the invoice, taxes of an order.
Withholding of suppliers is done since T100 to T102, with the same list: `docs/modules/cash/retenue-a-la-source.md`.
