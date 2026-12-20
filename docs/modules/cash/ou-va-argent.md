# Spec — « Où va l'argent » (T28, M1)

> Study: `docs/plan-metier/50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` §2 and §9. Decisions: D153 (approved by the owner), D158 (choices of this build).
> The questions of `51` are still open for the owner; every choice below has a default that a company may live with.

## 1. Purpose
Answer « where did the money go? » in one page, from the total down to one payment, without opening an Excel file. For the gérant, finance, and a
project manager for their own chantiers. The page only reads: it writes no money.

## 2. Who sees what
| Who | Sees |
|---|---|
| Gérant, or `BANK_READ` on all the money | Everything, with the law of the money (§3) |
| `CASH_READ` on some chantiers | The lines of these chantiers; no opening or closing amount, the page says « vous voyez une partie » |
| A person who must count a box first (D154) | The tree; no balance, « comptez d'abord » |
| Without `CASH_READ` | Nothing: no menu, no page, 403 |

## 3. Rules
- **MT1 The law**: money at the start + entries − exits = money at the end = accounts + money on the road. The two sides are computed apart (tree from
  `money_flow`, accounts from `cash_pot_leg`). A difference is shown, never hidden.
- **MT2 One source**: the tree, the flat list, the Excel file and the total read the view `money_flow` with the same filter. Never a second SQL.
- **MT3 Three branches**: Entrées, Sorties, Transferts. A transfer is never added to the exits. In the exits, « Dépenses » (real) is apart from « Argent qui
  doit revenir » (advance, loan, caution, retention, partner, associate).
- **MT4 A shared payment is cut**: by the invoices it pays, then by the cost key (chantier, nature). The rest of the rounding goes to the biggest part; the sum stays exact.
- **MT5 A reversal** takes its amount away from the branch of the original movement, at its own date. It never appears as an entry.
- **MT6 Money lost on the road** (transfer received in part) stays « en route » until the gap is decided.
- **MT7 Proven**: seen on a bank statement for a bank account; a signed bon, a document or a site photo for cash. A bank payment with a paper but not seen at the bank is not proven.
- **MT8 To check**: no proof, or a real expense without nature, or money without third party or without chantier.
- **MT9 No invented path**: the path of a payment shows only links that exist (order, invoice, bon, account, bank line). For a cash box the page says that the notes are mixed.

Example: a transfer of 100,000 pays invoice A (60,000, PRJ-A) and invoice B (40,000, PRJ-B). The tree shows 60,000 under PRJ-A and 40,000 under PRJ-B;
« Opérations » counts 1 in each.

## 4. Screen
Page `/tresorerie/ou-va-argent`: « Plus » of the place Argent, a card on « Vue d'ensemble », and « Ctrl K ». A direct tab waits for the owner (`shell.spec.ts` fixes the tabs).
1. Four figures: at the start, entries, exits, at the end (accounts, and on the road).
2. Filters (shared filter bar): dates, kind, chantier, account, « À vérifier ». The address keeps them.
3. Five readings, one click: Chantier, Tiers, Compte, Mois, « Comme Excel ».
4. Tree table: name, amount, share of the level above with a bar, proven %, operations, to check. Keyboard: arrows open and close, Entrée opens a line.
   On a phone: name, amount, to check.
5. A line opens the panel « Suivre ce paiement ».

Click budget: gérant, « how much cement on PRJ-A? »: menu, PRJ-A, Matériaux = 3 clicks once on the page. Finance, the Excel file: 2 clicks.

## 5. API (`tn.hydra.cash.insight`, all `CASH_READ`, all reading)
| Route | Gives |
|---|---|
| `GET /api/cash/insight/summary` | the law, the roots of the tree |
| `GET /api/cash/insight/tree?view=&path=` | one level, 50 rows, then « Voir plus » |
| `GET /api/cash/insight/lines` and `/export` | the lines of a node or of the filter, with totals |
| `GET /api/cash/insight/path/{movementId}` | the steps of one payment |

`view` is a closed list: `PROJECT`, `PARTY`, `ACCOUNT`, `PERIOD`. No column name comes from the browser.

## 6. Not in this step
Weeks (months only), a chart of flows (refused, `50` §2.4), forecast (T31), margin (T27), state of each account and alerts (T29).

## 7. Acceptance (owner, by hand)
1. Open « Argent » › « Où va l'argent »: the four figures fall right, no red message.
2. Open Sorties › Dépenses › a chantier › a nature: the lines add up to the row above.
3. Click « Comme Excel »: the same total. « Exporter Excel »: the same lines.
4. Open a payment: its invoice, its bon, its account, the date at the bank.
5. Sign in as a project manager: only their chantiers, no bank balance.
