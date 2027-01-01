# Spec — « Tableau de bord » of the company, of a chantier, and the Monday summary (T30, M3)

> Study: `docs/plan-metier/50-VOIR-L-ARGENT-ARBRE-TABLEAUX-ALERTES.md` §3.1, §3.2, §5 (A12), §7. Decision of this build: D161.
> Written and built on the owner's words of 20/12/2026 (« make the steps automatically and always take the best recommendation »):
> every choice below is the recommended option, written here so the owner can change it. The questions stay open in `52` (N-01, N-04, N-05).

## 1. Purpose
In five minutes a day, the gérant must know: how much money there is, what waits for his decision, what must be paid, which chantier lives on the
company's money. A chef de projet must know the same for his chantier. Nothing here writes money: every figure is a **reading** of what exists
(`money_flow`, `cost_part`, `cash_pot_leg`, the invoices, « Mes actions »), so the dashboard never says something else than the page behind it.

## 2. Who sees what
| Who | Sees |
|---|---|
| `BANK_READ` and `CASH_READ` (gérant, finance) | The company dashboard (tab « Tableau de bord » of « Accueil ») and its PDF |
| `PROJECT_READ` on a chantier | The chantier dashboard; each figure only with its own right, else absent (never 0) |
| … with `COST_READ` | Engagé and Coût |
| … with `CASH_READ` on the chantier (`hydra_sees_money`) | Encaissé, Payé, Avancé, Encaissé − payé, the months |
| Another company | Nothing (row security, and every query starts with `org_id`) |

A finance person who sees only some chantiers reads the company figures **of those chantiers**, and the page says « Une partie de l'argent seulement ».

## 3. Rules
- **TB1 — Six figures at most**, each with its date and one click to its lines. No pie, no gauge (doc 50 §3).
- **TB2 — A sentence before the figures**, built by fixed rules (D160), never by a model. It says only facts shown below it.
- **TB3 — Compare with the month before, on the same days.** On the 20th, « this month » is the 1st to the 20th and is compared with the 1st to the 20th of
  the month before (capped at its last day). A part of a month next to a whole month would always look smaller.
- **TB4 — Encaissé** = entries of the chantier whose kind is `REAL` (money that stays: the client, a sale). **Payé** = exits of kind `REAL` (expenses).
  **Avancé** = exits − entries of the money that must come back (every kind other than `REAL` and `INTERNAL`: advance, loan, caution…, the « BACK » group of
  `money_flow`). Transfers and internal money are none of the three. For one chantier, a subcontractor who has a contract there counts for the figure of his
  contract, because his works repay his advance (AV8 of `../subcontract/avance-reprise.md`, T365).
  Reversed operations cancel themselves (the view gives them with the opposite sign).
- **TB5 — Encaissé − payé, never « bénéfice ».** Engagé and Coût are **HT**, Encaissé and Payé are **TTC**: the page never subtracts one from the other and says it.
  The margin compares HT with HT only (TB11).
- **TB6 — Argent disponible** = banks + boxes + money on the road, from `cash_pot_leg` and `money_road`. Its date is the **oldest** last statement of a bank:
  « relevé le plus ancien : BQ-2, il y a 19 jours ». A box that must be counted first (D154) makes the total absent for that person.
- **TB7 — Decisions**: what waits for **this** person in « Mes actions » among payments, money received or sent to validate, orders, bank lines, RIB and cash gaps; five at most, the largest amount first.
- **TB8 — A12 « Chantier : payé plus qu'encaissé »**: Payé − Encaissé of a chantier above the limit of the company (default 20,000 TND, a setting of
  « Régler les alertes »). Orange. The gérant is responsible unless the company chose a person. It is one more value of `AlertKind` (`SITE_CASH`), so it
  is calculated, postponed and set like every money alert (AL1–AL8).
