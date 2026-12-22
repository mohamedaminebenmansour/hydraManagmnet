# Spec — « État des comptes » and money alerts (T29, M2)

> Study: `docs/plan-metier/50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` §3.3 and §5. Decision of this build: D159.
> The questions of `51` are open for the owner; every value below is a default that each company changes on the page.

## 1. Purpose
Say in one page if each bank account and each cash box is right, and warn the one person who can repair what is not. The page writes no money.

## 2. Who sees what
| Who | Sees |
|---|---|
| Gérant, `BANK_READ` | All accounts, all alerts |
| `CASH_READ` on chantiers | Their boxes and the alerts of these boxes |
| Must count a box first (D154) | That box without balance, and no alert that would tell it |
| `ORG_SETTINGS` | Also changes the limits and the responsible persons |

## 3. Rules
- **AL1** An alert is **calculated**, never stored: repaired = gone.
- **AL2** One line per account or third party, not per operation: « 4 sans pièce », not four lines.
- **AL3** One responsible person: the one chosen in the settings; else the holder for a box to count or papers to add; else who reconciles the bank; else the gérant.
- **AL4** The home page shows an alert to its responsible person. The gérant also sees the red ones. Five kinds at most, red first.
- **AL5** Each alert has one action, a link to the page where the work is done, with the filter that shows the same operations.
- **AL6** An alert can be postponed (a date, 60 days at most, and a reason). It stays visible on the page. It comes back at the date, **or before if the amount gets worse**.
- **AL7** Difference with the bank = balance in HYDRA on the day of the statement − balance of the statement. It is cut into: not seen at the bank, bank lines to
  explain, and **without explanation**. Only the last part is an alert « Écart de banque ».
- **AL8** Colour always with an icon and a word.

| Code | Alert | Level | Default | Action |
|---|---|---|---|---|
| `GAP` | Difference with the bank without explanation | Red | any amount | Open the detail |
| `NEGATIVE` | Cash box below zero on paper | Red | — | Find the missing entry |
| `LOW` | Account under its minimum | Red | none until the gérant gives a minimum | Open the account |
| `STATEMENT` | Statement too old or never imported | Orange | 15 days | Import |
| `UNSEEN` | Paid in HYDRA, not seen at the bank | Orange | 5 working days (Saturday and Sunday off; public holidays count as working days) | See the operations |
| `NOT_COUNTED` | Box not counted | Orange | the rhythm of the box, else 7 days | Count |
| `NO_PAPER` | Cash operation without paper | Orange | 7 days | See the operations |
| `ADVANCE` | Advance not returned | Orange | 30 days | Open the third party |
| `SUB_ADVANCE` | A subcontractor is paid ahead of his work above the cap of his contract (T24d, ST10); the amount above the cap | Orange | the cap of each contract | Open his account |
| `SITE_CASH` | A chantier paid more than it received (T30, doc 50 A12); the gérant follows it | Orange | 20,000 TND | See the chantier dashboard |
| `CASH_LIMIT` | Cash on one invoice reaches the limit | Warning in the payment form, **before** sending | 5,000 TND | Change the mode |

Already on the home page and not repeated here: late invoices, money on the road, bank lines to explain (T19).

Example: HYDRA says 12,000 on 10/12, the statement 11,500. A cheque of 800 is not seen (−800), a bank line of −300 is not explained. 500 = −800 + 300 + **1,000 without
explanation**: the alert says 1,000.

## 4. Screen
`/tresorerie/etat-comptes`, « Plus » of the place Argent, and the card « À surveiller » of the home page.
1. « À surveiller »: alerts, red first, each with who, since when, its action, « Reporter ». Choice « Pour moi » or « Tout ».
2. « Comptes »: name, balance, last statement or last count, difference, minimum, state. A line opens the detail of the difference. Excel.
3. « Régler les alertes » (`ORG_SETTINGS`): on or off, limit, responsible person, minimum per account.

Click budget: finance, from home to the operations not seen at the bank: 2 clicks. Gérant, set a minimum: 3 clicks.

## 5. API (`tn.hydra.cash.alert`)
| Route | Right | Gives |
|---|---|---|
| `GET /api/cash/insight/accounts`, `/accounts/export` | `CASH_READ` | accounts and alerts; Excel |
| `PUT /api/cash/insight/alerts/snooze` | `CASH_READ`, and to be responsible, gérant or finance | postpone, or resume without date |
| `GET`, `PUT /api/cash/insight/alert-rules` | `ORG_SETTINGS` | limits, persons, minimums |

Tables (V83): `money_alert_setting`, `money_alert_snooze`. No alert table.

## 6. Not in this step
Forecast and the minimum in the future (T31), alerts per chantier (T30), e-mail, public holidays.

## 7. Acceptance (owner, by hand)
1. Give a minimum above the balance of an account: a red alert appears on the page and on the home page. Lower it: gone.
2. Postpone an alert for a week with a reason: it leaves the home page, the page says who and until when.
3. Open the difference of a bank: the parts add up to the total.
4. Choose a person for « Non vu en banque »: only this person gets it on the home page.
