# Module « Coûts par lot » (`costs`)

Status: V1.7 merged (PR #96, 18/12/2026, D147). Start page of the module: `docs/modules/cost/README.md`.
Sources: `docs/plan-metier/46` §1–3 and §9 (cost key), `35` §2–4 (ART-01…05), `19` ST-6. This fiche does not repeat them.

## 1. Purpose
Answer one question for each chantier: **what has each lot cost so far, compared with its selling price?** For the gérant,
Direction, the project manager and the treasurer, from the first order to the last payment. It only classifies: no amount,
status or balance changes.

## 2. Today (before HYDRA)
One column « Désignation » in free text. Nobody can add up a lot, office costs are mixed with chantier costs, and a fuel
invoice for three chantiers is charged to the one who typed it.

## 3. Roles and routines
| Role | Daily | Weekly | Monthly |
|------|-------|--------|---------|
| Buyer (ACHAT) | choose the lot on the order: 3 clicks, once | — | — |
| Treasurer (FINANCE) | classify payments without invoice: 2 clicks with « Reprendre » | — | no expense « À imputer » before closing |
| Project manager (CHEF_PROJET, CONDUCTEUR) | — | open « Coûts par lot », look at the red and orange lots | correct wrong keys |
| Gérant, Direction | — | — | compare « Engagé » with « Marché », export to Excel |

## 4. Permissions
| Permission | Libellé FR | Default roles |
|------------|-----------|---------------|
| `COST_READ` | Voir les coûts par lot | OWNER, DIRECTION, FINANCE, CHEF_PROJET, CONDUCTEUR, COMPTABLE_EXT |
| `COST_ASSIGN` | Imputer les dépenses à un lot | OWNER, FINANCE, CHEF_PROJET, CONDUCTEUR, ACHAT |

Both are limited to the chantiers the person sees (`hydra_sees_project`). The « Siège » stays private.

## 5. Records
`cost_key`: one row per share of a document. Document = order, invoice or payment without invoice (exactly one);
chantier; place `LOT` / `SITE` (frais de chantier) / `OUT` (hors bordereau) / `COMPANY` (Siège); lot; article (optional, id of
the article, T87); nature (10 values); percent. RLS, history. Views: `bordereau_article`, `cost_document`, `cost_part`.

## 6. Business rules
- **R1** — Four segments: who bears it, where, what nature, how much (%). The shares make exactly 100 %.
- **R2** — Chosen once: an invoice without its own key follows its order; a corrected order keeps the key of the one it replaces.
- **R3** — A payment linked to invoices follows them and has no key. Only the part without invoice is classified.
- **R4** — Each expense counts once. `Engagé` = confirmed orders + purchases without order (an order invoiced for more than its
  amount counts for what was invoiced). `Réalisé` = validated invoices + payments without invoice. `Payé` = the share of
  `Réalisé` already paid. *Order 15 000, invoice 10 000 HT (11 900 TTC), 5 950 paid → 15 000 / 10 000 / 5 000.*
- **R5** — « Marché » is the **selling price** of the active bordereau, never called a budget: a lot at 90 % of its selling price
  may already lose money. The cost budget comes with the sub-detail (`12`, `40`).
- **R6** — Office costs never ask for a lot. A chantier without an active bordereau asks only for the nature, and a payment
  already has one: a small company has nothing more to type.
- **R7** — Left out: transfers, box refills, cash gaps, cautions, loans, partners' money, reversed payments.
- **R8** — HYDRA proposes the last key used for the same supplier on this chantier. It never applies it alone.
- **R9** — A key may be corrected at any time, even in a closed month: no money moves. Every change is in the history.
- **R10** — Amounts are without VAT. A payment without invoice counts in full: its VAT is not known (said on the page).
- **R11 (D221)** — A subcontractor with a contract on the chantier costs the work of his validated attachements, without VAT, dated at the end of each period; the starting position (T55) is one of them. His payments, and his invoices without
  order nor delivery, are not a cost. A supply or a payment made for him and taken off his account comes off the cost, in « Frais de chantier ». `Payé` = the share of the work that his payments cover. The lot is the one of the
  article chosen on the line of the contract; without it the work is « À imputer », and the expense opens the contract. The key of his payments still serves « Où va l'argent ».

## 7. Controls
| Control | Where | Mode |
|---------|-------|------|
| `COST_TODO` expenses of the month without a key | « Valider le mois » | WARN, with a link |
| Orders without price | « Coûts par lot » | INFO |
| Lot above 85 % / 100 % of the selling price | « Coûts par lot » | orange / red, with icon and words |

## 8. Screens
- **« Coûts par lot »** `/couts`: chantier and nature filters, « à imputer » banner, totals, one row per lot, total, Excel. One
  row per lot, so no pager. With one nature chosen, the « Marché » columns are hidden (the comparison would be false).
- **« Dépenses »** `/couts/depenses`: shared list (filters, pages, totals, Excel). A click opens « Imputer ».
- **« Imputation »** card on the order, the invoice and the payment.

## 9. Excel
Two exports: lots, and expenses with the current filters. No import.

## 10. Links
Reads `purchase_order`, `facture`, `payment_allocation`, `cash_movement`, `bordereau_*`. Writes only `cost_key`.

## 11. Not in V1.7
Key per invoice line; cost budget; spreading « Frais de chantier » on lots (ART-03); stock consumption (an item bought counts
when invoiced, not when it leaves the store); fixed rules and learned suggestions (`46` §2.3, V2); estimate at completion.

## 12. Acceptance (owner, by hand)
Sign out and in first: a session opened before the update does not have the new permissions.
1. Activer un bordereau à plusieurs lots sur un chantier → « Coûts par lot » montre les lots et leur marché.
2. Ouvrir un bon de commande, « Imputer », choisir un lot et « Matériaux ». Le faire valider → il apparaît dans « Engagé ».
3. Saisir sa facture → « Reprise du bon de commande », sans rien choisir. La valider → « Réalisé ».
4. Payer la moitié → « Payé » montre la moitié du réalisé.
5. Payer du gasoil sans facture, « Partager » 50 / 30 / 20 entre deux chantiers et le Siège → chacun reçoit sa part.
6. Saisir une autre facture du même fournisseur → « Reprendre » propose le même lot.
7. Avec un compte de chef de projet : le Siège et les autres chantiers n'apparaissent pas.