- **TB9 — The Monday summary** is one A4 page, same layout every week: sentence, money, this month, to pay, alerts, chantiers, three decisions. It is made
  on demand by the server (OpenPDF, like the bon de paiement), with the same queries as the page. Sending it by e-mail waits for `52` N-05.

- **TB10 — On nous doit (T43, D169)** = Σ of « Reste à encaisser » of the client markets where it is positive (`MarketPosition`, the figures of « Marchés
  clients »). A client who paid in advance does not hide what another one owes. Needs `MARKET_READ`. No client market: « pas encore suivi », never 0.
- **TB11 — Marge HT (T43, D169)** = works HT of the issued décomptes − costs HT **dated up to the end of the last issued décompte**. Later costs are works not
  billed yet: written beside, never subtracted. The percentage is of the works billed. Needs `MARKET_READ` and `COST_READ` on the chantier; « Pas encore » before
  the first issued décompte. It counts only the costs entered in HYDRA (validated invoices, direct expenses): a delivery without invoice, or salaries not
  entered, make it look better than it is. The page says so; it never says « bénéfice ».
- **TB11 with a starting position (T55, D190)**: works and costs are both counted **from the day after it**, and the page says « Du … au … ». No margin before the first
  décompte issued in HYDRA: the costs before the day are not known.
- **TB13 — À la fin, prévision (T244, D321)** = works of the market − costs so far × works of the market ÷ works billed, the same days as TB11 and, after a starting position, only the works since it. It is
  a rule of three: « si le reste coûte comme le début ». Always called « prévision », with its two sides and the part of the works it is calculated on. Silent under 10 % billed, at 100 %, without a cost or
  without the amount of the market. A forecast under zero is one more sentence for the gérante: « À ce rythme, PRJ-B finira en perte ». Rights of the margin (`MARKET_READ` + `COST_READ`).
  Not in it: extra works not yet in the market, prices going up, a hard part still to come. Tests: `ForecastAtEndTest`.
  « Coût à la fin, en quatre parts » (T413, `../cost/cout-a-la-fin.md`) stands beside it: the two are never mixed.
