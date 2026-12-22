# Spec — « Marché par un titulaire »: the account with the main contractor (T26, C4)

> Lessons: `docs/core/FIELD-LESSONS.md` A13, D2, D3, D4, D7; `docs/plan-metier/53` §1 (R-53-01 to R-53-04), alerts W-01, W-03, W-08, W-18.
> Decision: **D177** (`39` §9.3). Written on the owner's words of 22/12/2026 (« do the 6 next step automatically and always as expert take best
> recommendation »): each choice is the recommended option, written here so the owner can change it. **Not built.** Every figure below is invented.

## 1. Purpose
Sometimes our company (SOC-B) does the works of a market signed by another company (SOC-A, « le titulaire »). SOC-A bills the client, keeps its part, takes off the supplies it sold us and
pays the rest. Today the only account is **his** Excel file. Two versions of it gave opposite balances, closed months had changed, and our share of the guarantee was written nowhere.
This page answers « **how much does the titulaire still owe us, and where does his file disagree with ours** », line by line, each line coming from a document.

## 2. The main choice: a second kind of market, not a new module
`market` (T27) already has the quantities per article, the décomptes frozen once issued, the avenants, the checks against the site (MK8, MK9), the money received, the list and the Excel. The titulaire's
account needs all of it: the works are the same works. So `mkt_market` gets a **kind**: « Direct » (today) or « Par un titulaire ». The party who pays is the titulaire; the end client is only a name.
A separate module would count the same metres twice, and the two counts would differ one day. « The same calculation as the ST account, reversed » (T24) stays true for the **deductions**, not for the works.

## 3. Roles
| Role | Monthly | At the end |
|---|---|---|
| Chef de projet | Types the quantities of the client décompte; says « reçu » or « contesté » on each supply taken off | Réception définitive: the guarantee becomes due |
| Finance | Types the statement of the titulaire, reads the differences, sends them to him | Asks for the balance and the certificates |
| Gérant | Reads « Reste à recevoir » and the disputed amount | Closes the account |

Permissions: those of the market (`MARKET_READ`, `MARKET_WRITE`, `MARKET_ISSUE`). **No new one.** The conditions with a titulaire say our margin: the rates and the gain need `MARKET_WRITE` or `MARKET_ISSUE`.

## 4. Records (first free migration number when S1 is built)
| Table | Fields | Notes |
|---|---|---|
| `mkt_market` (+) | `kind` DIRECT/LEAD, `end_client`, `share_rate` %, `vat_base` AFTER_RETENTION/FULL, `payment_days` | The rates freeze at the first issued décompte (MK6) |
| `mkt_decompte` (+) | `our_share_ht` | Frozen at issue with the others |
| `mkt_deduction` | market, kind SUPPLY / PAID_FOR_US / PENALTY / OTHER, day, words, HT, TVA, document, linked delivery, decision TO_CHECK / ACCEPTED / DISPUTED, reason, by, at | The titulaire takes off; we answer |
| `mkt_statement` | market, number, received on, up to which day, document, his balance | One received file = one version; never edited |
| `mkt_statement_line` | statement, month, kind WORKS / DEDUCTION / PAYMENT / RETENTION, words, amount | His figures, typed or read from his Excel |

## 5. Rules and calculations
- **TL1 — Our sale is calculated, never typed** (R-53-01). From the works of the period C (MK1), each amount rounded to the millime, half up:

  | Line | Calculation | Example |
  |---|---|---|
  | C Works of the period HT, at the client's prices | as MK1 | 100 000,000 |
  | P Our share HT | round(C × share 70 %) | 70 000,000 |
  | F Guarantee kept on our share | round(P × 5 %) | 3 500,000 |
  | D TVA | round((P − F) × 19 %) when `vat_base` = AFTER_RETENTION; round(P × 19 %) when FULL | 12 635,000 |
  | H Tax kept (RS) | round((P − F + D) × 1 %) | 791,350 |
  | **V Due for this décompte** | P − F + D − H | **78 343,650** |

  The bases (TVA after the guarantee, RS on the TTC) are what one real contract did. They are settings of the contract, not a truth: K-15.
- **TL2 — « Selon nous ».** Σ V − deductions **accepted** (TTC) − money received from the titulaire on this chantier = **Reste à recevoir**. Example: pipes 22 000 HT = 26 180,000 TTC and fuel 3 000,000 accepted, 40 000
  received → 78 343,650 − 29 180,000 − 40 000,000 = **9 163,650**.
- **TL3 — A deduction has an answer.** It arrives « À vérifier » and is not subtracted; its amount is shown beside the balance, like a decision on the ST account (ST7). Disputed needs a reason and stays visible until
  settled. The page always gives both ends: « Reste à recevoir 9 163,650, dont 0 contesté ».
- **TL4 — A supply is proved by a delivery.** For a SUPPLY the page proposes the deliveries we received from the titulaire that are not yet used by another deduction. Quantity taken off above quantity received: orange.
  No delivery at all: « Aucun bon de livraison : contestez, ou enregistrez la réception ». This is where the money is: these supplies were about half of the sale in the real case.
