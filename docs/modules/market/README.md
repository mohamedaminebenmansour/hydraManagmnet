# Marchés clients — start page

**What it does.** One market per chantier with its client (maître d'ouvrage), its prices taken from the active bordereau, its rates
(TVA, retenue de garantie, retenue à la source, retenue de TVA) and its start advance. A décompte takes the quantities of the period from
the signed attachement; the server calculates the cumul, the lines A to J down to the net, and says when a cumul goes past the market
(« avenant à prévoir »). An issued décompte is frozen. The account says what the client owes, what came in and what is left. Decision D167 (T27).

**Pages.** `/marches` (tab « Marchés clients » of « Chantiers »), `/marches/:id` (tabs Compte, Travaux, Décomptes, Encaissements, Essais, À recevoir).
`/arrets` (tab « Arrêts » of « Chantiers », T94) and the tab « Délai et arrêts » of a market.

**Code.**
- Back `backend/src/main/java/tn/hydra/market/`: `Decompte` (the calculation MK1 and the account MK3, pure), `MarketQuery` (list, Excel,
  lines, décomptes, receipts), `MarketService` (market), `DecompteService` (preview, draft, issue), `MarketDetail` (page, Excel of one
  décompte), `WorkDone` (T86: the cumul by price, pure), `MarketChecks` (T40: MK8 against the market, MK9 against the site, pure), `MarketAccess` (rights, header), `MarketController` (`/api/markets`).
- Tables (V91): `mkt_market`, `mkt_decompte`, `mkt_decompte_line`. Trigger `hydra_mkt_guard`: an issued décompte and its lines are frozen;
  the client, the rates and the advance are locked once a décompte is issued.
- (T55, V100, D190) `MarketOpeningService`, `MarketOpeningQuery`: the starting position is `mkt_decompte.opening`, already issued. `hydra_mkt_covered(market, day, known)` says which
  receipts are inside it: use it in every new sum of receipts of a market. Rules: `docs/modules/subcontract/situation-de-depart.md`.
- (T236, V186, D316) « Fin de chantier »: what is missing to be paid to the end. `MarketClosing`. Spec `fin-de-chantier.md`, the file for the client (T239) in `dossier-client.md`.
- (T65, V110, D217) The money still to come (bills, retention, cautions) and its dates: `MarketComing`, rules in the pure `ExpectedMoney`. Spec `argent-attendu.md`. A receipt marked as the retention pays no bill: use `MarketQuery.counts`.
- (T85, V109, D216) The rates of the law change with a date: use `MarketAccess.Header.terms(changes, day)`, never `vatRate` alone. Spec `docs/modules/platform/taux-dates.md`.
- (T88, V107, D213) The life of a bill: `BillLife` (pure: which money pays which bill, the state, the delay), `MarketBills` (reads it), `MarketLifeService` (what a person says). Use `MarketBills` whenever
  « what is left on this bill » or « how long this client takes » is asked; never sum receipts again. Rules CB1–CB11 (CB11: a bill to issue or to hand in waits in « Mes actions », T314): `vie-du-decompte.md`.
- (T96, V119, D229) Proofs before a bill: `BillingProofs` (what is missing), `SignedAttachment` (the paper of the client, the reference), `quality/` (tests asked per article, PV). Spec `preuves-avant-facturation.md` (PF1–PF5).
- (T380) « Papiers du mois » (`/papiers-du-mois`): the drafts of the attachements and of the décompte, with what is missing. Package `draft`, `MarketDraft`. Spec `papiers-du-mois.md`.
- (T412) « Égal ou pas ? » (`/egal`): the chantier, the papers and the money weighed, with the line that makes the difference. `MarketWeigh`, package `draft`. Spec `egal.md`.
- (T401, V234) The rock has its own article and quantity: `place/RockDue` cuts the quantity of the site (`MarketQuery.site`), keeps it once issued, frees it when taken back. Spec `docs/modules/line/prix-du-rocher.md`.
- (T409) One month counted by hand and played, from the photo to the bank: `mois-joue.md`, robot `frontend/e2e/stories/409-the-month.mjs`.
- (T102, V116, D228) `ClientCertificates`: the withholding certificate the client owes for each décompte paid. Shown in « Argent → Retenues à la source ».
- (T114, D240) `PreviewLine.onSite`: the cumul accepted on site at the end of the period, proposed by a button. Rules QT1–QT4: `docs/modules/field/feuille-du-jour.md`.
- (T113, D239) Page « Essais de qualité » (`/essais`, `QUALITY_WRITE`): the same tests as the tab of the market, for who has no access to the market.
- (T91, D218) `Line.provisional`: a price the client has not signed; its `amount` is zero, so it is outside the market. Spec `docs/modules/project/articles-a-la-main.md`.
- (T94, V122, D232) `delay/`: `DelayClock` (pure: end, days left, penalty), `StopRules` (pure: where a stop is), `DelayClocks` (the clock of every market). Ask « when does it end » only there; it is never stored. Spec `delai-et-arrets.md`.
- (T349, V202, D355) One réception provisoire (`mkt_market.provisional_acceptance_on`, FC8), reserves of an order asked in time (RO1), age of a sample (EC9): `fin-de-chantier.md`, `delai-et-arrets.md`, `essais-chantier.md`.
- (T295, V203, D357) Money given back to the client is taken off his last receipts (`MarketBills.afterGivingBack`, view `money_given_back`): `docs/modules/cash/argent-rendu.md`.
- Front `frontend/src/app/features/market/`.
- Rights `MARKET_READ`, `MARKET_WRITE`, `MARKET_ISSUE`.

**Rules not to break.**
- (T120, V132, D249) An issued bill goes back to draft only while the client has nothing in hand: last bill, no step, no money, no certificate. `DecompteService.takeBack` archives it with its figures and a reason, and a draft with the same number and quantities takes its place; `hydra_mkt_guard` refuses the rest.
- Money received is **read** from `cash_movement` (IN, posted, not reversed, same client and chantier). This module never writes money,
  never touches `cash_pot`, and never makes an invoice from a payment (MK7).
- An article is keyed by its identity `project_article` (T87), so a new bordereau version (avenant) keeps its cumul even when its name or number changes.
- Work already billed keeps its article and its price (MK11, T86): use `MarketQuery.Line.parts` (`WorkDone`), never cumul × today's price. `gone` = no longer in the bordereau.
- Rounding: each line to the millime (HALF_UP), then sums. The spec example MK2 is the test (`DecompteTest`, `MarketTest`).
- Same words in the screens (`market-words.ts`) and in Excel (`MarketWords.java`).

- (T286, V195, D344) An issued décompte keeps the entries behind it, `docs/modules/proof/README.md`: `DecompteService.issue` calls `PaperProofs.fix`, `takeBack` frees them.
- The checks are said, never blocking, and never in the Excel sent to the client (MK10). « Nothing entered on site » is never « in order ».
- The site and the market share the same article id: no comparison of words.

**Work in addition (T122, D251, `travaux-en-plus.md`).** Package `market/extra/`, page `/travaux-en-plus`, `/api/extra-works`, tables V134. The site writes, the office prices; `ExtraClaims` gives the priced works to `market/claim`, which asks them once. It writes no money.

**Tests noted on the site (T123, D252, `essais-chantier.md`).** Package `quality/site/`, page `/essais-chantier`, `/api/site-tests`, tables V135. The site notes with a photo, another person accepts, `QualityTests.insert` writes the report of T96.

**Money to claim (T104, D234, `argent-a-reclamer.md`).** Package `market/claim/`, page `/a-reclamer`, `/api/claims`, tables V124. `LateInterest` and `ClaimRules` are pure; `ClaimQuery` finds and lists; `ClaimService` records decisions. It writes no money.
A new kind of claim = one value of `ClaimRules.Kind` (and of the check in the database), one block in `ClaimQuery.found`, one letter model with the same code, its word in `ClaimWords` and `claim-words.ts`.

- « Pour facturer, il manque… » (T35 S1): `InvoiceMentions` says what an invoice would still need, on the client or on the company. It blocks nothing here.

**Read.** `spec.md` (MK1–MK11, example, acceptance), `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 D167, D168.
Open questions: `docs/plan-metier/52` J-01, J-02, J-05, K-02, K-03 (rates of the tax withholdings to confirm by the accountant).

**Next.** Client quantities against subcontractor attachements, T35 (invoices issued), profit per
chantier on the dashboards (T30 waits for this module).
- Works done under a main contractor (T26, D177): **spec only**, `titulaire.md`. Nothing is built; K-15 and K-16 first.

**Margin per price (T39, D310)**: `marge-par-prix.md`, page `/couts/marge`.

**Far above the site (T200, D305).** `BILL_ABOVE_SITE`: a décompte more than 20 % above what the site accepted asks a reason (`BillingProofs.aboveSite`).