- **TB12 — Paid with a document (T57, D191)**: one line under the figures, « Argent payé avec un document ce mois : 70 % (64 % le mois d'avant). 3 paiements n'ont ni document ni raison », and the same share under « Payé ce mois » in the Monday PDF.
  Read from `SiteMoney.sources`, the same lines as « Payé ce mois » (PS7 of `source-du-paiement.md`). A line, not a seventh figure.
- **TB1, exception (T43)**: the chantier page has a second block of three figures, « Avec le client », only when the chantier has a client market.

Example (TB11, `DashboardTest.theClientOwes_andTheMargin_onTheSameDays`). Décompte n°1 to 12/12: 9 000 HT, net 8 150,850, nothing received. Costs 3 500 on 12/12, 700
on 13/12. Marge au 12/12 = 9 000 − 3 500 = **+5 500 HT, 61 %**; « coûts depuis » 700; reste à encaisser 8 150,850.

Example (TB3, TB4). On 20/12 a chantier received 100,000 (client) and 5,000 (an advance given back), paid 80,000 of expenses and gave a 12,000 advance to a
subcontractor. Encaissé 100,000; Payé 80,000; Encaissé − payé +20,000; Avancé 12,000 − 5,000 = 7,000. From 1 to 20 November it had received 60,000: « +40,000 par rapport
au 1–20 novembre ».

## 4. Screens

### 4.1 « Tableau de bord » (`/tableau-de-bord`, tab 2 of « Accueil », `BANK_READ`)
1. The sentence (TB2), and « Récap du lundi (PDF) ».
2. Five figures: **Argent disponible** (date of the oldest statement; vs the end of last month), **Encaissé ce mois**, **Payé ce mois** (vs the same days last month),
   **À payer sous 7 jours** (late included, how many late), **À surveiller** (red and orange alerts). « On nous doit » is the line under them (TB10), and one sentence.
   T31 adds « Point bas sur 13 semaines » as the sixth.
3. « Ce qui demande votre décision »: five lines at most (TB7), each opens the action.
4. « Chantiers »: one line per chantier in progress: Marché, Engagé HT, Coût HT, Encaissé TTC, Payé TTC, Encaissé − payé, Marge HT (TB11), State (A12). Worst first. Search, filter
   by state, total of the filtered lines, « Exporter Excel ». A line opens the chantier dashboard.

On a phone (390 px): sentence, figures two by two, decisions, chantiers as cards.

### 4.2 Chantier dashboard (first tab of `/projects/:id`; T72 adds progress and problems: `docs/modules/project/page-du-chantier.md`)
1. Name, client, the sentence (« Encaissé − payé : −12 000 TND : le chantier vit de l'argent de la société »).
2. Six figures: Marché (amount typed on the chantier, else the total HT of its client contract, T125; « à remplir » with a link when empty), Engagé HT (% of the market), Coût HT, Encaissé, Payé, Encaissé − payé.
   Avancé is written under Payé when not zero. Each one opens its lines: « Coûts » or « Où va l'argent » filtered on the chantier.
3. « Mois par mois »: the last six months, Encaissé, Payé, the month, the running total since the start.
   « Avec le client » (T43): Travaux décomptés HT, Reste à encaisser (both open the market), Marge HT.
4. A note: what the margin does not know; HT and TTC are not subtracted.

Click budget (DS-03): gérant, home → dashboard: 1 click; → one chantier: 2 clicks; → its expenses: 3. Chef de projet: Chantiers → chantier → Tableau de bord: 2 clicks.

## 5. API (`tn.hydra.cash.dashboard`, all `GET`, all read)
| Route | Right | Gives |
|---|---|---|
| `/api/cash/insight/dashboard` | `BANK_READ` and `CASH_READ` | sentence, figures, decisions, chantiers |
| `/api/cash/insight/dashboard/sites/export` | same | the chantiers as Excel |
| `/api/cash/insight/dashboard/monday.pdf` | same | the Monday summary |
| `/api/cash/insight/dashboard/projects/{id}` | `PROJECT_READ`, and the chantier visible | the chantier dashboard; figures by right |

Migration V85: the `code` check of `money_alert_setting` accepts `SITE_CASH`. No new table.

## 6. Tests
`DashboardTest` (through the real server): the example of §3 to the millime; HT/TTC never subtracted; month compared on the same days; decisions sorted by amount
and limited to five; A12 appears above the limit, goes when the chantier receives money, follows the setting; a chef de projet sees his chantier without the money
figures he may not read, gets 403 on the company dashboard and 404 on another chantier; another company sees nothing; the PDF is a PDF of one page.
Front: `dashboard.spec.ts` (words, comparisons, links exist in the routes, A12 words).

## 7. Not in this step
The forecast (T31), Arabic. Sending the PDF by e-mail is built since: T61, `docs/modules/platform/mail-du-matin.md` §4.

## 8. Acceptance (owner, by hand, with the demo money `HYDRA_DEMO_MONEY=true`)
1. Accueil → « Tableau de bord »: the sentence matches the figures; « Argent disponible » equals banks + boxes + on the road of « État des comptes ».
2. Click « Payé ce mois »: « Où va l'argent » opens on the same dates, branch « Sorties »; its « Dépenses » line gives the same total.
3. Click a chantier: its Encaissé and Payé equal « Où va l'argent » filtered on it; Engagé and Coût equal « Coûts ».
4. In « Régler les alertes », lower « Chantier : payé plus qu'encaissé » under a chantier's gap: the alert appears; raise it: gone.
5. « Récap du lundi (PDF) »: one page, readable on a phone, same numbers as the page.
6. (T43) A chantier with a client market: « Reste à encaisser » equals « Marchés clients »; the margin equals the works billed − the costs up to the day it names.
