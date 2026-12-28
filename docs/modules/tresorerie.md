# Module « Trésorerie » (`cash`)

Status: V1.0 + V1.1 merged (PR #86), V1.2 merged (PR #87), guards merged (PR #90). V1.3 merged (PR #91). V1.4 cash box (PR #92) and V1.5 supplier RIB (PR #93) merged. V1.6 « Valider le mois »
merged (PR #94). V1.9 « Bon pour paiement »: step 1 coded. All screens tried by hand on 18/12/2026 (§12).
Sources: `docs/plan-metier/15-NOYAU-ARGENT.md` (model), `31` (corrections), `39` (rules R1–R16, A1–A8, §9 research,
D137–D139). This fiche does not repeat them; it says what each step builds.

## 1. Purpose
Keep the company's money like a bank keeps it: every pocket (bank account, office cash box, chantier cash box) has
a statement computed from movements; a movement always goes from one pocket to another; nothing posted is edited
or deleted; closed months cannot change. For the gérant, Direction, the treasurer and cash-box holders, during the
whole life of every chantier. HYDRA is not accounting software (A1): it exports clean data to the accountant.

## 2. Today (before HYDRA)
One Excel workbook with dozens of sheets, balances typed by hand, transfers written on one side only, free-text
names, months never closed (`15` §1, 31 problems P01–P31). Bank statements are retyped or not written at all.

## 3. Roles and routines
| Role | Daily | Weekly | Monthly |
|------|-------|--------|---------|
| Cash-box holder (chef de chantier, pointeur) | write expenses; click « Reçu » when money arrives | — | count the box (V1.4) |
| Treasurer / comptable | post movements; send money to the boxes | import bank statements (V1.2) | close the month with Direction |
| Direction | look at « Réel » and « En transit » | approve large movements | close the month |
| Gérant (owner) | — | read the unexplained list | re-open a month (reason), read the owner-override list |

## 4. Permissions
| Permission | Libellé FR | Default roles |
|------------|-----------|---------------|
| `BANK_READ` (V78) | Bank accounts and central box: balance, statement, movements without a chantier. Without it, a payment form shows only their name | Gérant, direction, finance, comptable externe |
| `CASH_READ`, `CASH_DRAFT`, `CASH_POST`, `CASH_VOID`, `CASH_SUBMIT` | existing | existing |
| `CASH_POT_MANAGE` (new, V1.1) | Gérer les comptes bancaires et les porteurs de caisse | OWNER, DIRECTION |
| `PERIOD_CLOSE` / `PERIOD_REOPEN` | existing (F8) | DIRECTION + OWNER / OWNER |
| `RIB_APPROVE` (new, V1.5) | Valider le RIB d'un tiers proposé par une autre personne | OWNER (the gérant may give it to a role) |
| `CASH_GAP_DECIDE` (new, V1.4) | Décider des écarts de caisse | OWNER (the gérant may give it to a role; never for one's own box) |
| `BANK_RECONCILE` (new, V1.2) | Importer les relevés bancaires et rapprocher les lignes | OWNER, DIRECTION, FINANCE |
| `CASH_READ` / `CASH_DRAFT` / `ORG_SETTINGS` (V1.9) | See the bons / attach the signed paper / choose the payment modes and the look of the bon | existing |

## 5. Records
- **Pocket** (`cash_pot`): type COMPANY (caisse bureau), PROJECT (caisse chantier) or **BANK** (V1.1: bank name,
  short name, 20-digit RIB); optional **holder** (a user). Balance never stored.
- **Movement** (`cash_movement`): IN / OUT / TRANSFER, amount `numeric(18,3)`, date, from / to pocket, project,
  party, expense category (`nature`, existing), **type of money** (`money_kind`, V1.1), number `OP-2026-00001`
  given at posting. Status: DRAFT → POSTED; DRAFT → IN_TRANSIT → POSTED (transfer to a held box); POSTED → VOID
  (open month only). A reversal is a new movement linked by `reverses_id`.

## 6. Business rules
- **T1 (R2) Type of money**: REAL, INTERNAL, LOAN, CAUTION, ADVANCE, RETENTION, PARTNER, ASSOCIATE. A transfer
  between our own pockets is always INTERNAL. Every balance shows: written − non-real = real.
  Example: box receives 5 000 from the bank (INTERNAL) and pays 1 200 of sand (REAL) → written movements 6 200,
  non-real 5 000, real 1 200.
- **T2 (R3) Transit**: money sent to a box whose holder is not the sender leaves the sender at once and reaches the
  box only when the holder clicks « Reçu ». « Reçu en partie » 4 800 of 5 000 → 200 stays « écart de transit ».
- **T3 (R5, A3) Correction**: void only while the month is open; after closing, « Contre-passer » creates the
  mirror movement (same amount, pockets swapped), dated today, linked, with a reason. A movement is reversed once.
- **T4, who is told (T125)**: money received or sent that waits for a second person is in « Mes actions » (`MONEY_CHECK`) of everybody with `CASH_POST` who may read it, except its author; late after 2 days.
- **T4 (BR-X-07) Two people**: above the company's limit (default 1 000 TND) the author cannot post their own
  movement. The gérant can, and it is logged. Approval chains already involve two people.
- **T5 Lock**: a posted or in-transit movement keeps amount, pockets, date, project, party, type and number —
  checked by the service and by the database.
- **T6 (D138) Visa on purchases**: the BC visa threshold is compared with the total of the same supplier and
  chantier over 30 days (3 000 + 3 000 → the second BC needs a visa at 5 000).
- **T7 (R4, D140) The bank is the truth**: a statement (Excel or CSV) is imported with the columns chosen once per
  account. The same file twice is refused; lines already imported (overlap) are skipped by their key; the file's
  running balance must be consistent; the first new line must start at the previous statement's closing balance
  (else refused; the gérant may import it with a reason, logged).
  Example: November ends at 9 737,500; a December file starting at 9 600,000 is refused (« écart de 137,500 »).
- **T8 Matching**: automatic only when sure (same account, same signed amount, ±7 days, one candidate on both
  sides). Otherwise « Rapprocher » with a proposed movement, or « Créer l'opération » for what the bank shows and
  nobody entered (fees). No free-text « explained »: every bank line moves money.
- **T11 (D142, `47`) Guards**: corrections above the limit of T10 are made by the gérant only; « Annuler » is refused on a
  reversed movement, on a reversal, and when the receiving box no longer holds the money; « Annuler l'envoi » cancels
  money still in transit; « Écart de transit » shows what was sent but not received (example: 5 000 sent, 4 800
  received → 200 on both boxes); a month with money in transit does not close, the gérant may force it with a reason.
- **T12 (R7, D143) Invoice → payment**: a validated invoice (supplier, number, TTC required) is paid in one or several
  payments, never more than what is left. Net to pay = TTC − withheld amount; left = net − paid − in approval. A refused
  visa, « Annuler » or « Contre-passer » gives the amount back. Checked when sent and again when validated; two people
  paying at the same moment cannot both pass. A validated invoice is frozen; it is cancelled only without payment. The
  same supplier + number + year is refused. A payment in approval cannot be edited.
  Example: invoice 1 200, 500 paid → left 700; 800 is refused (« Reste à payer : 700,000 TND »).
- **T13 (D143) Paid without an invoice**: allowed for a supplier with a reason; listed in « Sans facture » until « Lier à une
  facture ». Example: advance 600, invoice of 400 linked → 200 still without invoice.
- **T14 (D143) Siège**: one permanent « Siège » per company for rent, salaries, office costs. It never closes and is not
  counted as a chantier. Members: people with `CASH_POST`, kept up to date with their roles.
- **T10 (D141) Rules per company**: the gérant sets, in « Règles de la trésorerie », the amount above which another
  person validates (default 1 000 TND) and the control of « Créer l'opération » above it: *Aucun contrôle* (small
  company, one person), *Vérification après* (default: created, then « Vu » by who closes the month, from « Mes
  actions »; an error is fixed with « Contre-passer »), *Deuxième personne avant* (only proposed; another person
  validates). The gérant is never blocked; above the limit it is logged. Example: limit 1 000, mode « après »,
  the treasurer records 1 200 of bank fees → created at once, Direction sees « Banque à vérifier » and clicks « Vu ».
- **T9 (R16, `39` §9.1-4) À expliquer**: aged 0–30, 31–90, over 90 days; over 90 days goes to « Mes actions » of
  who closes the month. A company month with an unexplained bank line does not close (gérant may force, logged).

### Before the trial month (V1.10, D154)
- **T27 Seen at the bank**: one view, `bank_seen`. An operation of a bank account, dated between the first and the last imported statement and not
  on them, is listed in « Dans HYDRA, pas à la banque » and warned on the month; it never blocks (a cheque may not be cashed yet).
- **T28 One bank line, several payments**: the sum must be exact, to the millime. « Créer l'opération » is refused while operations already entered
  make the amount, unless the person confirms. Example: bank line 1 200; payments 500 and 700 are in HYDRA → « Rapprocher avec ces opérations ».
  Cancelling one of them opens the line again.
- **T29 The month must be over**: before its last day has passed, only the gérant closes it, with a reason.
- **T30 Count first**: when a count is due the holder does not receive the balance, « à remettre », nor the amount in a refusal message. A surprise
  count hides them from the person who counts; the holder sees no change, so the surprise stays one.
- **T31 One form**: Payer, Encaisser and Transférer use `/api/cash/operations` only. It calls `PaymentFacade` and `CashService`; it never writes money itself.
- **T32 Sent once**: each opened form has a key (`cash_operation_key`). The same key again gives the first answer, never a second operation.
- **T33 Give up**: a draft or a refused request becomes VOID by its author or the gérant, never during a visa. « Corriger et renvoyer » does it for the old request in the same transaction.

## 7. Controls

### Cash box (V1.4, D144)
- **T15 (R12) Count**: the holder counts notes and coins (or types the total). Blind: the expected balance is shown after
  saving. Number `PV-2026-0001`. A count never changes; counted wrong = count again. Without a holder, whoever posts the
  money (`CASH_POST`) counts. Example: expected 1 000, counted 940 → gap −60.
- **T16 (§9.1-6) Surprise count**: asked to someone who does not hold the box; it waits in their « Mes actions », the holder
  does not see it. Afterwards the holder signs: « d'accord », or « pas d'accord » with a reason.
- **T17 Fixed float and frequency**: both optional per box. Reminder to the holder when the frequency is passed; after
  twice the frequency the box receives no more money (the gérant may). A month does not close with a box of this kind not
  counted in the month, or with a gap to decide (the gérant may force it, with a reason).
  A box with money changes holder on a count of the same day, signed by the new holder (`19` EX-ST8.1).
- **T18 Gap**: a gap up to the company's tolerance (default 1 TND) becomes a cost at once; above, the gérant decides:
  cost of the company (REAL, nature « Écart de caisse ») · owed by a person (ADVANCE, not a cost) · explained (the missing
  expense is then typed) · opening balance (first count only). Same for a transfer received in part: cost · owed · arrived
  later · given back to the sender. Missing and surplus are totalled apart (ESP-04). A new count replaces an open gap.

### Supplier RIB (V1.5, D145)
- **T19 (R9) Second person**: one person proposes the RIB of a third party (`PARTY_MANAGE`, or `CASH_POST`: the treasurer), another checks it with the third
  party and approves (`RIB_APPROVE`), saying how: phone, bank document, in person. Only the gérant may approve their own
  proposal (recorded `own_approval`). Until then the old RIB stays in use. A RIB is never edited or deleted: a change is a new
  line with a reason. The approver is warned of a wrong key (modulo 97), the same RIB on another third party, or one of
  the company's own accounts.
- **T20 Transfer**: the approval screen and the payment show the RIB to pay. Posting a « Virement » keeps the approved RIB of
  that day on the movement. No approved RIB = warning; a company may choose to refuse (« Règles de la trésorerie »).

### « Valider le mois » (V1.6, D146)
- **T21 One page**: what blocks (transit, gaps, boxes not counted, bank lines), what deserves a look (drafts, suppliers paid
  without invoice, transfers without RIB, invoices not validated, no bank statement, previous month open), then opening · in ·
  out · closing of every box and account. The page and the close read the same list (`MonthChecks`). Only the gérant closes
  against a block, with a reason.
- **T22 Overrides (`39` §9.1-3)**: everything done alone or against a control in the month, read from the append-only log: own
  request or own movement approved, own RIB, own box gap, handover without count, statement forced, month forced or
  re-opened, incompatible roles. Listed, never blocked. Excel pack for the external accountant: controls, balances,
  overrides, movements.

### « Bon pour paiement » and payment modes (V1.9, D150)
- **T23 One bon per payment request**: the number `BP-2026-0001` (one series per company and year) is given when the request is
  sent, whatever the screen (payment form, « Payer » on an invoice, cash voucher accepted from the site). A failed request uses no
  number; a refused or cancelled bon keeps its own and stays in the list. The bon never holds an amount: the payment does (D143 d).
  Transfers between own pockets and bank lines explained without a request have no bon (tab « Payés sans bon »).
- **T24 The PDF**: readable at any time with its state (« À valider », « Payé », « Refusé », « Annulé »). When the money is posted,
  the final page with the visas is filed once in the Finance folder of the project (`06_FIN`). If the file storage is down the
  payment stays valid, and the page is filed the next time someone opens it.
- **T25 The proof**: each payment mode says what closes the bon: signed paper, bank line, document, or nothing. « À compléter »
  lists the paid bons that miss it, and the supplier bons that miss an invoice. The treasurer may attach the proof without being a
  member of the project: the right comes from the payment. A warning, never a block.
- **T26 Payment modes belong to the company**: name, order, hidden or not, expected proof, and the fields to fill (text, number,
  date, list; required or not), plus fields common to every bon and the look of the page (title, footer, A5 or A4, hidden blocks).
  Under each mode a **fixed family** stays (Espèces, Chèque, Virement, Versement, Mandat, Autre): approval rules, RIB control and
  bank matching read the family, so renaming a mode breaks nothing. A mode is hidden, never deleted. Name, proof and values are
  copied on the bon when it is sent: a later change of the settings never rewrites an old bon.

> **Mise à jour 18/12/2026** : bank-matching rules R-1 to R-7 and the one-page « Valider le mois » screen: `44` §6; known holes in V1.0/V1.1 to fix before V1.3: `47`.

| Control | Checks | Mode | Message FR |
|---------|--------|------|-----------|
| `SELF_POST_LIMIT` | author posts own movement above the limit | BLOCK (owner logged) | « Au-delà de X TND, une autre personne doit valider ce mouvement. » The page of the operation says it to the author in place of « Valider » (T126, `LedgerRules.selfPostRefusal`) |
| `PARTNER_TRANSFER_LIMIT` | transfer to the account of a partner or a linked company, above the limit of the company in 30 days and to come (D354, `compte-courant.md` CC7) | BLOCK (gérant sends it) | « Au-delà de X TND en 30 jours vers le compte d'un associé ou d'une société liée, le gérant valide… » |
| `PROJECT_NOT_FOUND`, `POT_NOT_FOUND` | a draft is written, changed, sent and validated with a chantier and a box of the person (D354, `CashAccess.requireUse`, `DraftOfMyChantierTest`) | BLOCK | « Cette caisse n'est pas une des vôtres. » |
| Total of a payment | 30 days around it, and every payment to come (D138, D354, `PayTotal`, `PayTotalAheadTest`) | the circuit of the total | — |
| `PERIOD_CLOSED` | movement in a closed month | BLOCK | « Le mois est clôturé : utilisez « Contre-passer ». » |
| `CASH_LOCKED` | change of a posted movement | BLOCK | « Mouvement validé : il ne se modifie plus. » |
| `FACTURE_OVERPAID` | payment above what is left on the invoice | BLOCK | « Le montant dépasse ce qui reste. Reste à payer : X TND. » |
| `FACTURE_DUPLICATE` | same supplier, number and year | BLOCK (link to the first) | « Cette facture existe déjà : n° … » |
| `FACTURE_HAS_PAYMENT` | cancel an invoice paid or being paid | BLOCK | « Cette facture a un paiement validé ou en cours : contre-passez-le d'abord. » |
| `MOVEMENT_IN_VISA` | edit a payment in approval | BLOCK | « Ce paiement est en cours de validation : faites-le refuser pour pouvoir le corriger. » |
| supplier without invoice | payment to a supplier with no invoice | WARN + list (reason required on screen) | « Fournisseur payé sans facture… » |
| `BOX_NOT_COUNTED` | money sent to a box not counted for twice its frequency; month close | BLOCK (gérant may) | « La caisse « … » n'a pas été comptée depuis trop longtemps… » |
| `GAP_OPEN` | month close with a gap to decide | BLOCK (gérant may, reason) | « … écart(s) de caisse attendent une décision » |
| `HANDOVER_COUNT_REQUIRED` | new holder of a box with money, no count today | BLOCK (gérant may, reason) | « … elle doit être comptée aujourd'hui avant de changer de détenteur. » |
| `COUNT_LOCKED`, `GAP_LOCKED` | change of a count or of a decided gap | BLOCK (database) | « Un comptage ne se modifie pas… » |
| `RIB_REQUIRED` | transfer to a third party without an approved RIB | WARN, or BLOCK if the company chose it | « Ce tiers n'a pas de RIB validé… » |
| `RIB_LOCKED` | change or deletion of a RIB | BLOCK (database) | « Un RIB ne se modifie pas : proposez le nouveau. » |
| `FIELD_REQUIRED`, `FIELD_INVALID` | a field asked by the payment mode is empty or wrong | BLOCK | « Remplissez « N° du chèque ». » |
| `VOUCHER_LOCKED` | change or deletion of a bon | BLOCK (database) | « Un bon pour paiement ne se modifie pas… » |
| `RIB_KEY` | RIB key (modulo 97) | WARN | « La clé du RIB ne correspond pas : vérifiez le numéro. » |

## 8. Screens
- Pockets page: list with Écrit · dont non réel · **Réel** · En transit; « Ajouter un compte bancaire »; holder.
- Movement form: « Type d'argent » (hidden for internal transfers).
- Movement detail: number, « Reçu », « Reçu en partie », « Contre-passer », links between original and reversal.
- « À payer » (V1.3, `/tresorerie/a-payer`, `CASH_SUBMIT`): invoices left to pay, oldest due date first; a click on the
  line opens « Payer », pre-filled (amount left, today, last account used): 3 clicks from the menu. Second tab « Sans facture ».
- Invoice page: net à payer, payé, en validation, reste, list of payments, « Payer ».
- Cash box page (V1.4): last count, « Compter la caisse » (2 clicks from « Mes actions »), « Réapprovisionner » (pre-filled:
  fixed float − balance), « Comptage surprise », « Réglages ».
- « Valider le mois » (V1.6, `/clotures/:month`, `PERIOD_CLOSE` and `CASH_READ`): from « Clôtures », each control links to the page
  that fixes it.
- Third party page (V1.5): RIB card, « Ajouter / Changer le RIB », « Vérifier et décider », old RIBs. Full number for who
  prepares, approves or posts payments; last four digits for the others.
- « Comptages » and « Écarts » (V1.4, `/tresorerie/comptages`, `/tresorerie/ecarts`, `CASH_READ`): filters, total, Excel.
- « Bons pour paiement » (V1.9, `/tresorerie/bons`, `CASH_READ`): tabs « Tous », « À compléter », « Payés sans bon »; filters, total,
  Excel. A click opens the payment. Card « Bon pour paiement » on the payment and on the approval page: state, « Il manque », « Voir
  le bon », « Joindre le bon signé ».
- « Modes de paiement et modèle du bon » (V1.9, `/tresorerie/reglages-paiement`, `ORG_SETTINGS`), with « Voir un exemple ». The usual
  modes are already there: a small company never needs this page.
- « Dans HYDRA, pas à la banque » (V1.10, `/tresorerie/non-vues`, `BANK_RECONCILE`): second tab of « À expliquer »; filters, total, Excel.
- « Mes actions »: « Argent à réceptionner » for the holder (1 click from home, DS-03).

## 9. Excel
Existing export of movements, plus the columns N°, Type d'argent, Reçu. Bank statement import is V1.2.

## 10. Events and links
V1.9: the domain event `CASH_MOVEMENT_POSTED` files the bon after the payment is saved (`VoucherFiling`).
Audit `CASH_MOVEMENT_REVERSED`, `CASH_TRANSIT_CONFIRMED`, `CASH_BANK_POT_CREATED`. Closed months come from F8
(`period_close`, `hydra_month_closed`).

## 11. Steps
| # | Branch | Content | Migration | Tests |
|---|--------|---------|-----------|-------|
| V1.0 + V1.1 | `feature/v1-ledger-core` | T1–T6, bank pockets | V66 | BcCumulThreshold, CashKindAndTransit, CashCorrection, CashSelfPost, BankPot, RibKey |
| V1.2 | `feature/v1-2-bank-import` | T7–T10: import, matching, « à expliquer », close blocked, rules per company | V67, V68 | BankFileReader, BankReconcile, BankControlModes |
| V1.2b | `fix/money-v1-guards` | T11: holes of `47` closed | V69 | MoneyGuards |
| V1.3 | `feature/v1-3-invoice-payment` | T12–T14: invoice → payment, « À payer », « Sans facture », « Siège » | V70 | InvoicePayment |
| V1.4 | `feature/v1-4-cash-count` | T15–T18: blind count, surprise count, gaps decided, handover | V71 | CashCount |
| V1.5 | `feature/v1-5-supplier-rib` | T19–T20: supplier RIB, second person, RIB kept on the transfer | V72 | PartyRib |
| V1.6 | `feature/v1-6-month-review` | T21–T22: « Valider le mois », overrides, Excel pack | — | MonthReview |
| V1.9 (1) | `feature/v1-9-bon-paiement` | T23–T26: bon, PDF, filing, payment modes per company | V77 | Voucher, VoucherPdf |
| V1.10 | `feature/v1-10-before-trial` | T27–T30: gaps of `cash/QUI-FAIT-FOI.md` §4 | V79 | BeforeTrial (whole life of a purchase), BankGroupFinder |
| T21 | `feature/front-v2-money-form` | T31–T33: one form for all money | V80 | OperationTest, operation.spec, forms.spec |

## 12. Acceptance (owner, by hand)
1. Ajouter un compte bancaire « BQ-1 » avec un RIB de 20 chiffres.
2. Envoyer 2 000 TND de BQ-1 vers la caisse d'un chantier qui a un porteur → « En transit ».
3. Le porteur clique « Reçu » → la caisse monte de 2 000 ; « Réel » ne bouge pas.
4. Clôturer le mois dernier → une annulation dans ce mois est refusée ; « Contre-passer » fonctionne.
5. (V1.2) Sur BQ-1, « Importer un relevé » (export Excel ou CSV de la banque), choisir les colonnes une fois →
   lignes rapprochées et « À expliquer ». Importer le mois suivant : un clic, la reprise du solde est vérifiée.
6. (V1.2) Clôturer un mois qui a une ligne « à expliquer » → refusé ; « Créer l'opération » sur la ligne → la
   clôture passe.
7. (V1.3) Saisir une facture de 1 200 (HT + TVA) avec une échéance, la valider, puis « Payer » 500 → après validation dans
   « Mes actions », reste 700. Essayer 800 → refusé.
8. (V1.3) Saisir le même numéro pour le même fournisseur → refusé, avec le lien vers la première facture.
9. (V1.3) Payer un fournisseur sans facture, avec un motif → visible dans « Sans facture » ; saisir la facture, « Lier ».
10. (V1.3) Saisir le loyer du bureau sur « Siège » et le payer ; un chef de chantier ne voit pas cette facture.
11. (V1.4) Le porteur ouvre sa caisse, « Compter la caisse », tape les billets → l'écart s'affiche après l'enregistrement.
12. (V1.4) Le gérant ouvre « Écart de caisse à décider » dans « Mes actions » et choisit « À la charge d'une personne » → le
    solde de la caisse devient le montant compté, « Réel » ne bouge pas.
13. (V1.4) « Comptage surprise » demandé au trésorier : le porteur ne voit rien avant le comptage, puis il le signe.
14. (V1.5) Le trésorier ajoute un RIB sur la fiche d'un fournisseur ; le gérant le trouve dans « Mes actions », dit comment il
    l'a vérifié, valide. Un paiement par virement affiche ce RIB dans l'écran de validation.
15. (V1.6) « Clôtures » → « Vérifier et clôturer » : les points bloquants ont un lien ; les régler, valider le mois, ouvrir l'Excel.
16. (V1.9) Payer en espèces → le numéro BP apparaît ; « Voir le bon » ; valider dans « Mes actions » ; le PDF est dans le dossier
    Finance ; imprimer, faire signer, « Joindre le bon signé » → le bon quitte « À compléter ».
17. (V1.9) Refuser un paiement → son numéro reste dans la liste, « Refusé ».
18. (V1.9) « Modes de paiement et modèle du bon » : ajouter un mode avec une liste obligatoire, changer le titre, « Voir un
    exemple » ; le nouveau mode est proposé au paiement suivant, les anciens bons ne changent pas.
19. (V1.10) Saisir deux paiements de 500 et 700, importer un relevé avec une seule ligne de 1 200 : « Créer l'opération » est remplacé
    par « Rapprocher avec ces opérations ». Cliquer → la facture dit « Vu en banque le … ».
20. (V1.10) Essayer de clôturer le mois en cours → refusé ; le gérant peut forcer avec un motif.
21. (V1.10) Caisse à compter depuis trop longtemps : le porteur lit « Comptez d'abord » à la place du solde ; après le comptage il le voit.
22. (T21) « À payer », cliquer une facture : tout est rempli. « Envoyer … TND » → le paiement attend sa validation.
23. (T21) Saisir le même paiement une deuxième fois → « À vérifier : même bénéficiaire et même montant ».
24. (T21) Refuser un paiement ; son auteur ouvre « Paiement refusé à corriger », lit le motif, corrige, renvoie → l'ancienne demande est annulée. « Abandonner » la retire de l'accueil.

## 13. Open questions (accountant, A7)
Tunisian equivalent of the transit account; the account of « écarts de caisse » (cost or income); whether the self-post limit should be per role.
