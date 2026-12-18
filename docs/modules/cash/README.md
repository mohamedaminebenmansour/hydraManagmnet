# Module « Trésorerie » (`cash`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Money of the company: bank accounts and cash boxes, payments, bank statement matching, cash counts, supplier RIB. It also owns the third parties (`party`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/cash/` |
| Screens | `frontend/src/app/features/cash/` |
| Pages | `/tresorerie` |
| API | `/api/bank`, `/api/cash`, `/api/parties`, `/api/party-ribs`, `/api/payables` |
| Tables | `cash_pot`, `cash_movement`, `cash_movement_document`, `bank_import_profile`, `bank_statement`, `bank_line`, `payment_allocation`, `cash_count`, `cash_gap`, `party`, `party_rib` |
| Permissions | `BANK_RECONCILE`, `CASH_DRAFT`, `CASH_GAP_DECIDE`, `CASH_POST`, `CASH_POT_MANAGE`, `CASH_READ`, `CASH_SUBMIT`, `CASH_VOID`, `ORG_SETTINGS`, `PARTY_ADMIN`, `PARTY_MANAGE`, `PERIOD_CLOSE`, `RIB_APPROVE` |
| Tests | `backend/src/test/java/tn/hydra/cash/` |

## 3. Rules not to break
- Nothing posted is edited or deleted: correct with « Contre-passer » (T3).
- A balance is always computed, never stored (DB-06).
- A payment never exceeds what is left on the invoice (T12).
- Copy the layout of `cash/bank/`. Do not add logic to `CashService`: one-line calls only.

## 4. Read next, in this order
1. `docs/modules/tresorerie.md` — the full spec: rules T1–T22, screens, hand test
2. `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 — decisions D137–D148 (wins over `15`, `16`, `31`)

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/cash-immutability.md`
- `backend/docs/CASH_PAYMENT.md`
- `frontend/docs/payment-process-ux.md`

## 5. State and next step
Real project beside Excel for one month (T12, waits for O6). Version 2 ideas: `44`, `45`.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `CashService.java` | 2222 |
| `movement-form.component.ts` | 921 |
| `movement-detail.component.ts` | 703 |
| `PartyService.java` | 476 |
| `pot-detail.component.ts` | 426 |
