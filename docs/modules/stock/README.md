# Module « Matériel » (`stock`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Articles, stock locations, moves (in, out, transfer), quantities.
Not laid on 31/12 for the accountant (T145): `non-pose.md`. Where the material is and who answers for it (T143 built, rules in `../purchase/receptions.md` RC9 to RC14; T144 « Chez qui ? » built, `entre-ses-mains.md`; T41 « Posé » opened, tolerance per family, and the fuel, `donne-et-pose.md`; T145, T41 are plans): `suivi-materiel.md`, its screens `suivi-ecrans.md`, why `suivi-scenarios.md`.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/stock/` |
| Screens | `frontend/src/app/features/stock/` |
| Pages | `/stock`, `/stock/stocks`, `/stock/mouvements`, `/stock/sorties`, `/stock/articles`, `/stock/articles/reglages`, `/stock/emplacements` |
| API | `/api/stock`, `/api/items`, `/api/item-settings/families` |
| Catalogue (T136) | back `stock/catalogue/`, front `features/stock/catalogue/`: families and characteristics of the company, our code, name written by HYDRA |
| Tables | `stock_item`, `item_alias`, `stock_location`, `stock_move`, `stock_move_document`, `stock_exit`, `stock_exit_line`, `stock_exit_photo`, `item_family`, `item_trait`, `item_code_counter`, `item_old_code` (V145) |
| Permissions | `ITEM_WRITE` (create, correct, import articles), `STOCK_ADMIN` (places, other names), `STOCK_MOVE`, `STOCK_VIEW` |
| Tests | `stock/StockExitTest`, `stock/catalogue/` |

## 3. Rules not to break
- `stock_move` is append-only: a mistake is corrected by a reversal, never by an edit. The move of a delivery goes back only with its delivery (`MoveByHand`, D248).
- What leaves a place waits its turn (`requireNonNegative` locks the place, D349): never add up the stock and write outside it.
- An exit is written by the exit form, with its article and who took it; a move is taken back once (`reverses_id`).
- An article is counted in its own unit everywhere (`ItemUnit`, T297): a move, an order or a delivery in another unit is refused, never converted by guess.
- A delivery needs a stock location on the chantier.

- One material has one article: `identity_key` is unique among active articles. A missing characteristic is « à compléter », never taken as equal (CA1, CA2).
- An article is created and corrected only by `ItemService`; its name and its code are not free text (CA3, CA5). The first families are values of the company, never read from the code after the first opening (CA13).

## 4. Read next, in this order
1. `gasoil-du-depot.md` — the litres of the day sheets: our store, confirmed by the storekeeper, or a station (T444)
1. `sortie.md` — the exit: article, who took it, cause and photo of a loss (T117)
2. `catalogue.md` — families, characteristics, our code, names of the suppliers (T136, D259): C1 built, C2 and C3 not
3. `docs/plan-metier/42-STOCK-REUTILISABLE-ROLES-SIMULATION-PROBABILISTE.md` — later phase, do not build now

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/src/main/java/tn/hydra/stock/ARCHITECTURE.md`

## 5. State and next step
T117 done (complete exits), T136 done (catalogue, step C1). Next: T137 (HYDRA reads the supplier's words and proposes), T139 (import per family, joining two sheets).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `StockService.java` | 584 |
| `StockCatalog.java` (articles, other names, places) | 278 |
| `StockPapers.java` (papers of a move, folders) | 185 |
| `StockAccess.java` (who may see what, shared) | 152 |
| `move-form.component.ts` | 422 |

**« En stock » and « Mouvements » (T209).** `stock/list/StockListQuery`, `GET /api/stock/lists/stock`, `/moves` and their `/export` (STOCK_VIEW): the server filters, pages and writes Excel, on the central store and the stores of the chantiers the person sees. No sum of quantities (metres and pieces do not add up): the page says how many articles and stores. A row opens a panel: receive, take out, move; for a move, its papers and « Annuler ce mouvement » (an opposite move, once). Test `StockListTest`.

**The store of a chantier (T200, D305).** `SitePlaces`: a new chantier has its store « Dépôt <chantier> » from the first day (T341); an older one without a store gets it with its first delivery, its first « Envoyer au chantier » or its first delivery typed from a photo. Nobody is stopped, nobody chooses.
