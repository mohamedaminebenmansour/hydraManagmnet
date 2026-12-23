# Module « Marché client » (`market`) — attachements and décomptes to the client, short version (T27, C5)

> Study: `docs/plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md` §2 and §10, `docs/core/FIELD-LESSONS.md` A13, A14, B1.
> Decision of this build: **D167** (`39` §9.3). Written and built on the owner's words of 22/12/2026 (« make the 3 steps automatically and always take the
> recommendation and best solution »): every choice below is the recommended option, written here so the owner can change it.
> Open questions: `52` J-01, J-02, J-05, K-02, K-03 (§12).

## 1. Purpose
The company is paid by its client from décomptes: the quantities measured (attachement) × the prices of the market (bordereau), minus what was already
billed, plus TVA, minus the guarantee, the repayment of the start advance and the taxes the public client keeps. Today it is an Excel file with typed
cumuls and typed totals; corrections are typed into past décomptes (FIELD-LESSONS A14) and invoices were even made backwards from payments (B1).
This module gives **one page per chantier market** that answers « how much has the client still to pay us, and why », every figure coming from a
document that exists: the bordereau (prices), the décomptes (quantities) and the money received (`cash_movement`). Phase: execution.

## 2. Roles and routines
| Role | Monthly | At the end |
|---|---|---|
| Chef de projet / métreur | Types the quantities of the period from the signed attachement, prepares the décompte | Last décompte, réception |
| Gérant | Issues the décompte (it is then frozen), reads « Reste à encaisser » of every market | — |
| Finance | Records the client's transfer in the money form (« Encaisser »): the market reads it | Asks the RS certificates |

Time gained (DS-04): the cumul, the previous décompte, TVA, retentions and net are calculated; only the quantities of the period are typed.

## 3. Permissions
| Permission | Libellé FR | Default roles |
|---|---|---|
| `MARKET_READ` | Voir les marchés clients, leurs décomptes et ce que le client doit | Gérant, Direction, Finance, Comptable externe, Chef de projet, Conducteur |
| `MARKET_WRITE` | Créer un marché client, préparer un décompte | Gérant, Chef de projet, Conducteur |
| `MARKET_ISSUE` | Émettre un décompte (il ne change plus ensuite) | Gérant, Chef de projet |

A role « Chantiers affectés » sees only the markets of its chantiers (`hydra_sees_project`). Another company sees nothing (row security, `org_id` first).

