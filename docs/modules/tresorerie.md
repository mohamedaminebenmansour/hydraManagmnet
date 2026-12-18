# Module « Trésorerie » (`cash`)

Status: V1.0 + V1.1 merged (PR #86), V1.2 merged (PR #87, 18/12/2026). Next: V1.3 invoice → payment.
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
| `CASH_READ`, `CASH_DRAFT`, `CASH_POST`, `CASH_VOID`, `CASH_SUBMIT` | existing | existing |
| `CASH_POT_MANAGE` (new, V1.1) | Gérer les comptes bancaires et les porteurs de caisse | OWNER, DIRECTION |
| `PERIOD_CLOSE` / `PERIOD_REOPEN` | existing (F8) | DIRECTION + OWNER / OWNER |
| `BANK_RECONCILE` (new, V1.2) | Importer les relevés bancaires et rapprocher les lignes | OWNER, DIRECTION, FINANCE |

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
- **T10 (D141) Rules per company**: the gérant sets, in « Règles de la trésorerie », the amount above which another
  person validates (default 1 000 TND) and the control of « Créer l'opération » above it: *Aucun contrôle* (small
  company, one person), *Vérification après* (default: created, then « Vu » by who closes the month, from « Mes
  actions »; an error is fixed with « Contre-passer »), *Deuxième personne avant* (only proposed; another person
  validates). The gérant is never blocked; above the limit it is logged. Example: limit 1 000, mode « après »,
  the treasurer records 1 200 of bank fees → created at once, Direction sees « Banque à vérifier » and clicks « Vu ».
- **T9 (R16, `39` §9.1-4) À expliquer**: aged 0–30, 31–90, over 90 days; over 90 days goes to « Mes actions » of
  who closes the month. A company month with an unexplained bank line does not close (gérant may force, logged).

## 7. Controls

> **Mise à jour 18/12/2026** : bank-matching rules R-1 to R-7 and the one-page « Valider le mois » screen: `44` §6; known holes in V1.0/V1.1 to fix before V1.3: `47`.

| Control | Checks | Mode | Message FR |
|---------|--------|------|-----------|
| `SELF_POST_LIMIT` | author posts own movement above the limit | BLOCK (owner logged) | « Au-delà de X TND, une autre personne doit valider ce mouvement. » |
| `PERIOD_CLOSED` | movement in a closed month | BLOCK | « Le mois est clôturé : utilisez « Contre-passer ». » |
| `CASH_LOCKED` | change of a posted movement | BLOCK | « Mouvement validé : il ne se modifie plus. » |
| `RIB_KEY` | RIB key (modulo 97) | WARN | « La clé du RIB ne correspond pas : vérifiez le numéro. » |

## 8. Screens
- Pockets page: list with Écrit · dont non réel · **Réel** · En transit; « Ajouter un compte bancaire »; holder.
- Movement form: « Type d'argent » (hidden for internal transfers).
- Movement detail: number, « Reçu », « Reçu en partie », « Contre-passer », links between original and reversal.
- « Mes actions »: « Argent à réceptionner » for the holder (1 click from home, DS-03).

## 9. Excel
Existing export of movements, plus the columns N°, Type d'argent, Reçu. Bank statement import is V1.2.

## 10. Events and links
Audit `CASH_MOVEMENT_REVERSED`, `CASH_TRANSIT_CONFIRMED`, `CASH_BANK_POT_CREATED`. Closed months come from F8
(`period_close`, `hydra_month_closed`).

## 11. Steps
| # | Branch | Content | Migration | Tests |
|---|--------|---------|-----------|-------|
| V1.0 + V1.1 | `feature/v1-ledger-core` | T1–T6, bank pockets | V66 | BcCumulThreshold, CashKindAndTransit, CashCorrection, CashSelfPost, BankPot, RibKey |
| V1.2 | `feature/v1-2-bank-import` | T7–T10: import, matching, « à expliquer », close blocked, rules per company | V67, V68 | BankFileReader, BankReconcile, BankControlModes |
| V1.2b | `fix/money-v1-guards` | T11: holes of `47` closed | V69 | MoneyGuards |
| V1.3 | next | invoice → payment as a movement | next | — |
| V1.4 | next | cash box count, surprise count | next | — |

## 12. Acceptance (owner, by hand)
1. Ajouter un compte bancaire « BQ-1 » avec un RIB de 20 chiffres.
2. Envoyer 2 000 TND de BQ-1 vers la caisse d'un chantier qui a un porteur → « En transit ».
3. Le porteur clique « Reçu » → la caisse monte de 2 000 ; « Réel » ne bouge pas.
4. Clôturer le mois dernier → une annulation dans ce mois est refusée ; « Contre-passer » fonctionne.
5. (V1.2) Sur BQ-1, « Importer un relevé » (export Excel ou CSV de la banque), choisir les colonnes une fois →
   lignes rapprochées et « À expliquer ». Importer le mois suivant : un clic, la reprise du solde est vérifiée.
6. (V1.2) Clôturer un mois qui a une ligne « à expliquer » → refusé ; « Créer l'opération » sur la ligne → la
   clôture passe.

## 13. Open questions (accountant, A7)
Tunisian equivalent of the transit account; whether a partial receipt gap goes to the holder or to a loss
(V1.4 decides); whether the self-post limit should be per role.
