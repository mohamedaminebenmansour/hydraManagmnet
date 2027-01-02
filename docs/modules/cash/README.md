# Module « Trésorerie » (`cash`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Money of the company: bank accounts and cash boxes, payments, bank statement matching, cash counts, supplier RIB, « bons pour paiement ». It also owns the third parties (`party`).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/cash/` |
| Screens | `frontend/src/app/features/cash/` |
| Pages | « Argent » opens on « À payer » and has three groups: Chaque jour, Contrôler, Décider (T58, `docs/core/FRONT-V2.md` §3). `/tresorerie/ou-va-argent` (tree, T28), `/tresorerie/etat-comptes` (accounts and alerts, T29), `/tresorerie/prevision` (13-week forecast, T31); `/tresorerie/caisses` is the one page of balances (total, accounts, payments that wait, export of a period; T223), `/tresorerie` and `/tresorerie/finance` open it; `/tableau-de-bord` (company dashboard, T30, 2nd tab of « Accueil »), `/projects/:id/tableau` (chantier dashboard), `/tresorerie/releves` and `/tresorerie/avances` (cash tickets checked together, open advances, T25) |
| API | `/api/chain` (T71), `/api/bank`, `/api/cash` (the form: `/api/cash/operations`; the tree, the accounts, the alerts, the dashboards and the forecast: `/api/cash/insight`), `/api/parties` (address: `/api/parties/{id}/address`; roles and terms: `/api/parties/{id}/terms`), `/api/party-ribs`, `/api/cash/money-requests` (T130), `/api/payables` |
| Tables | `cash_pot`, `cash_movement`, `cash_movement_document`, `bank_import_profile`, `bank_statement`, `bank_line`, `bank_check`, `payment_allocation`, `cash_count`, `cash_gap`, `party`, `party_rib`, `payment_mode_def`, `payment_voucher_setting`, `payment_voucher`, `cash_operation_key`, `cash_forecast_item`, `tax_calendar_item`, `cash_batch`, `cash_batch_line`, `cash_batch_document`, `payment_reason`, `money_request` |
| Permissions | `BANK_READ`, `BANK_RECONCILE`, `CASH_DRAFT`, `CASH_GAP_DECIDE`, `CASH_POST`, `CASH_POT_MANAGE`, `CASH_READ`, `CASH_SUBMIT`, `CASH_VOID`, `ORG_SETTINGS`, `PARTY_ADMIN`, `PARTY_MANAGE`, `PERIOD_CLOSE`, `RIB_APPROVE` |
| Tests | `backend/src/test/java/tn/hydra/cash/` |

