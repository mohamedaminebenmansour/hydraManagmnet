# Spec — a supplier in a few seconds (T92)

> Decision **D219** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). The owner asked on 23/12/2026 for the best way to add suppliers, and to « always make flexible things ». Each choice is written here so that it can be changed.

## 1. Purpose
A supplier not in the list stopped the order: another page, another person, everything typed lost. Role that gains time: Achats and Finance. Pages: « Nouveau bon de commande », « Nouvelle facture », « Tiers ».

## 2. Rules
- **FR1 — The name is enough.** The last line of the supplier list offers « Nouveau fournisseur : « … » » with the words typed. The new supplier is chosen at once and the form behind keeps everything. The same company is looked for first (CEN-05):
  « Choisir celui-ci » is one click, creating anyway needs a reason, the same tax id is refused.
- **FR2 — Who may.** `PARTY_MANAGE`, as before. `PURCHASE_WRITE` and `INVOICE_WRITE` too: the owner said yes on 23/12/2026. « Les achats peuvent créer un fournisseur » in « Règles de la trésorerie » is **ON at the start** and the gérant can switch it off. They create
  a supplier and add what is missing; they never change a record, block one, or touch a RIB.
- **FR3 — One record, several roles.** Supplier, subcontractor, or both; none = client or other. Lists and choices use the roles. `party.type` stays the main role: it alone decides if a payment without an invoice is a warning.
- **FR4 — « À compléter ».** Tax id, phone, and an approved RIB only when the company refuses transfers without one. A filter and a column of « Tiers ». The invoice asks the tax id written on it: a note, never a refusal. What is written is not overwritten from there.
- **FR5 — Blocked, with a reason.** No new order, and a draft is not confirmed; the reason is shown to the person who orders. An invoice can be entered and the debt paid, with a warning. « Débloquer » undoes it. Everything is in the history.
- **FR6 — Usual terms are proposed.** Days, counted to the end of the month or not: they fill the due date until a person writes another. Usual TVA: first button on the invoice.
- **FR7** — Merging two records keeps every role; the kept record's terms win, a missing one is taken; blocked stays blocked.

## 3. Data (V112)
`party`: `is_supplier`, `is_sub` (trigger `party_roles`: the main role is always one of them), `sells`, `contact_name`, `email`, `payment_days`, `payment_end_of_month`, `usual_tva`, `blocked_at`, `blocked_by`, `blocked_reason`.
`company_profile.buyers_create_party`.

## 4. API (`/api/parties`)
| Address | Right |
|---|---|
| `GET /rights` | signed in: may I create? |
| `POST /`, `GET /duplicates/check`, `POST /{id}/complete` | `PARTY_MANAGE`, or an order/invoice right (FR2) |
| `GET /{id}/terms` | `CASH_READ` |
| `PUT /{id}/terms`, `POST /{id}/block`, `DELETE /{id}/block` | `PARTY_MANAGE` |

## 5. Screen
`shared/party/supplier-pick.component.ts` is the only supplier choice of an order and an invoice. Its panel, `supplier-new.component.ts`, also opens from « Nos fournisseurs » (T437). Click budget: type the name, « Nouveau fournisseur », « Créer et choisir » = 2 clicks. `features/cash/party/party-terms-card.component.ts` on the party.

## 6. Not done
The list of purchase taxes and the withholding (after the scenario faults and the accountant). Prices per supplier exist already (`known-prices`).

## 7. Tests
`cash/QuickSupplierTest` (rights, missing, roles, blocked, two companies), `shared/party/supplier-pick.spec.ts`.