## 4. Records (migration V91)
| Table | Fields | Notes |
|---|---|---|
| `mkt_market` | project (one active market per chantier), client party, reference, signed_on, `vat_rate` 19, `retention_rate` 10, `retention_base` TTC/HT, `rs_rate` 1.5, `vat_withholding_rate` 25, `advance_amount` 0, `advance_recovery_rate` 0, note | Prices are **not** here: they are the lines of the chantier's **active bordereau** (read-only once active) |
| `mkt_decompte` | number (1, 2, 3… per market, given at creation), client_ref (the client's own n°, J-02), period_end, status DRAFT → ISSUED, issued amounts (frozen at issue: works_ht, previous_ht, period_ht, vat, retention, advance_repaid, rs, vat_withheld, net) | One draft at a time; issued = frozen by the database |
| `mkt_decompte_line` | bordereau line, article key (the id of the article since T87), quantity **of the period** (`numeric(18,4)`, may be negative to correct) | The cumul is calculated by article key, so an avenant (new bordereau version) keeps it |

No balance is stored except the figures of an issued décompte, which is a document sent to the client and must never change (A14).

## 5. Business rules and calculations
- **MK1 — The décompte n°k**, calculated in this order, every amount rounded to the millime (half up):

  | Ligne | Calcul |
  |---|---|
  | A Travaux cumulés HT | Σ per article: round(cumul quantity × price of the active bordereau) |
  | B Déjà décompté HT | A of the previous issued décompte (0 for n°1) |
  | C **Travaux de la période HT** | A − B |
  | D TVA | round(C × `vat_rate`) |
  | E TTC de la période | C + D |
  | F Retenue de garantie | round(E × `retention_rate`), or round(C × rate) when `retention_base` = HT (K-03) |
  | G Remboursement de l'avance | min(round(C × `advance_recovery_rate`), advance − already repaid); never below 0 |
  | H Retenue à la source | round(E × `rs_rate`) (K-02, to confirm by the accountant) |
  | I Retenue de TVA | round(D × `vat_withholding_rate`) (public client; 0 otherwise) |
  | J **Net à payer** | E − F − G − H − I |

- **MK2 — The example, to the millime.** Bordereau: « Pose PEHD DN110 » 1 000 ml × 20,000 and « Regard » 10 u × 500,000 (market HT 25 000). Rates: TVA 19 %,
  retention 10 % on TTC, RS 1,5 %, TVA withheld 25 %, advance 2 500 repaid at 10 %. Décompte n°1: 400 ml and 2 u → A = 9 000, C = 9 000, D = 1 710,
  E = 10 710, F = 1 071, G = 900, H = 160,650, I = 427,500, **J = 8 150,850**. Décompte n°2: 600 ml and 8 u → A = 25 000, B = 9 000, C = 16 000, D = 3 040,
  E = 19 040, F = 1 904, G = 1 600, H = 285,600, I = 760, **J = 14 490,400**. Test `MarketTest.theExampleOfTheSpec_toTheMillime`.
- **MK3 — The account (« Compte du marché »)**, calculated: Dû par le client = advance + Σ J of the issued décomptes; Encaissé = money **in** from the client on
  this chantier, posted and not cancelled; **Reste à encaisser** = Dû − Encaissé. Beside it, not subtracted: retention kept by the client (Σ F, receivable
  at the réception) and taxes kept by the client (Σ H + I: tax credits, certificates to ask). Encaissé above Dû = « Reçu en plus » (orange).
- **MK4 — Cumul = previous + period, always calculated** (`49` §1). The screen shows the previous cumul, the new cumul and the amounts before saving.
  A cumul below 0 is refused. A cumul above the market quantity is **said** (« Dépasse le marché de … : avenant à prévoir », `53` W-05), not blocked.
- **MK5 — An issued décompte is frozen** by the database (trigger), with its lines. A mistake is corrected by the next décompte (negative quantity).
  Its date may not be before the previous one. Issuing needs at least one quantity and no error.
- **MK6 — One active market per chantier**, and the chantier needs an active bordereau with priced lines. The rates do not change once a décompte is issued
  (they would change past figures).
- **MK8 — Against the market (T40, `53` W-05).** Per article: client cumul > market quantity → « À vérifier » (avenant à prévoir); > 110 % → « Urgent »
  (avenant à signer avant de continuer). Travaux cumulés HT > market HT → « À vérifier » (avenant à demander), even when each article is within 110 %.
- **MK9 — Against the site (T40, `53` W-04).** Per article: client cumul > quantity accepted on site × 1,05 → « À vérifier ». Accepted = the « Travaux »
  entries accepted in « Saisies de chantier » (view `site_work_done`), nothing pending. 5 % is the default until the owner answers J-05. A chantier with no
  accepted entry is **not compared** and nothing is said article by article; once it has one, an article billed without any entry is **said** (« À savoir »),
  never shown as in order. The site and the market name the same article (T87).
- **MK10 — Said, not blocked.** The checks appear in the preview (articles of the period), on the market page (issued cumuls), as « n points à vérifier » in the
  list, and as one line « Marché client : quantités à vérifier » on the home page of who may write the market (gérant, chef de projet, conducteur). « À savoir »
  is not counted. They disappear when the figures agree (an avenant activated, an entry accepted, a décompte corrected). The Excel of a décompte goes to
  the client: it never shows a check or a site quantity.
- **MK11 — A new bordereau version never changes work already billed (T86).**
  - Each billed quantity keeps the price of the day its décompte was issued. The new price counts for what follows, and it is **said** (« À savoir »).
  - An article already billed that is no longer in the active bordereau (deleted, or renamed) stays in the cumul, last in the list, « Plus dans le bordereau »,
    and it is **said** (« À vérifier »). HYDRA does not guess that two names are one article: a person says it in « Articles à confirmer » (T87, `../project/identite-article.md`).
  - A negative quantity takes back the work at today's price first, then the latest work.
  - A draft is issued at the prices of the day it is issued. A corrected starting position keeps its price; to change it, withdraw the position and type it again.
  - The Excel of an old décompte keeps its names, quantities and prices: one row per price, and the rows add up to line A.
  - Not covered: an avenant that also changes the price of work already billed. Example: 600 at 20 billed, then the price becomes 25 and 100 more: A = 14 500.
- **MK7 — No invoice from a payment** (B1): a décompte comes only from quantities. The invoice issued from a décompte is T35.

## 6. Controls (soft)
| Control | Mode | Message FR |
|---|---|---|
| Client au-delà du chantier (+5 %) | WARN | « « Pose PEHD » : 1 900 ML décomptés au client, 1 700 acceptés sur le chantier. Vérifiez l'attachement ou les saisies de chantier. » |
| Quantité au-delà du marché | WARN | « « Pose PEHD » dépasse le marché de 50 ml (1 050 sur 1 000) : avenant à prévoir. » |
| Cumul négatif | BLOCK | « Le cumul de « Pose PEHD » deviendrait négatif. Corrigez la quantité de la période. » |
| Pas de bordereau actif | BLOCK | « Ce chantier n'a pas de bordereau actif avec des prix. Importez-le dans Chantiers → Bordereau. » |
| Deuxième marché | BLOCK | « Ce chantier a déjà un marché client. » |
| Reçu en plus | WARN (orange) | « Le client a versé 1 200,000 TND de plus que les décomptes émis. » |

## 7. Screens
- **« Marchés clients »** (`/marches`, tab of « Chantiers »; `MARKET_READ`). Table: Chantier, Client, Marché HT, Travaux cumulés HT, Dû par le client,
  Encaissé, Reste à encaisser, État (vert « À jour », bleu « À encaisser », orange « Reçu en plus », gris « Brouillon en cours » marker). Filters chantier,
  client, état; search; total of the filtered rows; « Exporter Excel ». Action « Nouveau marché ».
- **Market page** (`/marches/:id`). Head: chantier, client, « Reste à encaisser » first (DS-06); buttons « Nouveau décompte », « Exporter le décompte ». Tabs:
  1. **Compte** — the lines of MK3 and the memo lines (retention, taxes kept).
  2. **Travaux** — bordereau lines: n°, designation, unit, market quantity, price, cumul, % done, over.
  3. **Décomptes** — n°, n° client, date, période HT, net, state; a draft opens its form (quantities of the period, preview of MK1); « Émettre ».
  4. **Encaissements** — the money received from the client on this chantier.
- **Click budget** (DS-03): monthly décompte = Chantiers → Marchés → market → « Nouveau décompte » → type → « Enregistrer » → « Émettre ».

## 8. Excel out
- « Exporter Excel » on the list: same columns, filtered rows, total line.
- « Exporter le décompte »: one sheet per décompte with the lines (n°, designation, unit, price, previous, period, cumul, amount) and the lines A–J.

## 9. Links to other modules
- Reads `bordereau_version` / `bordereau_line` (prices), `cash_movement` (money in), `party`, `project`. Writes only its own tables; never `cash_pot`.
- History on every table (`hydra_enable_history`), an event line per action (`MARKET_*`).

## 10. Steps
| # | Branch | Content | Migration |
|---|---|---|---|
| T27 | `feature/c5-client-decompte` | This spec: market, décomptes, account, list, Excel | V91 |
| T40 | `feature/t40-client-quantity-controls` | MK8–MK10: client cumul against the market and the site, home line, demo market (D168) | — |
| T86 | `fix/client-bill-articles` | MK11: work already billed keeps its article and its price | — |
| T35 | later | The invoice issued from an issued décompte, El Fatoora | — |
| later | — | Release of the retention at réception; PDF of the décompte in the client's layout; advance repayment threshold of the decree | — |

## 11. Acceptance (by hand, in French)
1. Chantiers → Bordereau : un bordereau actif avec « Pose PEHD DN110 » 1 000 ml × 20 et « Regard » 10 u × 500.
2. Chantiers → Marchés clients → « Nouveau marché » : le chantier, le client, avance 2 500, remboursement 10 %. Montant du marché HT 25 000.
3. « Nouveau décompte » : 400 et 2. L'écran montre cumul, période et net avant d'enregistrer : **8 150,850**. « Émettre ».
4. Deuxième décompte : 600 et 8 → net **14 490,400**. Une quantité qui dépasse le marché est signalée, pas refusée.
5. Argent → Nouvelle opération → Encaisser 10 000 du client sur ce chantier. Le compte dit Dû 25 141,250, Encaissé 10 000, **Reste 15 141,250**.
6. Un décompte émis ne se modifie plus ; « Exporter le décompte » donne les mêmes chiffres.

7. (T40) Un article au-delà de 110 % du marché : « Urgent » sur la page du marché et une ligne sur l'accueil. Acceptez une saisie de travaux plus petite que le
   décompte : « À vérifier » apparaît ; acceptez le reste : il disparaît.

**Market already running before HYDRA** (T55, D190): `docs/modules/subcontract/situation-de-depart.md`.

## 12. Open questions (`52`)
J-01 (attachement signed by whom), J-02 (client's décompte number), J-05 (overrun: avenant, tolerance), K-02 (RS and TVA withheld: rates and base),
K-03 (guarantee on HT or TTC). Advance repayment rule of the decree (start threshold) to confirm with the accountant.
