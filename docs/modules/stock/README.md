# Module « Matériel » (`stock`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Articles, stock locations, moves (in, out, transfer), quantities.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/stock/` |
| Screens | `frontend/src/app/features/stock/` |
| Pages | `/stock`, `/stock/stocks`, `/stock/mouvements`, `/stock/articles`, `/stock/emplacements` |
| API | `/api/stock` |
| Tables | `stock_item`, `item_alias`, `stock_location`, `stock_move`, `stock_move_document` |
| Permissions | `STOCK_ADMIN`, `STOCK_MOVE`, `STOCK_VIEW` |
| Tests |  |

## 3. Rules not to break
- `stock_move` is append-only: a mistake is corrected by a reversal, never by an edit.
- A delivery needs a stock location on the chantier.

## 4. Read next, in this order
1. `docs/plan-metier/42-STOCK-REUTILISABLE-ROLES-SIMULATION-PROBABILISTE.md` — later phase, do not build now

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/src/main/java/tn/hydra/stock/ARCHITECTURE.md`

## 5. State and next step
Nothing planned before the trial month. Then T24: material given to a subcontractor goes to their account (`docs/plan-metier/49` §2).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `StockService.java` | 1131 |
| `move-form.component.ts` | 721 |
| `stock-moves.component.ts` | 513 |
| `stock-list.component.ts` | 471 |
