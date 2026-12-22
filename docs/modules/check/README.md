# Module « Deux preuves » (`check`)

> Start page of the module. S1 to S3 are built: page, four controls, decisions, settings, home line, picture of a closed month.

## 1. What it does
Puts two independent records of the same fact side by side (paid against due, delivery against payments), says the gap, and keeps the decision of the person who settles it.

| | |
|---|---|
| Page | `/deux-preuves` (« Argent », group « Contrôler ») |
| Back | `backend/src/main/java/tn/hydra/check/`: `Check` (a control = one class), `CheckQuery` (filters, pages, Excel), `PaidAboveWorkCheck`, `DoublePaymentCheck`, `DeliveryGroups` (pure), `TwoPersonsCheck`, `AdvanceCapCheck`, `CheckRules` (settings), `CheckDecisions` (« Accepté »), `CheckMonth` (month close, V98) |
| Tables | V95: `check_setting`, `check_decision` (trigger `hydra_check_decision_guard`: never edited, never deleted); V98: `check_month` (same rule), `check_setting.blocks_month` |
| Front | `frontend/src/app/features/check/` |
| Tests | `DeliveryGroupsTest` (no database), `CheckTest`, `CheckMonthTest`, `checks.spec.ts` |

Add a control: one class that implements `Check`, with `@Order`; the page, the counts and Excel follow without any change.

## 2. Read
`docs/modules/check/spec.md` — rules DC1–DC9, first controls, steps S1–S3. Study: `docs/plan-metier/53` §5 and §7. Decision D174.

## 3. Rules not to break
- Calculated at each reading, never stored; only decisions and the picture of a closed month are stored (DC5, DC7).
- « Pas de preuve » is neither zero nor agreement (DC2).
- A side reads the query of the module that owns the figure (DC4). What is already an alert (T29) is not a control (DC6).
- Not the module `controle` (Excel archive): different code, tables and address.

## 4. Next step
The subcontractor's own paper against our account (W-10, first half): one more field on the attachment. Then the controls of T41.
