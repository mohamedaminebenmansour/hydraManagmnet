# Ten tasks for each role, counted (T437)

ROAD-15, step 17. A robot plays each task for real, from « Accueil », in an invented company, and counts three things: what is pressed, the pages that open, the words that are typed.
Story: `frontend/e2e/stories/437-ten-tasks.mjs`. It turns red when a task cannot be done, or costs more presses than its budget.

The ten tasks are the ones of `docs/core/ROLES-ROUTINES.md` and of the home page of each role. **Nobody measured real people yet**: the month with real users must say if these are the right ten.

## What was the worst, and what changed
| Task | Before | After | What changed |
|---|---|---|---|
| Accept a ticket of the site (finance) | 6 presses | **2** | The box of the chantier is chosen, and the nature is the one of the last accepted ticket of the same payee. Both can be changed. |
| Put a lot on an expense (finance) | 5 presses | **3** | « Reprendre et enregistrer » takes the lot of the last expense of the same supplier and saves it. |
| A subcontractor gives material back (magasinier) | 6 presses, 3 pages | **4**, 2 pages | « Matériel rendu » on the home page. |
| Receive a truck when several are expected (achats, chef de projet, conducteur) | 4 presses, through the list of orders | **3** | The line of the home page opens « Réceptions », where each delivery expected opens its form already filled. |
| Create a supplier (achats) | no door: an order had to be started | **5** | « Nouveau fournisseur » on « Nos fournisseurs », the same panel as in the order. |

Two faults were found on the way:
- **Finance could not save an invoice with its photo.** The photo went to the folder first, and the ready role Finance does not write in the folders. The invoice is now saved first and its paper joins it, with the right of the invoice. A paper that fails loses nothing that was typed.
- **A problem asked for words when « Rocher » was already pressed.** The answer pressed is now its name. « Autre » still asks for words.

## The count
| Role | Task | Presses | Pages | Words |
|---|---|---|---|---|
| Gérant | Approve a payment | 1 | 0 | 0 |
| Gérant | How much is in the bank | 0 | 0 | 0 |
| Gérant | Read the day of the sites | 1 | 1 | 0 |
| Gérant | Where does the money go | 1 | 1 | 0 |
| Gérant | Who blocks what | 1 | 1 | 0 |
| Gérant | The account of a subcontractor | 3 | 3 | 0 |
| Gérant | What we owe | 1 | 1 | 0 |
| Gérant | Accept the work of the day | 5 | 2 | 0 |
| Gérant | The papers of the month of the subcontractors | 3 | 3 | 0 |
| Gérant | How far is a site | 2 | 2 | 0 |
| Finance | Pay an invoice | 3 | 1 | 0 |
| Finance | Pay a subcontractor without an invoice | 4 | 0 | 4 |
| Finance | Check a ticket of the site | 2 | 1 | 0 |
| Finance | Enter an invoice with its photo | 6 | 1 | 4 |
| Finance | Complete a bon de paiement | 2 | 2 | 0 |
| Finance | Receive money of the client | 4 | 0 | 4 |
| Finance | The lines of an account | 2 | 2 | 0 |
| Finance | Explain the bank | 1 | 1 | 0 |
| Finance | Send money to the box of a site | 5 | 0 | 3 |
| Finance | Put a lot on an expense | 3 | 1 | 0 |
| Chef de projet | Accept the work of the day, several together | 4 | 2 | 0 |
| Chef de projet | Prepare the paper of the month of a subcontractor | 6 | 3 | 0 |
| Chef de projet | Read the account of a subcontractor | 3 | 3 | 0 |
| Chef de projet | Order material | 5 | 2 | 5 |
| Chef de projet | Read the day of the sites | 2 | 2 | 0 |
| Chef de projet | How far is the site | 2 | 2 | 0 |
| Chef de projet | Receive a delivery | 3 | 3 | 1 |
| Chef de projet | Complete a bon de paiement | 3 | 2 | 0 |
| Chef de projet | The bills of the client | 1 | 1 | 0 |
| Chef de projet | Answer what the site needs | 3 | 2 | 0 |
| Conducteur | The sheet of the day | 2 | 1 | 0 |
| Conducteur | How far the team is | 4 | 1 | 0 |
| Conducteur | I need… | 4 | 1 | 3 |
| Conducteur | A problem | 3 | 2 | 0 |
| Conducteur | The site stops: rain | 3 | 1 | 0 |
| Conducteur | Check the work that was sent | 5 | 2 | 0 |
| Conducteur | Receive a delivery | 3 | 3 | 1 |
| Conducteur | A ticket paid in cash | 3 | 2 | 1 |
| Conducteur | A machine is down | 3 | 1 | 3 |
| Conducteur | Read the day | 1 | 1 | 0 |
| Magasinier | Receive a truck | 3 | 2 | 1 |
| Magasinier | Give material to our team | 4 | 1 | 3 |
| Magasinier | Give material to a subcontractor | 5 | 1 | 2 |
| Magasinier | Something is broken | 6 | 1 | 2 |
| Magasinier | A subcontractor gives back | 4 | 2 | 1 |
| Magasinier | Open a move from one store to another | 3 | 3 | 0 |
| Magasinier | How much is left | 2 | 2 | 0 |
| Magasinier | I need… | 4 | 1 | 3 |
| Magasinier | What a subcontractor holds | 3 | 2 | 0 |
| Magasinier | What moved | 3 | 2 | 0 |
| Achats | Order from a need of the site | 6 | 3 | 1 |
| Achats | Order | 5 | 2 | 5 |
| Achats | Orders not delivered | 1 | 1 | 0 |
| Achats | Enter an invoice with its photo | 6 | 2 | 4 |
| Achats | Receive a truck | 3 | 3 | 1 |
| Achats | A new supplier | 5 | 2 | 3 |
| Achats | Open the page of a price offer | 4 | 3 | 0 |
| Achats | Compare the prices | 3 | 2 | 0 |
| Achats | Is the invoice the delivery? | 3 | 2 | 0 |
| Achats | The invoices still in draft | 2 | 2 | 0 |

## Not played
- The phone app: its tasks are counted in `hydra_v0/docs/DESIGN.md` and played by `hydra_v0/testing/live/play.dart`.
- « Open a move » and « Open the page of a price offer » stop when the form is open.
- « The sheet of the day » is saved empty here: the invented company has no workers.

## Next candidates, not changed
- Order (5 presses, 5 words) and invoice (6 presses, 4 words): most of it is the paper to copy.
- A payment without invoice to a subcontractor asks for the chantier even when he has one contract only.
