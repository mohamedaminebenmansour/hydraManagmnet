# 3. Every page: its type, its first value, its components

22/12/2026. **Proposals.** Pages from `frontend/src/app/app.routes.ts` at `68fec68`. Component numbers (§) are those of [1-COMPONENTS.md](1-COMPONENTS.md).

## Five types of page, and no sixth

| Type | For | Made of | Example |
|---|---|---|---|
| **Work** | Process what waits | Lines with their decision (§6), panel (§8) | Accueil, Mes actions |
| **List** | Search, compare, export | Filters (§4), list (§3), panel (§8) | Factures |
| **Record** | Everything about one thing | Title and state, chain (§11), 3 figures, tabs | A site, an invoice |
| **Form** | Give one fact | Panel (§8), fields (§5) | Nouvelle opération |
| **Summary** | Decide | Figures and one chart (§7), short list | Tableau de bord |

SAP separates work lists, search lists, records and overviews in the same way [S2].
**Rule for a new page**: choose the type first. If it fits none, the page is not clear yet.

**Priority**: **A** before the trial · **B** after the trial · **C** when the page is changed for another reason · **✔** nothing to do.

## Home and decisions

| Page | Type | First value seen | Change | |
|---|---|---|---|---|
| Accueil | Work | What I must do, with the amount | Approve in the line; amount on « Paiements à valider »; three figures per role | A |
| Mes actions | Work | The next decision | Content of §6, bulk with limits | A |
| Validation of a step | Record | Who, how much, the proof | Same content, in the panel; keep the address for the e-mails | A |
| Qui bloque quoi | Work | « Personne ne peut agir » | Built in PR #187 | ✔ |
| Tableau de bord | Summary | Money available | « On nous doit » as a figure; fewer columns; warning on the margin | A |
| Processus, builder, start | List, Form | Circuits in use | Three ready circuits; builder for HYDRA's team only | C |

## Chantiers

| Page | Type | First value seen | Change | |
|---|---|---|---|---|
| Chantiers | List | Sites with a problem first | Cards on a phone; 5 filters become state buttons and « Filtres » | B |
| Page of a site | Record | Progress, money, problems | **Opens on folders today.** Open on the site's dashboard; folders become a tab. File of 1,072 lines: split first | A |
| Dashboard of a site | Summary | Work done against money spent | Becomes the first tab of the page above | A |
| Folders, documents, register | List | Last documents | Three old windows become panels | C |
| Bordereau tab | List | Lines over the quantity | 825 lines, five windows: split, then panels | B |
| Saisies de terrain | List | To check, oldest first | Photo in the line; the site manager sees « Mes saisies » | A |
| One entry | Record | The photo | Decision: 8 choice fields today, propose and show 3 | B |
| Signalements | List | Open, oldest first | Creation form: photo, what, where; the rest optional | B |
| Sous-traitants (contracts) | List | Left to pay | ✔ shared pieces | ✔ |
| One contract | Record | Left to pay | 15 buttons: one main per tab; chain; quantities proposed | B |
| Marchés clients, one market | List, Record | Money owed to us, and since when | Age of the debt, next action | B |
| Coûts par lot, dépenses | Summary, List | Lots over the budget | Two bars per lot: spent, done | B |

## Achats and stock

| Page | Type | First value seen | Change | |
|---|---|---|---|---|
| Commandes | List | Late deliveries | Panel instead of a page | B |
| New order | Form | Supplier, then lines | ✔ good; « Refaire cette commande » later | ✔ |
| One order | Record | What is left to receive | Chain | B |
| Réceptions, new reception | List, Form | Expected today | Old table and form: shared pieces; order proposed first | B |
| Rapprochement | List | Differences in TND | ✔ | ✔ |
| Livraisons à valoriser | List | Without a price | ✔ | ✔ |
| Factures, one invoice | List, Record | Left to pay | Panel; chain | B |
| New invoice | Form | Supplier, amount, date | ✔ 12 fields: check which are used after one month | C |
| Matériel (stock home) | Work | Entrée, Sortie, last movements | **Merge** with « Stock par emplacement » | B |
| Mouvements | List | Last movements | Shared list | C |
| New movement | Form | Article, quantity, for whom | 754 lines: replace by three short forms (entry, exit, transfer) | B |
| Articles, Emplacements | List | Search | Panels; search before « Nouveau » | C |

## Argent

| Page | Type | First value seen | Change | |
|---|---|---|---|---|
| À payer | List | Late, in TND | Checkboxes with « Envoyer »; card of four lines on a phone; paper in the panel | A |
| Sans facture | List | Payments without a source | With T57 | A |
| Caisses | List | Each balance, proved or not | Becomes the only page of balances, « Comptes » | B |
| One account | Record | Balance and date of its proof | Money form in the panel; two old tables | B |
| Vue d'ensemble, Espace Finance, État des comptes | Summary | — | **Merge** into « Comptes » and « Tableau de bord »; keep the old addresses as redirects | B |
| Banque, not seen | Work | Left to explain, in TND | « C'est bien ça » in the line | A |
| Bons pour paiement | List | To complete | ✔ | ✔ |
| Relevés, one relevé | List, Record | Tickets to check | ✔ keep; photo beside the line | ✔ |
| Avances | List | Oldest advance not justified | ✔ | ✔ |
| Comptages, écarts | List | Undecided gap | Panels instead of windows | B |
| Nouvelle opération | Form | Who, how much | Panel everywhere; « Où c'est allé » after sending | A |
| One operation | Record | State and proof | 704 lines, three windows: chain first, details after | B |
| Où va l'argent | Summary | The largest exits | ✔ | ✔ |
| Prévision | Summary | Lowest week | ✔ | ✔ |
| Deux preuves | List | Gaps in TND | ✔ explain the name in one sentence | ✔ |
| Clôtures, one month | Work | What prevents closing | Numbers with a link to the lines | C |
| Tiers, one party | List, Record | What we owe | Merge with suppliers and subcontractors search | B |
| Contrôle Excel (11 pages) | — | — | **No design work**: this module must end | — |

## Réglages and account

| Page | Type | First value seen | Change | |
|---|---|---|---|---|
| Entreprise | Form | What is missing to invoice | 741 lines: four short forms | C |
| Utilisateurs | List | Who has access | Old table; panel exists | C |
| Rôles, matrix, one role | List | Four ready packs | Hide the matrix behind « Avancé » | B |
| Réglages de paiement | Form | Limits | Ready values | C |
| Journal, événements | List | Today | Shared list | C |
| Mon compte, login, password pages | Form | — | ✔ | ✔ |

## What it gives

- **11 changes before the trial** (A). They touch the pages used every day; most reuse pieces that exist.
- Argent goes from 17 pages to about 12, by merging, without losing an address.
- The largest old files (`project-detail`, `bordereau-tab`, `projects`, `move-form`, `entreprise`, `movement-detail`) are split only when their turn comes.