- **TL5 — What he pays for us** (`PAID_FOR_US`) reduces his debt **and** is a cost of our chantier. It creates no cash movement: our accounts did not move.
- **TL6 — The guarantee is a receivable from the first décompte** (R-53-03): « Garantie gardée : 3 500,000 HT, due à la réception définitive ». Never mixed with « Reste à recevoir » before that day.
- **TL7 — « Selon lui ».** Each file received is a version. Compared with ours per month and per kind: same / different amount / only his / only ours, with the two proofs. The sum of the differences must give exactly
  « his balance − our balance »; if not, the page says a line is missing instead of a false explanation.
- **TL8 — Closed months** (W-08). Version n + 1 is compared with version n: a line changed, added or removed **in a month already in version n** is listed first. HYDRA does not say who is right.
- **TL9 — The payment.** The titulaire's transfer is entered in the money form (« Encaisser »), read here like MK3. A bank line without a match on either side is the business of the bank matching, not of this page.
- **TL10 — Gain, in HT only** (R-53-04): Σ P − accepted supplies HT − costs of the chantier. Shown with what is not known yet (deliveries without price, open ST balances), never as « bénéfice ».
- **TL11 — One market per chantier** (MK6) stays. A chantier where we are partly direct and partly under a titulaire: two chantiers.

## 6. Margin per price, before a subcontract price is signed (T39, R-53-02)
On the lines of a subcontract, when the chantier has a « Par un titulaire » market: own share = client price × (1 − guarantee) × share; minus the supplies we give for this price (typed, optional); minus the ST price.
Example: client price 30,000 → own share 30 × 0,95 × 0,70 = **19,950**; ST price 21,000 → **−1,050 per ml**, « soit −1 050,000 TND sur 1 000 ml ». Said, not blocked: an owner may lose on one price to win the job.

## 7. Controls and alerts
| Code | Rule | Level |
|---|---|---|
| W-01 | Reste à recevoir above 0, last issued décompte older than `payment_days` (default 45) | À vérifier, finance; urgent after twice this time |
| W-02 | His works of a month ≠ ours | in the comparison (TL7) |
| W-03 | ST price above our own share (§6) | said on the line |
| W-08 | A closed month changed between two versions | home line, finance |
| W-18 | Contract with a guarantee at the client and 0 % typed here | said once, when the market is created |

« Deux preuves » (T38) gets one more control, `LEAD_BALANCE`: our balance against his last statement.

## 8. Screens
- **« Marchés clients »** (list): a column « Payeur »; the filter « Direct / Par un titulaire ». Same totals: a debt is a debt.
- **The market page**, for this kind: head « Reste à recevoir », disputed amount, guarantee. Tabs « Compte » (TL2, two columns *Selon nous* / *Selon lui* once a statement exists), « Travaux », « Décomptes »,
  « Déductions » (accept, dispute, link a delivery), « Encaissements », « Relevés reçus ».
- « Exporter Excel » of the differences: the file to send to the titulaire. It shows our figures and his, never our margin, our costs or our ST prices.
- Click budget: accept a supply with its delivery, 2 clicks.

## 9. Steps
| # | Branch | Content | Depends on |
|---|---|---|---|
| S1 | `feature/lead-market` | Kind, share, calculation TL1, guarantee TL6, account TL2 | — |
| S2 | `feature/lead-deductions` | Deductions, answer, link to deliveries, TL5 | S1 |
| S3 | `feature/lead-statements` | Statements received, differences, closed months, Excel | S2 |
| S4 | `feature/lead-margin` | §6 margin per price (T39), W-01 and W-08, control `LEAD_BALANCE` | S1, T38 S2 |

**Other readers of a market must be changed in S1, not later**: every page outside `market/` that reads `mkt_market` or `mkt_decompte` (dashboards and « On nous doit », margin HT, 13-week forecast, invoices
issued). With the full works HT they would show about 1.4 times our real sale. List them with `docs/core/IMPACT-MAP.md`; each one gets a test with a 70 % share.

Must not change: a « Direct » market gives the same figures to the millime. `MarketTest` and `DecompteTest` stay as they are, and are the proof.

## 10. Acceptance (in French)
1. Nouveau marché, « Par un titulaire » : part 70 %, garantie 5 %, TVA 19 %, RS 1 %. Un décompte de 100 000 HT donne **78 343,650**.
2. Deux déductions (tuyaux 26 180, carburant 3 000) : le reste ne bouge pas tant qu'elles sont « À vérifier ». Les accepter, encaisser 40 000 : **9 163,650**.
3. Saisir son relevé avec un solde de 5 163,650 et une déduction de 4 000 inconnue : une seule différence, « seulement chez lui », 4 000.
4. Saisir un deuxième relevé où un mois ancien a changé : le mois est montré en premier.
5. Un marché direct existant n'a pas changé d'un millime.

## 11. Open questions (`52`)
C-09 (whose share is 70 %), **K-15** (TVA on the share before or after the guarantee; RS rate and base between two companies), **K-16** (do we invoice the titulaire our share, or the net after his supplies?
Proposed: our whole share, and he invoices his supplies: two invoices, no netting in the VAT), **J-12** (who signs the monthly account, and when is a month closed for both?), Q-53-4 (who owns this account; proposed: finance).
**K-15 and K-16 must be answered before S1**: they change every amount.