## 3. Rules not to break
- Nothing posted is edited or deleted: correct with « Contre-passer » (T3).
- A balance is always computed, never stored (DB-06).
- A payment never exceeds what is left on the invoice (T12).
- A payment request has one numbered bon; the payment mode of the company has a fixed family under it (T23–T26).
- One form writes money: `features/cash/operation/` + `cash/operation/`. Never a second form, never money written in it (T31–T33).
- Every link to the form opens it in a panel above the page (`inPanel`, T71); never write a second panel or a second form.
- The way from the order to the bank has one source, `cash/chain/ChainQuery` (CH4 to CH6): no page builds its own.
- « Where did the money go » has one source: the view `money_flow` (V82, D158). Never a second SQL for a tree, a total or a chart of money.
- A total of balances is shown only when every balance is known (`totalText` in `total-text.ts`, T45): else « … », « Indisponible » or « Comptez d'abord ».
- A dashboard figure is read from the query of the page behind it (`SiteMoney` for « encaissé / payé », `cost_part` for « engagé / coût »). Never « bénéfice » before T27; HT and TTC are never subtracted (TB5).
- A new money alert = one value of `AlertKind` (back), one entry of `ALERTS` in `alert-words.ts` (front) and a new migration that widens the `code` check of `money_alert_setting`. Never a table of alerts (D159).
- The forecast stores only what a person types (`cash_forecast_item`) and the tax calendar; invoices, payments in their circuit and post-dated operations are read again each time (PV10).
- A trial of the forecast (`ForecastTrial`, PV11) calculates and stores nothing. Dragging never writes money; each drag has buttons that do the same.
- Cash tickets are checked by relevé (`cash/batch/`): validated once by a second person, one payment per retained ticket, one refill of the same total; a validated relevé is frozen (CB1–CB12).
- Two payments are the same one by their delivery number, not by their amount; numbers are compared only by `hydra_bl_key` (BL3, BL4); also on cash tickets and bank lines (BL7–BL9).
- What looks like a mistake in a payment (same payment, cheque number used twice, too much cash) is found by `cash/operation/PayChecks` and decided by the company in « Contrôles » (D249). Never a warning written in the preview. Money that comes in has its own (`IN_SAME`), and a credit note not used is said before its supplier is paid (`PAY_CREDIT`, T451).
- What a payment pays is decided in one place, the view `payment_source` (V101, D191); a missing document warns and never blocks; a reason is not a document (PS2, PS5, PS7).
- A payment is not posted more than six months ahead (`movement/MoneyDay`, T297); a draft keeps any date, money received is only warned.
- A payment leaves with its own approval: same amount, person and chantier, once (D351, `movement/ApprovalOfPayment`).
- A draft that pays an invoice stays money out (D350, `AllocationService.refuseIfPaysInvoice`).
- An amount far above what is usual, that becomes usual divided by 1,000, asks « Vouliez-vous dire 20 TND ? » (`cash/UsualAmounts`, T338, `dinars-ou-millimes.md`). It never stops anything.
- A request of money from a chantier (`cash/request/`, T130) moves nothing: the answer is an ordinary transfer (DA2, DA3, `demande-argent.md`).
- Copy the layout of `cash/bank/`. `CashService` is a door: no rule in it, one-line calls to `cash/movement/` only.
- (T100 to T102) A payment may keep a withholding tax: `cash_movement.amount` is the money that left, `payment_withholding` the tax kept. What is left on an invoice comes from `facture_balance`, the cost from `cost_part`. Code `withholding/`, page `/tresorerie/retenues`, spec `retenue-a-la-source.md`.

