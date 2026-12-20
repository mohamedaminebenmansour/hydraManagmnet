# Module « Trésorerie » (`cash`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Money of the company: bank accounts and cash boxes, payments, bank statement matching, cash counts, supplier RIB, « bons pour paiement ». It also owns the third parties (`party`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/cash/` |
| Screens | `frontend/src/app/features/cash/` |
| Pages | `/tresorerie` |
| API | `/api/bank`, `/api/cash` (the form: `/api/cash/operations`), `/api/parties`, `/api/party-ribs`, `/api/payables` |
| Tables | `cash_pot`, `cash_movement`, `cash_movement_document`, `bank_import_profile`, `bank_statement`, `bank_line`, `payment_allocation`, `cash_count`, `cash_gap`, `party`, `party_rib`, `payment_mode_def`, `payment_voucher_setting`, `payment_voucher`, `cash_operation_key` |
| Permissions | `BANK_READ`, `BANK_RECONCILE`, `CASH_DRAFT`, `CASH_GAP_DECIDE`, `CASH_POST`, `CASH_POT_MANAGE`, `CASH_READ`, `CASH_SUBMIT`, `CASH_VOID`, `ORG_SETTINGS`, `PARTY_ADMIN`, `PARTY_MANAGE`, `PERIOD_CLOSE`, `RIB_APPROVE` |
| Tests | `backend/src/test/java/tn/hydra/cash/` |

## 3. Rules not to break
- Nothing posted is edited or deleted: correct with « Contre-passer » (T3).
- A balance is always computed, never stored (DB-06).
- A payment never exceeds what is left on the invoice (T12).
- A payment request has one numbered bon; the payment mode of the company has a fixed family under it (T23–T26).
- One form writes money: `features/cash/operation/` + `cash/operation/`. Never a second form, never money written in it (T31–T33).
- Copy the layout of `cash/bank/`. Do not add logic to `CashService`: one-line calls only.

## 4. Read next, in this order
0. `docs/modules/cash/QUI-FAIT-FOI.md` — one page: which figure is true, what is always true and its test, what is missing
1. `docs/modules/tresorerie.md` — the full spec: rules T1–T33, screens, hand test
2. `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 — decisions D137–D156 (wins over `15`, `16`, `31`)

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/cash-immutability.md`
- `backend/docs/CASH_PAYMENT.md`
- `frontend/docs/payment-process-ux.md`

## 5. State and next step
Gaps before the trial closed (V1.10, T17). The single money form is built (T21). Next: invoice against delivery (T23), real project beside Excel for one month (T12, waits for O6). Version 2 ideas: `44`, `45`. Money tree, dashboards and alerts: `50` (D153, T28 to T31).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `CashService.java` | 2206 |
| `movement-detail.component.ts` | 705 |
| `PartyService.java` | 476 |
| `pot-detail.component.ts` | 426 |
