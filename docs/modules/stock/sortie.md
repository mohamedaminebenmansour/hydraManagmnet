# Spec — Complete stock exit (T117)

> Decision **D245**, `docs/plan-metier/39-ARGENT-LECONS.md` §9.3. Owner's go of 23/12/2026. What is not said on the day of the exit cannot be found again later.

## 1. Purpose
The storekeeper says once, in about 30 seconds, what leaves the store, for which article of the bordereau and who takes it. For a loss: the cause and a photo.
The page of the article then shows its material, used and lost. Click budget (DS-03): 1 to open the form from the home page, 6 for one material.

## 2. Rules
- **SX1 — Two kinds**: for the work, or a loss (broken, stolen, not found). One exit has several materials, each once, 40 at most.
- **SX2 — For which article.** Asked for the work: an article of the active bordereau, or « Tout le chantier » said on purpose. Optional for a loss. A stopped article is refused.
- **SX3 — Who took it.** A subcontractor with a contract on the chantier, or the name of a person. The last names used are proposed. What a subcontractor takes waits on his account (ST14): its project manager decides.
- **SX4 — A loss has a cause and at least one photo** (5 at most). The causes are a list of the company (« Contrôles », `LOSS_CAUSE`). For a theft: the place, or the paper of the declaration.
- **SX5 — The central store** has no chantier: the form asks for which one, among those the person sees.
- **SX6 — Never more than the stock.** The form shows what is left; the server decides, one exit after the other for one store. The same exit sent twice is one (its id comes from the screen).
- **SX7 — Nothing is erased.** « Annuler cette ligne » writes the opposite move with a reason, once only (`stock_move.reverses_id`). The line stays in the list as « Annulée » and leaves the article page and the
  account of the subcontractor. A deduction already written on that account is corrected on the account.
- **SX8 — Quantities only**, never a price, on this page and on the article page. An exit is not an expense: the material was paid by its invoice. Do not add it to the cost, it would count twice.

## 3. Where
| What | Where |
|---|---|
| Back | `stock/StockExitService` (writes, each line through `StockService.postMove`), `StockExitQuery` (form, list, Excel, photo), `StockExitController` `/api/stock/exits` |
| Front | `features/stock/exit/`: `/stock/sorties`, `/stock/sorties/new` (`?depot=&materiel=`). The form of moves keeps entry, transfer and adjustment; its « Sortie » leads here |
| Tables (V129) | `stock_exit`, `stock_exit_line`, `stock_exit_photo`, append-only |
| Rights | read `STOCK_VIEW`, write `STOCK_MOVE`, on the chantiers the person sees |
| Tests | `stock/StockExitTest`, `exit-form.spec.ts` |

## 4. Not done
Without network the form cannot be sent. The old exits have no article: they stay in « Mouvements » and are not in « Sorties ». The value of a loss in TND waits for a price per material.