## 4. Read next, in this order
0. `docs/modules/cash/QUI-FAIT-FOI.md` — one page: which figure is true, what is always true and its test, what is missing
0b. `docs/modules/cash/ou-va-argent.md` — the money tree: rules MT1–MT9
0c. `docs/modules/cash/etat-comptes-alertes.md` — state of the accounts and alerts: rules AL1–AL8
0d. `docs/modules/cash/tableaux-de-bord.md` — company and chantier dashboards, Monday PDF: rules TB1–TB11 (TB10 « On nous doit », TB11 marge HT)
0e. `docs/modules/cash/prevision-13-semaines.md` — 13-week forecast, tax calendar, trial of another date, alerts A1 and A13: rules PV1–PV11
0f. `docs/modules/cash/caisse-chantier.md` — relevés de caisse, refill, open advances: rules CB1–CB12
0k. `docs/modules/cash/compte-courant.md` — paid by a partner or a sister company, a debt and never our cash: rules CC1–CC6
0g. `docs/modules/cash/bon-de-livraison.md` — delivery notes on a payment: rules BL1–BL6
0j. `docs/modules/cash/depart-detenteur.md` — a person who leaves with a box, gap, ticket or advance: rules LV1–LV6
0k. `docs/modules/cash/caisse-vide.md` — a new box is asked what it held, a box without enough money whether an entry is missing: rules CV1–CV5, `cash/count/NewBox`
0h. `docs/modules/cash/avance-avant-paiement.md` — the open advance said before the next payment: rules AP1–AP6
0m. `docs/modules/cash/demander-un-paiement.md` — asking for a payment, « le travail est fait », three circuits by amount: rules DP-A to DP-F
0n. `docs/modules/cash/a-payer.md` — « À payer », the same total on every page, « On nous doit »: rules AP-1 to AP-7
0l. `docs/modules/cash/source-du-paiement.md` — the document behind each payment, or a reason, and the monthly share: rules PS1–PS8
0i. `docs/modules/cash/bon-remplace.md` — a corrected bon names the one it replaces, and « Corriger » a payment or a ticket: rules BR1–BR9
0j. `docs/modules/cash/argent-rendu.md` — money given back by a subcontractor or to a client: rules AR1–AR7, view `money_given_back`
0p. `docs/modules/cash/compte-fournisseur.md` — the account of a supplier, what is left first, his statement beside ours (T451): rules CO1–CO6
0q. `docs/modules/cash/voir-la-preuve.md` — « Voir la preuve » on every line of money (T452): rules VP1–VP5
0r. `docs/modules/cash/avertissements.md` — the warnings of the money form, the one that loses money first (T453): rules AV1–AV5
0m. `docs/modules/cash/chaine.md` — the form in a panel, « Où c'est allé », the chain: rules CH1–CH6
0n. `docs/modules/cash/dossier.md` — « Le dossier », its PDF, « À regarder ce mois » (T159), DO1–DO9, D292
0m2. `docs/modules/cash/compte-bancaire.md` — the account of a transfer is not sure: a second person checks it: rules CB-1 to CB-9 (T461)
0n. `docs/modules/cash/tiers.md` — the list « Tiers », what we owe each one, what a client paid us: rules TI1–TI5
0o. `docs/modules/cash/fournisseur-rapide.md` — a supplier created from an order or an invoice, its roles, its terms, blocked: rules FR1–FR7
1. `docs/modules/tresorerie.md` — the full spec: rules T1–T33, screens, hand test
2. `docs/plan-metier/39-ARGENT-LECONS.md` §9.3 — decisions D137–D164 (wins over `15`, `16`, `31`)

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/cash-immutability.md`
- `backend/docs/CASH_PAYMENT.md`
- `frontend/docs/payment-process-ux.md`

## 5. State and next step
`CashService` is split in small classes in `cash/movement/` (T14): the old class only hands over, no caller changes. `PaymentLifeTest` (T46) holds today's behaviour through the page addresses: it stays unchanged during the split.

Gaps before the trial closed (V1.10, T17). The single money form (T21), the invoice check (T23), the money tree (T28), the accounts with alerts (T29) and the dashboards with the Monday PDF (T30) and the 13-week forecast (T31) are built, then the relevés de caisse and open advances (T25). Next: real project beside Excel for one month (T12, waits for O6). Version 2 ideas: `44`, `45`. Money tree, dashboards and alerts: `50` (D153, T28 to T31).

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `movement-detail.component.ts` | 715 |
| `PartyService.java` | 476 |
| `pot-detail.component.ts` | 426 |

**A second person looks (T350, D361, V209).** A payment made from a bank line, above the limit, has its own mark (table `bank_check`: who made it, who saw it; a validated payment itself never changes): it follows the payment on every line it is matched with, until another person says « vu ». `bank_line.review_needed` is only its shadow, written by `BankReconcileService.keepMark`. Test: `BankMarkTest`.

**Small missing amounts (T350, D361).** A count accepts a small gap without a decision (`cash_gap_tolerance`), up to a total of 30 days for one box or one person (`company_profile.cash_small_gap_total`, 10 TND the first day, « Règles de la trésorerie »). Above, the next one waits like a big one; after a decision the count starts again. Money in excess is never taken off. « Écarts » shows the total per box and person (`cash/count/SmallGaps`, `GET /api/cash/gaps/small`). Test: `SmallGapsTest`.

**A payment that was reversed (T200, D305).** `cash/ledger/ReversedPair`: reversed in the same month and never seen by the bank, it is neither « entrée » nor « sortie », and no bank line is linked to it alone. `ClientDue`: money of a client that is more or less than he owes is said before it is written, never stopped.
