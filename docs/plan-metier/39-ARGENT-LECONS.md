# 39 — Money: mistakes we must never repeat (lessons from the lab company)

Date: 13–14/12/2026. **Status: draft to reopen at the start of the money work.**
Everything here can change. When the money work starts, re-check each rule with the finance
team and the accountant, and record every change as a new decision (D-number) at the end.

**Where it comes from.** About two months beside the finance team of the lab company (SOC-A),
with a local analysis tool built by the owner (not in this repo: it holds real bank data). The
tool reads the cash-book Excel and the bank statements, proves each line against the bank and
lists what does not add up. This document keeps **what we learned**, not the tool.

**Privacy.** This repository is public. Real names, account holders, cheque numbers and exact
amounts of SOC-A are **not** written here: amounts are shown as shares or counts. The full
version with real figures stays private (owner's Claude Doc « Hydra — mistakes we must never
repeat », and the owner's local notes).

## 0. The method that produced these lessons

1. **Observe** with a quick analysis tool on real data, next to the people who do the work.
2. **List the problems** with how often they happen and what they cost.
3. **Choose a control** for each one, the lowest level that works:

   | Level | When | Example |
   |---|---|---|
   | Structure (invisible) | Always | Beneficiary chosen from a list; a transfer has two sides |
   | Information | Low risk | « Same amount paid to this party 3 days ago » |
   | Warning + reason required | Medium risk | Spending above the planned amount of the article |
   | Second person approves | High risk / large amount | Payment above a threshold |
   | Block | Only what is always wrong | Entry in a closed month; approving one's own request |
   | Independent match | All money | Bank statement, delivery-note photo, signed claim |
   | Detection after the fact | Always running | The analysis rules run every day on HYDRA's own data |

4. **Build** one entry point with these controls.
5. **Prove**: the old problems drop to near zero on HYDRA data, and totals match the reference.
6. **Measure adoption**: entry time vs Excel, warnings overridden, who still uses Excel.

Rules cannot stop a **plausible** mistake (15 400 typed instead of 14 500). Only an
independent source catches it: the bank is the truth.

## 1. The six rules that matter most

1. **One movement = one transaction with two legs** (from pocket → to pocket). The system writes both sides.
2. **Every movement has a nature**: real, internal transfer, loan, caution, advance, retention,
   partner money, associé money. Only « real » is income or cost. Every report shows:
   **written − non-real = real**.
3. **In transit** until the other side confirms. Transit should be zero at month end.
4. **Bank statements are imported, never retyped.** Unique key per line (re-import creates
   nothing); every line is matched or stays in « to explain ».
5. **Validated = locked.** A mistake is fixed by a linked counter-movement with a reason, never by
   editing or deleting. Months are closed.
6. **Subcontracts, cautions, advances, loans and partners are objects with balances**, not free
   text in a cash book.

## 2. What we measured at SOC-A (shares and counts only)

Two families explain everything: **money counted twice** (totals look bigger than reality) and
**one side missing** (money disappears without a trace). Same cause: each sheet sees only one
side of an operation, and any cell can be changed without history.

| # | Problem | Measured | Family |
|---|---|---|---|
| 1 | Bank lines copied into the central cash book | « Entries » looked about **2×** the real money received | Counted twice |
| 2 | Internal transfers counted as spending | **≈ 14 %** of all written spending was transfers between own pockets | Counted twice |
| 3 | Money sent to site cash boxes counted as cost, then spent again | ≈ 3.5 % of written spending | Counted twice |
| 4 | Transfer written on one side only | One year: 27 sends never received, 29 receipts never sent | Side missing |
| 5 | Same cheque written as spending in one box and income in another | Found | Counted twice |
| 6 | One bank line, several beneficiaries, only part allocated | Found (half of a transfer written) | Side missing |
| 7 | Cash withdrawals entering no cash book | 34 in one year | Side missing (theft risk) |
| 8 | « Paid by bank » with no statement line, and statement lines not in the Excel | ≈ **one-fifth** of the central box's bank payments have no statement line; 230 statement lines missing from the Excel; automatic bank fees never written | Both |
| 9 | Subcontractor paid but written in another subcontractor's sheet | 52 sure cases + 19 possible | Wrong owner |
| 10 | Subcontractor sheet line paid by no cash book | 76 lines; 167 lines without date | Side missing |
| 11 | Cash-book payment found in no subcontractor sheet | 52 lines | Side missing |
| 12 | Vague or empty fields | 148 lines without account, 209 without payment mode, ≈ 6 % of spending without project | Unknown owner |
| 13 | Partner company's money treated as income | **≈ 29 %** of all money in | Fake income |
| 14 | Few proofs | ≈ 11 % of one bank account's money covered by an invoice | Unproven |
| 15 | Same question, three answers | One project's cost: three totals up to **39 %** apart, depending on the view | Confusion |
| 16 | Corrections overwrite the past | No history, reason or author | Lost truth |

## 3. Fake money: why totals lie

Only money that comes from outside and stays is real income ([IAS 7.9](https://www.ifrs.org/content/dam/ifrs/publications/html-standards/english/2026/issued/ias7.html)).
Illustrative 1 000 project: + loan 300 + caution back 50 + bank→bank 400 + bank→cash 200 +
cash→bank 150 = **2 100 written « in », real income 1 000**. Same on the « out » side.

| Nature | Counted as real? | Lives instead in |
|---|---|---|
| Real external (client, supplier, subcontractor, salaries) | Yes | Cash flow and margin |
| Internal transfer | No, the pair nets to zero | Transit, back to zero |
| Loan | No (only interest is a cost) | Financing, debt balance |
| Bank fees, caution commission | Yes, as cost | Finance costs |
| Cash caution (blocked deposit) | No | « Ours but blocked » until released |
| Bank caution (no cash) | No cash | Register of commitments: amount, bank, expiry, release |
| Start advance | Cash yes, income no | Debt to the client, recovered on each décompte |
| Retention | Not yet cash | Owed by the client, with a release date |
| Partner money | No | Debt to the partner |
| Associé money | No | Owner current account |

**Round trips**: equal and opposite amounts with the same party within a few days must be
flagged and explained.

## 4. Design rules for HYDRA

| # | Rule | Kills problems |
|---|---|---|
| R1 | One movement = from pocket → to pocket; the system writes both legs and deduces the type | 2, 3, 4, 5 |
| R2 | Every movement carries a nature; totals always show written − non-real = real | 2, 3, 13, 15 |
| R3 | Transfers pass through « in transit » until the receiving side confirms; aged list | 4, 7 |
| R4 | Bank lines imported with a unique key; every line matched or « to explain » | 1, 8 |
| R5 | Never edit or delete after validation; linked counter-movement + reason; closed months | 16 |
| R6 | A line can be split across beneficiaries/projects with « left to allocate » reaching 0 | 6 |
| R7 | Closed lists and required fields: pocket, mode, project (or office), beneficiary from the party list | 12 |
| R8 | Subcontract = commitment; décomptes cumulative; payable = cumulative × (1 − retention) − advance recovered − paid before; paid ≤ certified | 9, 10, 11 |
| R9 | The payee must be the contracted party (same bank details); a change needs a second approver | 9 |
| R10 | Cautions, advances, retentions, loans = objects with amount, bank, expiry, release | 13 |
| R11 | Partner and associé money = current account, reconciled like a bank | 13 |
| R12 | Cash boxes get a « statement »: counted balance signed by the holder | 7, 8 |
| R13 | Proof required above a threshold, else « proof missing » | 14 |
| R14 | Daily checks: duplicates, round trips, cash split under the legal limit, changed bank details | 5, 9 |
| R15 | Exact amounts only (3 decimals, never floating point) | rounding |
| R16 | One home screen of what is unexplained: in transit, to explain, partner unmatched, retention to recover, caution expiring, advance to recover | all |

Vocabulary: HYDRA speaks chantier (caisse, décompte, caution, retenue, groupement), creates
the transit and « to explain » buckets by itself, and accepts Excel import as the way in.

## 5. Expert adjustments (14/12/2026)

| # | Adjustment |
|---|---|
| A1 | **HYDRA is not accounting software.** It is the treasury and project-control ledger (pockets, natures, contracts, cautions) and exports clean data to the accountant. No chart of accounts, no tax returns, no balance sheet |
| A2 | **Not all 16 rules in V1** — V1: R1, R2, R3, R4, R5, R7, R15, R16. V2: R6, R8, R9, R12, R13, R14. V3: R10, R11 (in V1, R2 already tags partner money « not real », so reports are right) |
| A3 | **Void vs counter-movement**: void allowed only while the month is open **and** the line is not matched to the bank; after that, counter-movement with a reason |
| A4 | **Transit at month end**: aged list with growing warning, not a block (sites without network would confirm unchecked receptions just to close the month) |
| A5 | **R14 needs a background scheduler**: build it during the money V1 (it was « not now » in `FOUNDATION-STEPS.md` §3b) |
| A6 | **Code to fix**: the Contrôle import reads amounts as `double` before converting (`ControleImportFile.java:43`); read them exact from the start |
| A7 | **Meet the accountant before R10 and R11**: Tunisian equivalent of the transit account (PCG 58), how groupements split payments, final caution and retention rates, caution commission rates |
| A8 | **Proposal, to confirm at the start of the money work**: the V1 money flow starts with **treasury** (cash books, bank import and matching, two-sided transfers, natures, unexplained screen) because that is where the measured pain is; purchase orders follow |

## 6. What HYDRA already has (main, 14/12/2026)

`cash_pot` and `cash_movement` (migration V20, treasury module, route `/tresorerie`):

| Rule | State |
|---|---|
| R1 from → to | ✅ IN / OUT / TRANSFER with from and to pots checked in the database |
| R5 lock | 🟡 DRAFT / POSTED / VOID with reason; void removes instead of counter-movement |
| R15 exact amounts | ✅ `numeric(18,3)` |
| Balances computed, never typed | ✅ |
| R2 natures, R3 transit, R4 bank import, R6–R14, R16 | ❌ |

The money V1 is therefore an **extension** of V20 (expand / contract, `MODULE-RULES.md`),
not a new module. Note: the Contrôle module (`ctl_*`) must still never touch these tables.

## 7. Tunisian context (décret 2014-1039)

Bid caution 0.5–1.5 % of the estimate; start advance 10 % for works (20 % for small firms on
contracts over one year) against a guarantee; retention released 4 months after final
acceptance; late-payment interest due automatically
([CCI Bizerte guide](https://www.ccibizerte.org/tiny_mce/plugins/filemanager/files/Guide-dacces-aux-marches-publics-Version-Francaise.pdf)).
The State owes contractors about 1 billion TND since 2021
([L'Économiste Maghrébin](https://www.leconomistemaghrebin.com/2025/01/27/paiement-etat-entrepreneurs-tunisiens/)).
Loi 96-112: books without blanks or alterations, entries day by day, kept 10 years
([CMF](https://www.cmf.tn/sites/default/files/pdfs/reglementation/textes-reference/loi_96-112_301296_fr.pdf)).

## 8. How to reopen this at the start of the money work

1. Read this file, `35` §11–§12, `docs/core/FLOWS.md` and `docs/core/FOUNDATION-STEPS.md` §5.
2. Re-run the owner's analysis tool on the latest month: are the shares in §2 still true?
3. Confirm A8 (start with treasury) with the owner and the finance team.
4. One hour with the accountant on A7.
5. Write `docs/modules/<treasury>.md` from the template, then plan mode, one branch per rule group.

## 9. Owner research of 17/12/2026: what it changes

The owner gathered five research notes (fraud and error controls, Tunisian rules, banks and payment
instruments, OHADA / Maghreb / Europe rules, contractor cash flow). They are kept outside the repo.
They **confirm** R1–R16 and A1–A8: two legs, counter-movement instead of edit, closed months, imported
statements, matching. What they add:

### 9.1 Findings

1. **Where money really leaves in construction** (ACFE 2024 and 2026): billing, corruption and payroll
   schemes lead; payment fraud mostly changes the **payee's bank details** (business email
   compromise), not the amount. Control: supplier bank details (RIB) are changed only through an
   approval by a second person (R9), using the F7 approval engine. HYDRA has **no supplier RIB yet**
   (only the company's own, V54), so the control is built **with** the field, never after it.
   The RIB key (modulo 97) was checked on one published example only: a warning, not a block.
2. **Threshold-hugging.** A limit checked per document is avoided by splitting. The F7 BC visa
   (5 000 TND per BC, D135) has this hole: two BCs of 4 500 TND pass without visa. Same risk for the
   cash limit (R14). **Fix (D138):** thresholds are compared with the **total per supplier and
   chantier over 30 days**, not per document.
3. **Owner override.** Frauds by owners and managers are 4–10 times larger. HYDRA already logs every
   owner override (F7, `ownRequest`); the money V1 lists them in the monthly close pack for the
   external accountant. Nothing more: in a family company the owner is the governing body.
4. **Ageing of what is unexplained.** « À expliquer » items are aged 0–30, 31–90, over 90 days;
   over 90 days goes to the gérant. An unexplained amount never counts in a project total.
5. **Error signatures** (to suggest a likely cause, never to accuse): a gap divisible by 9 →
   swapped digits or a slid zero; a gap equal to twice an amount → wrong sign; one amount → missing
   or double line; amount over N times the usual for that payee → extra zero. V2.
6. **Surprise counts** of a cash box by someone other than the holder (median loss about 50 % lower
   where surprise checks exist). Built on « Mes actions ». V2, with R12.
7. **Public-client receivables** are the largest cash risk in Tunisia (the State pays late and in
   catch-up batches). Each décompte: gross − advance repaid − retention − RS − 25 % RS on TVA =
   **net expected**, matched with the bank; late-payment interest timer from décret 2014-1039
   (8 days to record, 30 days to order payment, 15 days to pay). V2, right after treasury.
8. **TVA on public works is due when money is received**: a monthly export of receipts with their
   TVA for the accountant (no tax return in HYDRA, A1). V3.

### 9.2 What we do not take

- Fraud-hunting screens aimed at staff. SOC-A's measured problems were structural (`15` §0);
  controls stay structural (two legs, locked RIB, closed months). Suspicion screens make site staff
  stop entering data.
- Withholding tax (RS) rates and certificates in V1: accounting work (A1). Only the supplier's tax
  status may be stored when the supplier record is extended.
- Any legal number as a constant. The notes rely partly on blogs that contradict each other
  (RS deadlines, finance-law article numbers): every legal number is a **dated setting** (D18) and a
  question for the accountant (A7). Example: the deductibility of cash expenses over 5 000 TND
  changed in LF 2023 (`15` §2 updated).

### 9.3 Build order of the money V1 (D137, owner 17/12/2026)

> **Mise à jour 18/12/2026** : before V1.3, fix the money-code holes listed in `47` (void after reversal, no balance check on void, reversal without second person, transit gap, DB lock). V1.3 plan inputs: `44` (payment voucher, lanes reusing D141, signatures), `45` (invoices, El Fatoora, TEJ export in V2, not V1), `46` (cost key, project or company).


`FOUNDATION-STEPS.md` §5 said « BC → reception → invoice → payment » while A8 said « treasury
first ». Both, in this order, because a payment is a ledger movement and needs the ledger to exist:

| Step | Content | Rules |
|---|---|---|
| V1.0 | Cumulative visa threshold per supplier and chantier over 30 days (closes the split hole of F7) | D138 |
| V1.1 | Ledger core, extending V20: pockets, two-legged movement, nature, in transit, void vs counter-movement, closed months through F8 `hydra_month_closed` | R1, R2, R3, R5, R7, R15, A3, A4 |
| V1.2 | Bank statement import with a unique key per line, matching, « à expliquer » with ageing | R4, R16, §9.1-4 |
| V1.3 | Invoice → payment as a ledger movement (BC exists since F7/F8) | R1, R5 |
| V1.4 | Cash box with fixed float and signed count; surprise count | R12, §9.1-6 (rules moved from V2) |

Building « payment » before the ledger would need a temporary payment table and a rewrite later.

**D139 (owner, 17/12/2026, V1.1)**: transit is confirmed by the holder of the receiving cash box (the gérant may
confirm for them, logged); void only while the month is open, then « Contre-passer »; above a per-company limit
(default 1 000 TND) another person posts the movement (the gérant may post their own, logged); a bank account keeps
its full RIB, seen in full only with `CASH_POT_MANAGE`. Module fiche: `docs/modules/tresorerie.md`.

**D140 (owner, 17/12/2026, V1.2)**: bank statement columns are chosen once per bank account and kept; automatic
matching only when sure (same account and amount, ±7 days, one candidate on both sides), everything else is
confirmed by a person; a company month with an unexplained bank line does not close (the gérant may force it,
logged); a statement that does not start at the previous closing balance is refused (the gérant may accept it,
logged).

**D141 (owner asked for flexibility, expert choice, 17/12/2026)**: one setting per company, so small, medium and big
companies all work normally: the amount above which another person validates, and the control of an operation
created from a bank line above it — none, **check after (default)**, or second person before. Reason for the
default: the bank already proves amount and date, so a block prevents nothing; what can still be wrong (supplier,
chantier, type of money) is caught by a check after, without stopping the month close. Not per bank account and not
per user: each extra option doubles what must be tested and what people must remember.

**D142 (18/12/2026, from `47`, branch `fix/money-v1-guards`)**: after validation the database freezes every field of a
movement except a short list (V69); a reversed movement and a reversal cannot be voided; a void never leaves a box below
zero; above the company's limit only the gérant corrects (« Annuler » or « Contre-passer »); a sending in transit can be
cancelled; a month with money in transit does not close (the gérant may force it, logged); the 30-day BC total looks both
ways and two BCs confirmed at the same moment wait for each other.

**D170 (22/12/2026, recommended option taken, as the owner asked; invoices issued, T35, spec only)**: (a) an invoice copies the HT and TVA of one issued décompte, never a
payment; (b) number taken at issue from the F8 counter, avoirs in their own series, last number used outside HYDRA asked once; (c) an issued invoice, its names and its PDF
are frozen, a mistake = avoir; (d) an invoice adds nothing to « Reste à encaisser »; (e) coding of S2 waits for the accountant. Rules IF1–IF12: `docs/modules/sales/spec.md`.
**D166 (21/12/2026, recommended option taken, as the owner asked; subcontract T24c)**: (a) a payment says « pour qui ? »: for us, or a subcontractor of
the chantier, stored on the payment (`cash_movement.for_party_id`, V90, frozen once validated); once posted it waits on his account « à décider » until a person
links it, never deducted alone; (b) the retention is released at the réception définitive (after validated work) or against a bank guarantee (its number
required), with the day; (c) the RS on a subcontractor's bon waits for T24d, because it must create a debt to the State in the money core (else the chantier
cost would be the net paid) and its rate is to confirm (`52` H-15). Rules ST16–ST17: `docs/modules/subcontract/spec.md`.

**D165 (21/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; subcontract T24b)**:
(a) once an attachement is validated, the lines of a subcontract change only by an avenant: numbered, dated, final, moving quantities (never below the validated
cumul) or adding lines, never a price; the contract quantity = the line + its avenants; (b) a stock exit « remis à » a subcontractor waits on his account,
counted « à décider », until a person links it (one click at the proposed price), never deducted alone; (c) the home page of who validates says the
attachements to validate and the deductions to decide. Rules ST13–ST15: `docs/modules/subcontract/spec.md`. « Pour qui ? » on the payment form and the alert
« Avance ST au-dessus du plafond » wait for T24c (they touch files of T25).

**D186 (22/12/2026, recommended option taken, as the owner asked for modern screens with drag and drop; forecast, T66)**: (a) dragging prepares or tries, it never
posts money; every drag has buttons that do the same; (b) on « Prévision » a line tried in another week is calculated by the server and stored nowhere: no saved
scenario before someone asks for one; (c) taxes, monthly lines and operations already entered do not move: their date is not a choice made on this page.
Rule PV11 of `docs/modules/cash/prevision-13-semaines.md`.

**D215 (23/12/2026, recommended option taken, T82)**: suppliers and articles come from an Excel file that is shown before anything is written. An import only creates: it never changes nor merges a record, so the
same file twice creates nothing. A similar name waits for a person; other figures are another article; a RIB never comes from a file. `docs/modules/platform/import-excel.md`.

**D218 (23/12/2026, recommended option taken, T91)**: (a) one article is added, priced or removed by hand in a draft that HYDRA prepares; the active bordereau never changes by itself; (b) a price the client has not signed is outside the
market, and billing it is a warning, not a refusal; (c) an article already used is stopped, never deleted; its past work can still be billed; (d) the avenant alert is a figure of each chantier, 20 % by default, and never blocks.
`docs/modules/project/articles-a-la-main.md`.

**D219 (23/12/2026, recommended option taken, T92)**: (a) an order or an invoice creates its supplier with the name only; (b) buyers may do it (owner's yes of 23/12/2026), the gérant can switch it off, and it never opens a RIB; (c) one record has
several roles, `party.type` is the main one; (d) a blocked supplier takes no new order, its debt stays payable; (e) usual delay and TVA are proposed, never imposed. `docs/modules/cash/fournisseur-rapide.md`.

**D220 (23/12/2026, recommended option taken, T98)**: closing a month also closes every older month of the same scope. Before, an older payment changed the closing balances of a
closed month. The page names the older months; one that still has something to settle blocks the close (the gérant may go on with a reason). Months re-open from the latest.
Replaces the « the month only » of D136.

**D221 (23/12/2026, recommended option taken, T98)**: a subcontractor with a contract costs his accepted work, without VAT, on the last day of each attachement. His payments and his
invoices without order nor delivery are no longer a cost: they pay that work. What is taken off his account (supplies, payments for him) comes off the cost, because it is already a cost
of its own. An advance is not a cost. The article of the contract line gives the lot. *Work 6 000 HT, 5 000 paid of 7 140 TTC: cost 6 000, paid 4 201,681.*

**D222 (23/12/2026, recommended option taken, T98)**: the same delivery note number of the same supplier, with an article in common, is refused within a year. With other articles it is
the other half of the delivery: allowed.

**D223 (23/12/2026, recommended option taken, T98)**: before a payment to a subcontractor, HYDRA says what is due to him, and what would become an advance. It warns, it never blocks.
A date more than two months ahead or more than a year old is said too.

**D224 (23/12/2026, recommended option, T99; it gives a right, so the owner says yes by merging)**: the holder of a cash box does his part without the right to read the cash pages: he receives,
counts, signs and explains, for the boxes he holds now and nothing else. Without it a site manager was asked to confirm money he could not open. Rules MC7 to MC10: `docs/modules/field/ma-caisse.md`.

**D229 (23/12/2026, recommended option taken, V119, T96)**: (a) one gate for all the checks before an action: the module finds the facts, the company chooses « ne rien dire, prévenir, demander un motif, bloquer » and from which amount; (b) on the first day
everything warns, default of `52` U-13, except the person paid who certifies his own work, blocked; (c) who went on is kept with the reason; (d) a test proposed by HYDRA counts only once a person says yes; (e) the signed cumul is the reference, an issued
décompte stays frozen. `docs/modules/platform/controles.md`, `docs/modules/market/preuves-avant-facturation.md`.

**D230 (23/12/2026, recommended option taken, V120, T97)**: (a) a subcontract marked signed changes only by an avenant, before any work too; (b) a person says if the public buyer must accept the subcontractor (décret 2014-1039, art. 88 and 89); (c) the person
paid by the contract neither types nor validates its work; (d) a price is compared without VAT with the client's, only on lines linked to an article in the same unit. `docs/modules/subcontract/contrat-signe.md`.

**D231 (23/12/2026, recommended option taken, V121, T103)**: (a) the look of the BC number is a setting, its counter is not; (b) the same item in the same quantity for the same chantier within 30 days is said; (c) the need of a chantier is typed by a person, as
a quantity or per unit of an article, and HYDRA never guesses it. `docs/modules/purchase/controles-commande.md`.

**D225 (23/12/2026, recommended option taken, T93)**: (a) the taxes of a purchase are a list of the company, with a first day and a reason for each value; (b) an invoice takes the value of its own date and keeps a copy; (c) the normal TVA is the one of
the company, typed once; (d) proposed, never imposed: the amount of the paper wins and a gap with the calculation is only said; (e) FODEC enters the base of the TVA, not yet the cost of the chantier (accountant, `52` K-18). `docs/modules/purchase/taxes-achat.md`.

**D226 (23/12/2026, owner's words « make it flexible », T100)**: the withholding rules are lines of the same list as the purchase taxes, each value with a first day, a minimum and a maximum amount. The third party carries its rule. HYDRA never guesses a tax regime.

**D227 (23/12/2026, recommended option taken, T101)**: (a) the payer types the amount settled, HYDRA keeps the tax and shows the net that leaves the bank; (b) the third party is settled for the whole and the chantier costs the gross; (c) the tax withheld is a debt to the State by month of
payment, computed, never typed; (d) the minimum is compared with the invoice, the stamp is outside the base (accountant, `52` K-20, K-21); (e) proposed, never imposed: another amount asks for a reason.

**D228 (23/12/2026, recommended option taken, T102)**: a certificate is one number per supplier and month (given) or per décompte (received). HYDRA prepares and records, it files nothing on TEJ. Cancelled with a reason, never erased. `docs/modules/cash/retenue-a-la-source.md`.

**D232 (23/12/2026, recommended option taken, T94)**: (a) only a paper of the client (service order or avenant) moves the end of a contract; a stop declared on site gives a hoped date, said apart; (b) the end, the days left and the penalty are calculated each time,
never stored; (c) a paper is cancelled with a reason, never corrected; (d) delays, alerts, causes, usual penalty and « request without proof: warn or block » are settings of the company, and a saved card keeps its own figures; (e) the penalty is counted on the
market excluding tax unless the card says another amount. Rules DA1 to DA10: `docs/modules/market/delai-et-arrets.md`.

**D233 (23/12/2026, recommended option taken, T95)**: (a) one register for the letters of the company, a series per year for ours and one for those received; (b) the number is taken when the letter is ready and its text is then frozen; (c) a letter is proven only by the copy with
the stamp, and the delay to answer starts on the date of the stamp; (d) numbers, delays, signatory and model texts are settings; (e) the stamped letter of a stop or of reserves writes itself on the stop or the service order. `docs/modules/letter/spec.md`.

**D234 (23/12/2026, recommended option taken, T104)**: (a) HYDRA proposes what can be claimed and a person decides; (b) interest is simple, by day, at the dated rate the company typed, on accepted bills only; (c) HYDRA gives no rate and no price formula; (d) 120 days, 365 days, 100 TND
and 30 days for the answer are settings; (e) a claim writes no money. `docs/modules/market/argent-a-reclamer.md`.

**D235 (23/12/2026, owner's request, T109)**: no real name of a company, project, partner, subcontractor or bank account in the repository, tests and documents included. What the program needs to read the company's old Excel is in a private file (`docs/controle/NOMS-PRIVES.md`); examples use invented names (SOC-A, Alpha, « Ali Exemple »).

**D236 (23/12/2026, owner's go, T110)**: the prices of the client follow a right, `CLIENT_PRICE_READ`, given to the jobs that make or read the contract. The other jobs see articles and quantities.
**D237 (23/12/2026, owner's go, T111)**: who sees a problem on a chantier may say it: chef de chantier, QA, HSE.
**D238 (23/12/2026, owner's go, T112)**: two default roles, Magasinier and Métreur. The métreur prepares a décompte and never issues it. Finance opens « Contrôle caisse » to read.
**D239 (23/12/2026, owner's go, T113)**: tests of quality have their own right and page; quality does not need the market.
**T108 (23/12/2026)**: « Total payé » does not count a cancelled payment and shows the tax withheld apart (`PartyMoneyQuery`).
**D240 (23/12/2026, owner's go, T114)**: a quantity accepted on site is proposed in the décompte and in the attachement; a person confirms. The signed paper of the client stays the master. Who did the work is said at the check.
**D241 (23/12/2026, owner's go, T59)**: sheet of the day by trade and machine, not by person; hours × cost of an hour is a guide, never added to the expenses. `docs/modules/field/feuille-du-jour.md`.
**D242 (23/12/2026, owner's go, T115)**: one page per article, which only reads; each part follows the right of its own page. `docs/modules/project/page-article.md`.
**D243 (23/12/2026, owner's go, T116)**: what cannot be found again later is said on the day: machine ours or hired and from whom, litres, whose people, conditions. The hours of a subcontractor are never priced with our cost of an hour. `docs/modules/field/feuille-du-jour.md` FJ12 to FJ16.
**D244 (23/12/2026, owner's go, T106 step 1)**: a request keeps the steps it started with, to its end; a change of a circuit counts for the next requests. The database chooses the version, so no path can forget it. `docs/modules/process/circuits-configurables.md` §2.
**D245 (24/12/2026, owner's go, T117)**: an exit of the stock says its article (or the whole chantier) and who took it; a loss says its cause and has a photo. It is a quantity, never an expense: the material was paid by its invoice. A move is taken back once. `docs/modules/stock/sortie.md` SX1 to SX8.
**D247 (24/12/2026, owner's words, T119)**: who opens a folder is limited at first and each company changes it; « Bordereaux et DQE » has its own rights, the ones of the client's prices. `docs/modules/document/acces-dossiers.md`.

**D246 (24/12/2026, owner's go, T118)**: a balance typed at the start is « non vérifié » until another person names the paper it was compared with. The owner may verify what he typed. A correction brings the mark back. The mark changes no amount and blocks no payment.
**D248 (24/12/2026, owner's go, T120)**: a received delivery typed wrong is cancelled whole, with a reason; its articles leave the stock and its order waits for them again. The line of an order says the article and the unit received. `docs/modules/purchase/annuler-reception.md` AR1 to AR6.
**D249 (24/12/2026, owner's go, T120)**: what is almost always a typing mistake (a zero too many, the same cheque number, the same thing twice) is a control of the company, on payments and on the entries of the site too; the approver reads what was said. A client bill issued by mistake goes back to draft while the client has nothing in hand. `docs/modules/platform/controles.md` CT7.

**D250 (24/12/2026, owner's go, T121)**: the company chooses who signs in with a password and a code of the phone: nobody, the money and administration rights, or everybody. Free application, no SMS. Paper codes for a lost phone; a responsible person resets, the server resets the gérant. `docs/modules/user/connexion-deux-etapes.md` DE1 to DE9.

**D251 (24/12/2026, owner's go, T122)**: a work that is not in the contract is written the same day by the site, with a photo and no price; the office prices it; all the priced works of a chantier are one request in « Argent à réclamer », and none is asked twice. It writes no money. Days, photo, causes and letter belong to the company. `docs/modules/market/travaux-en-plus.md` TP1 to TP8.

**D252 (24/12/2026, owner's go, T123)**: a test is noted on the site with a photo and its measures; it counts for billing only once another person has accepted it, and then it is the report of T96. HYDRA gives no technical limit: the company copies those of its contract. A result of the laboratory is awaited until a day, then reminded. Photo, second person, measures, limits and days belong to the company. `docs/modules/market/essais-chantier.md` EC1 to EC8.

**D259 (24/12/2026, owner's go, T136)**: one material has one article of ours, whatever the suppliers call it. Its family and its characteristics make its identity, its name and its code; what is missing is said, never guessed. The brand does not make another article, except when it is imposed for a written reason. Families, characteristics, choices and rules belong to the company: HYDRA gives the first list, says what a change touches, and refuses the one that would make two articles the same. The buyer creates; the storekeeper and the foreman choose. `docs/modules/stock/catalogue.md` CA1 to CA15.

**D258 (24/12/2026, owner's go on step 1, T135)**: every price a supplier offers is kept, chosen or not. Quotes are compared on OUR quantity with the transport, never on a sum of unit prices; an unknown transport is said and never called the cheapest. A supplier's name is linked to our material by a person, once, on the reference, the words and the unit together. A checked quote does not change: a correction replaces it. HYDRA sorts and says; the person chooses. D160 (no AI) is not lifted.

**D253 (24/12/2026, recommended option taken, answers `52` Y-04, T124)**: the close of a month protects the money; an invoice of a supplier dated in it stays possible, because it may arrive late and be right. HYDRA says it while it is typed and before the validation, and keeps who went on. Say nothing, warn (first day), ask a reason or block: the company chooses. `docs/modules/platform/controles.md`.

**D255 (24/12/2026, owner's go, T128)**: the owner starts steps 0 to 4 of the phone app, which lifts D123 for them. A person signs in once on the phone with the password (and the code, if the person has the second step). The phone keeps one token that opens only the app. The office sees every phone and stops a lost one; a phone silent for the days of the company (30 by default, 1 to 90) stops alone. A new password stops it too. Rights are read at each call. `docs/modules/user/connexion-telephone.md`.

**D256 (24/12/2026, owner's go « always the best option », T129)**: the phone sends the entry first, then its photos and its voice one by one; the office sees « photos ou voix en route ». The same rules as the office page, one answer per entry. A wrong clock or position is shown, never refused. A photographed paper is filed by a person and makes no invoice and no payment. The phone reads the whole list of its last 90 days, not the changes since a moment. `docs/modules/terrain-mobile.md` §0.

**D257 (24/12/2026, owner's go « always the best option », T130)**: the holder of a box asks for money on the phone. Asking moves nothing. The office sends an ordinary transfer, with all its rules, or refuses with a reason; another person than the one who asked answers, except the gérant. One waiting request per box. The team of the day said on the phone is the sheet of the day of T59, never a second record. `docs/modules/cash/demande-argent.md`.

**D262 (24/12/2026, owner's yes to the easy design of the app, T140)**: each trade and each article has a picture on the phone, for people who do not read. A list of words chooses it, the company can choose another one. The usual trades have a name in Arabic and English; the company writes the others. `docs/modules/field/images-telephone.md`.

**D263 (24/12/2026, same yes, T141)**: a refusal has a reason of a short list, said by the phone in the language of the person, and the office can add its voice, one minute at most. The voice never replaces the reason. `docs/modules/field/refus.md`.

**D264 (24/12/2026, same yes, T142)**: a phone signs in with a code shown by the office, by scanning an image or typing 8 digits: one use, 10 minutes. E-mail and password stay possible. The image is read by an ordinary algorithm, no model (D160). `docs/modules/user/connexion-telephone.md` TP7 to TP10.

**D266 (24/12/2026, owner's yes, T172)**: the design plan. Five levels, rules DP-01 to DP-32, 32 menu pages instead of 56 (« Comptes » tried first), one word for one thing, the style guide with four warning lights. `docs/core/DESIGN-PLAN.md`.

**D267 (24/12/2026, owner's yes, T173)**: the money plan. 1 every employee may hand in a paper on their chantiers, only chosen roles check it, the subcontractor later in a separate space; 2 the present books stay and two pieces are added, a paper that becomes something and one list of what is due, no double-entry accounting inside HYDRA now; 3 « À payer » shows « On doit » and « On nous doit »; 4 the first piece before the trial, the rest after real use and the accountant. `docs/core/MONEY-PLAN.md`.

**D269 (24/12/2026, owner: « yes i love this order », T153)**: one chain finished to the end before new modules; money before stock; real use on one chantier before the last steps; the subcontractor's own access after the real month. The added steps (workers, machines, requests, advance, law) wait for a yes. `docs/product/ROAD.md`.

**D270 (24/12/2026, owner's yes in writing)**: steps 5, 6, 7, 9 and 10 of `docs/product/ROAD.md` are approved, and steps 1 to 10 are built one after the other without waiting, one pull request per step; the owner merges. With it, the owner's choices: *Équilibrée* = up to 1 000 TND finance alone, up to 10 000 chef de projet and finance, above the gérant too; a subcontractor without an invoice is shown, not blocked; money never leaves by itself and the last approval is never skipped; what the contract does not say is « à décider »; a rate not confirmed by the accountant is « non calculée »; everything can be changed, with a good default for a small company.

**D271 (24/12/2026, owner's words, T154)**: a new role sees « Chantiers affectés ». A copy sees what its source sees. Who has `ROLE_MANAGE` changes it on the page of the role, after reading how many people it touches. HYDRA changes no existing role by itself: it lists the company's own roles that see the whole company. `docs/modules/user/README.md` §4.

**D272 (24/12/2026, recommended option taken, T154)**: « today », the days and the months of HYDRA are those of the company (`HYDRA_TIME_ZONE`, by default `Africa/Tunis`), whatever the clock of the server. Before, a payment typed between midnight and one o'clock was dated the day before.

**D273 (24/12/2026, recommended option taken, T155)**: the account of the subcontractor says what is due, his invoice proves it. An invoice joined to a validated attachement adds no debt; what is left on it is read from the account, so the retention is never a late invoice. An invoice for something else stays ordinary. HYDRA classes no old invoice by itself, it lists them. `docs/modules/subcontract/facture-du-sous-traitant.md`.

**D274 (25/12/2026, limits decided by the owner on 24/12/2026, T156)**: three ready circuits say who approves a payment, by amount: Souple, Équilibrée, Stricte. The chantier says the work is done, finance checks, the gérant decides from the limit. The amount compared is the total to the same person and chantier over 30 days (D138). One person never holds all the acts, except the gérant. Nothing changes for a company until its gérant chooses. Page: `docs/modules/cash/demander-un-paiement.md`.

**D275 (25/12/2026, recommended option taken, T149)**: what the company owes is read from one view, `payable`: validated invoices with something left, and the validated work of a subcontractor whose invoice has not come, never both for the same work. « À payer », « Tiers », « Prévision » and « Accueil » show its total and calculate nothing. Work without an invoice has no due date; the forecast supposes 30 days and says so. Page: `docs/modules/cash/a-payer.md`.

**D276 (25/12/2026, recommended option taken, T162)**: a chantier may have teams; a team is a name, who leads it, who replaces them, and trades with numbers, never the name of a worker. Each team has its own sheet of the day, filled by the team; the whole chantier keeps one. The ready role « Chef d'équipe » opens its chantiers only, without any price. A place may stay empty. Page: `docs/modules/field/equipe.md`.
**D277 (25/12/2026, recommended option taken, T163)**: a company chooses its size (Petite, Moyenne, Structurée) and HYDRA writes who decides of an order; each level and limit can be changed. A level that nobody holds, or only the asker, is passed over and written; the request stops at the first who may decide; a doubt sends it above; silence sends it above and is never a yes. The last visa is never passed over: the gérant has it. Money never leaves automatically: the database refuses it. Page: `docs/modules/process/circuit-par-taille.md`.
**D278 (25/12/2026, recommended option taken, T164)**: a request of the chantier is decided by its value (last known price × quantity), and goes straight to the storekeeper when the store of the chantier holds it. No known price, already ordered or over the need: a second person looks. An urgent request within the limit of the person who asks is done at once and explained within 2 days. The state is computed from the exits and the orders, never typed; money stays the request of T130. Late after 1 day without a decision, 2 days without an act, 4 hours when urgent: a reminder, never a yes.
**D279 (25/12/2026, recommended option taken, T157)**: « Mise en route » has six lines whose state is read in the records. One press on a size fills who decides, who pays and the controls: Petite = « Souple », the gérant above 1 000 TND; Moyenne and Structurée = « Équilibrée », 1 000 and 10 000. No size blocks more than the first day. The balance a bank held before its first statement enters HYDRA once, by a person, as an INTERNAL movement dated the day before: neither income nor cost. Page: `docs/modules/platform/mise-en-route.md`.
**D280 (25/12/2026, recommended option taken, T165)**: who brings what is one table of the contract (material, machine, driver, fuel, lodging, other), with four ready models. The nearest whole table counts: contract, chantier, company; it is frozen at the signature. An exit of stock proposes the decision and the price of the contract; nothing said, or something he had to bring, stays « à décider »; deciding against the contract asks why. Without a table nothing changes. Page: `docs/modules/subcontract/qui-apporte-quoi.md`.
**D281 (25/12/2026, the owner's order, T166)**: the guarantee of a subcontractor and « ses ouvriers sont payés » (one answer per situation, with its paper) are asked before a payment, as warnings only: no setting can make them block or ask a reason. HYDRA states nothing about the law until a lawyer answers, and keeps no name and no wage of his workers. Page: `docs/modules/subcontract/papiers-du-sous-traitant.md`.

**D282 (25/12/2026, T174)**: in the circuit « Équilibrée », a document already signed says « le travail est fait »: validated work of the subcontractor that covers the payment, or a delivery received and invoiced without a difference. The request keeps who signed it and when. An advance and « Stricte » always ask the chantier. The payments without a named person are added over 30 days too, by kind of cost.

**D283 (25/12/2026, T167)**: the contract says how an advance is repaid: at once (default, the rule of before), a share of each situation, or a fixed amount. HYDRA proposes, a person changes one amount with a reason. What stays open is never more than the work left to do. An advance larger than that work is said in red before it leaves; it is not blocked. The advance of a subcontractor is no longer counted a second time in « Avances ouvertes ».

**D284 (25/12/2026, T168)**: what we lend to a subcontractor is said once, on the sheet of the day, and proposed on his account at the price of his contract. What an hour costs us is never the price he pays. The deduction keeps its own hours: a sheet changed later is said, and changes no money by itself.

**D285 (25/12/2026, T143)**: a delivery has three numbers: on the paper, counted, refused. Only what is accepted enters the stock and is owed to the supplier; the gap is claimed by who buys. Material can go straight to a subcontractor: it is then in his hands and still ours. If he signed alone, one of ours confirms, or the invoice needs a reason.

**D286 (25/12/2026, T144)**: costly material given to a subcontractor stays ours until it is laid, returned or explained. Received − returned − laid − explained = to explain, said before his payment, never deducted alone. Without the need of one unit HYDRA says that it cannot compare. A return gives back the price it was counted with. The storekeeper cannot close a gap himself. `docs/modules/stock/entre-ses-mains.md`.

**D287 (25/12/2026, T169)**: before a payment the subcontractor signs his statement or contests a line. His yes is about the amounts of that day. A contested deduction counts for nothing until a person decides, with an answer he reads. HYDRA warns before a payment without a yes; the company may ask a reason. `docs/modules/subcontract/releve.md`.

**D288 (25/12/2026, T160)**: the first months are kept twice. The office types the totals of its Excel, each difference gets a name, and the most frequent ones say what to correct first. It never blocks. `docs/modules/period/vrai-mois.md`.

**D289 (25/12/2026, T170)**: the sheets of the day are added up by trade and by article, for one month. A trade and a number, never a name. What was paid for labour is the figure of « Coûts »; hours × cost of an hour is a calculation beside it, never added. `docs/modules/field/heures-par-metier.md`.

**D290 (25/12/2026, T171)**: a machine is said stopped in three answers, the mechanic has one screen without amounts, and « Réparé » counts the days lost. An invoice or a cash payment names the machine; the hours of the renter are read against the sheets before the validation (control `MACHINE_HOURS`, a reason is asked). New ready role `MECHANIC`, rights `MACHINE_READ` and `MACHINE_REPAIR`. `docs/modules/field/engins.md`.

**D291 (25/12/2026, T158)**: four figures of each article on one page, each one read from its own page and never stored. A gap is a sentence with a button. Two lines of one contract on the same article, or another unit, are not compared; two subcontractors on one article are a question, not an accusation. The totals are in money, equal to the pages they come from. `docs/modules/project/quantites.md`.

**D292 (25/12/2026, T159)**: one step per record, each with who, when, its paper and how long it waited; a step without the right is absent and the page says so. A paper is sent only through a dossier that holds it. The monthly list asks four questions (one person did both acts, no paper, a limit changed, an entry corrected); it accuses nobody and blocks nothing. No signature or seal on the PDF: its legal value is a question for the lawyer. `docs/modules/cash/dossier.md`.

**D293 (25/12/2026, T176)**: the site keeps its habit (WhatsApp, a call) and the office does the typing. A message changes nothing alone; it always has an owner; playing it takes it in hand; the record made from it goes through the same door as a typed one. HYDRA does not listen (D160 stands).
**D294 (25/12/2026, T182)**: the voice and the request of the chantier are the first steps of « Le dossier », each for who may hear or see it. A finished message can be reopened by who listens; nothing made from it is erased.

**D295 (25/12/2026, T188)**: an address that names a chantier asks for the permission **and this chantier** in one place (`SiteDoor`), for every module. The addresses of the whole company are written one by one with their reason (`company-wide.txt`).

**D296 (25/12/2026, T187)**: speed has limits that CI refuses to pass (`docs/modules/platform/vitesse.md`), and they only go down. **No amount is kept aside to go faster**: a page reads the true lines, and is made faster by asking the database better.
**D297 (25/12/2026, T185)**: a listener treats messages one after the other, by the keyboard, gives one to a colleague, and sees what this person asked before (`docs/modules/field/ecouter-vite.md`). **HYDRA proposes, it never chooses**: no quantity is filled in, no sound plays alone, WhatsApp is opened and the person presses send. A private number is read only by who listens, and is in no history and no export.

**D298 (25/12/2026, T183)**: the phone app has « Dire » (`docs/modules/field/dire-telephone.md`). The message arrives before its sound and says so; the print of the sound comes first, so the same voice from two phones is one message; what arrives after the office has finished **opens the message again**, a voice is never put away without being heard. Another app may share **a sound only**, never a photo. The chef sees what his voice became, never an amount.

**D299 (25/12/2026, T184)**: a notice on the device when something waits (`docs/modules/platform/prevenu.md`). Each person says yes, on each device; never a name, an amount or a chantier; five things only (urgent message, question, answer, payment to decide, refusal); the company chooses the hours (07:00 to 19:00, not Sunday), a danger passes always. It leaves from what is already written, so a notice service that is down stops nothing. The phone app says it itself after a synchronisation, with no outside service.

**D300 (25/12/2026, T186)**: the sounds of the chantier live in the file storage, the database keeps the fingerprint (`docs/modules/field/sons-gardes.md`). « Message privé »: who listens hides a sound at once, for everybody, the gérant too; only the gérant puts it back or deletes it for ever; the line stays. The delay of deletion is a setting, empty = never, seven days after the choice, and never while a request, a problem or a dispute is open. On a storage that does not last, the sounds stay in the database.
Before a subcontractor is paid, the page also says how many things given to him still wait for a decision on his account: his due can only go down.

**D301 (25/12/2026, T177)**: what a signed contract says is typed once, beside its paper, and drives the days, the day of payment and the warnings (`docs/modules/subcontract/contrat-faits.md`). The paper wins; three answers (a value, « rien n'est écrit », not answered);
signed = frozen, then « Corriger » with a reason or an avenant, which does not go back. An answer that moves money counts only when a second person has read it beside the scan. A late amount is proposed with its calculation, never taken alone.
`SubDues` is the only calculation of the day he is paid: « À payer », « Tiers », the 13 weeks and the contract read it. Default choices, each a question: calendar days (Y-07), levels in % of the guarantee (Y-08), whether these clauses are allowed (Y-09).

**D302 (25/12/2026, T178)**: when a subcontractor waits for a thing that we bring, the clock starts the day he spoke, not the day somebody listened; the last day is this day + the notice of his contract (`docs/modules/subcontract/horloge-du-materiel.md`).
The days late on our side are proposed with the sheets of these days, and a person adds them, a part of them, or none with a reason. A day counts once. The stopped workers are counted, never priced. Friday evening counts as Friday (Y-10).

**D303 (25/12/2026, T189)**: the trial of a chantier is judged with six numbers of the chantier, never of a person, with limits that the company changes. What goes wrong in HYDRA is said from the page where it happens; the text for the support leaves without the figures and the names that HYDRA knows, and only when the gérant copies it. One sheet per role; its Arabic stays « À relire » until a person has read it. `docs/modules/trial/spec.md`.

**D304 (26/12/2026, T197)**: « Dire » is the main door of the voice of the chantier, for everybody, on the web and in the phone app; WhatsApp stays an extra door on the web, and its share in the phone app is off behind one switch. « L'essai » counts the doors, without a mark, and only this count may bring the automatic WhatsApp number back (T195); step 36 becomes the personal link of a subcontractor (T180). The delay of the sounds counts from the end of the thing a voice belongs to, never from the day of the voice: what is open, « À corriger » or contested keeps its voice. A sound that cannot go to a file stays in the database, is tried once a day after three failures, and is said once to the gérant. Detail: `docs/modules/field/sons-gardes.md` SK9, SK10.

**D305 (26/12/2026, T200)**: a quantity far above what is true asks a reason, everywhere the same (20 %, a setting): a décompte above what the site accepted, an attachement above the contract or above the site. A payment reversed in the same month is neither « entrée » nor « sortie », unless the bank really saw it come back; a bank line is never linked alone to an operation that was reversed. The money of a client is compared with what he owes before it is written, and never stopped: the bank is right. The store of a chantier is made by its first delivery.

**D306 (26/12/2026, T42)**: what is missing is computed from what is written, never ticked by hand, and each line opens the page that corrects it. Default: HYDRA says it and stops nobody; the company may ask a reason or block (« Contrôles »). Closing a month anyway keeps the list and the reason with the closed month. The site is asked nothing. `docs/modules/period/ce-qui-manque.md`.

**D307 (26/12/2026, T191)**: « Relancer » writes a letter from the facts of HYDRA, in French or in Arabic, for a client, a supplier or a subcontractor. HYDRA sends nothing: a person sends it and says when and how. The letter says only facts: no article of law, no penalty, no interest. What could turn against us is said to the writer, never written in the letter. One letter at a time; the next one is proposed after the delay of the company (7 days by default). `docs/modules/letter/relancer.md`.

**D308 (26/12/2026, T179)**: the text of a subcontract comes from a model of the company, in French, in Arabic or in both. The numbers come from HYDRA, never from the model. A change of the model is a new version: a contract keeps the text it was made with, word for word, and once signed no other text can be made (also in the database). « Projet » stays on every page until the contract is marked signed and its scan is there. The four starting texts of HYDRA say « à faire lire par votre avocat » until a person says that the lawyer read the version. HYDRA signs nothing and says nothing about the law. Details: `docs/modules/subcontract/modele-de-contrat.md`.

**D309 (26/12/2026, T41)**: a gap of material or of fuel is a question, never an accusation: « à expliquer ». « Posé » opens the lines that make it; the tolerance is the one of the family of the article, otherwise the one of the company; what a subcontractor holds is read against what is left to lay; two opposite gaps on one chantier ask « un prêt entre eux ? ». The fuel of a machine is compared with the figure a person wrote, otherwise with its own six months before; the litres that left the store are compared with the sheets. A written answer covers the litres it names. The site types nothing more. Details: `docs/modules/stock/donne-et-pose.md`.

**D310 (26/12/2026, T39)**: the margin per price is the margin of the dashboard cut in lines, never a second calculation: same décomptes, same costs, same days, equal to the millime. What was bought without a price stays apart and is never shared by a formula. A loss on work not done yet is called « prévision ». A price above the client's is said before the contract is marked signed. Only for a client who pays us directly; the main contractor (T26) is a written limit.

**D311 (26/12/2026, T201)**: the company can leave with everything, alone, and the support comes in only by invitation. The gérant (never a right that can be given) takes every list in Excel and every file in one download made while it is sent and never kept on the server; a file of the project says for each table of the database where it goes or why it stays. The support has no account: a code for 2, 4, 8 or 24 hours, the eyes of one role, reading only, no file; what was read is shown to the gérant, and the end is checked at each page. Nothing is deleted; how long the data of a company that left must stay is question Y-15.

**D312 (26/12/2026, T207)**: a company starts with a simple menu. Each place shows the pages of the first weeks (money, what waits for a decision, the voices and requests of the chantier, orders, deliveries, invoices); the others wait under « Plus ». Nothing is removed and no right changes. One press on « Mise en route » shows every page as before, for the whole company. Chosen by Claude at the request of the owner (« always take the best »); to undo it: the same press.

**D313 (26/12/2026, T214 to T218)**: « Pointage » is the sheets of the day read by month, never a second sheet. The names of our own employees stay off until the gérant switches them on (OM1: « only if the company asks », after the declaration of personal data); a name and a trade only, never an identity number, a phone, a photo, a position or a wage, never the people of a subcontractor. The names make the numbers by trade: nobody types both. HYDRA counts days and hours, it does not calculate a pay or an overtime.

**D314 (26/12/2026, T228, T234, T235)**: « La semaine » is one page per chantier and per week, not a planning: works, who, days, what is missing. What can stop the work is read from the module that holds it, never typed again. Who leads the team answers with one touch; a work not done has a cause from the list of the company. The count is of works, never a mark for a person. Chosen by Claude at the request of the owner.

**D315 (26/12/2026, T229)**: a decision of a meeting is a task of « Signalements », not a new kind of record: the person finds it in their own list, and the meeting reads its state. Only somebody without an account is closed on the page of the meeting. Chosen by Claude at the request of the owner.

**D316 (26/12/2026, T236)**: the end of a chantier is a list read from what exists, never a new file to fill. A person says three facts only (réception provisoire, délai de garantie, réception définitive); the delay of the guarantee is asked from the market, never given by HYDRA.

**D317 (26/12/2026, T237)**: a material shown to the client and not accepted is said before the order goes, never refused by HYDRA alone: the company chooses. A material that nobody listed is not said, because only the market says what must be shown.

**D318 (26/12/2026, T238)**: the papers that end are one list, but a caution and the guarantee of a subcontractor stay in their own page and are only read there: one fact, one place. HYDRA says no legal length for a paper, the day is copied from the paper.

**D319 (26/12/2026, T230)**: Arabic is a second word under the French one, by choice and by device, never a second version of a page: one button has one name for everybody. A word nobody translated stays in French.

**D320 (27/12/2026, T242, T243)**: one box searches everything, and each kind of record asks the right of its own list: the search never opens wider than the pages. No amount is written in a result.

**D321 (27/12/2026, T244)**: « À la fin » is a rule of three on the margin of today, always called a forecast, silent when less than a tenth is billed. HYDRA does not guess; the conducteur knows if the hard part is before or behind.

**D322 (27/12/2026, T145)**: the material not laid on a day is stores + hands − laid, at the last known price, with what is not known said on the line. The accountant keeps the choice of the method (Y-16).

**D323 (27/12/2026, T246)**: a line that speaks of a paper holds the paper: one file, the last one, read with the right of the line and not of the folder. No second place where papers live: it is a document of the chantier.

**D324 (27/12/2026, T239)**: the file for the client is read before it is downloaded, and HYDRA never sends it. It holds what is good and accepted; what is missing is said, never hidden.

**D325 (27/12/2026, T245)**: the report of the month counts only accepted quantities and says how many wait; it holds no amount and no name of a worker. A test not conform stays in it.

**D326 (27/12/2026, T247)**: suppliers are shown by facts (late, refused, dearer) and never by a mark; an order without a promised day is not judged, and it is said.

**D327 (27/12/2026, T240)**: a price elsewhere is shown only for the same words and the same unit, with its quantity and its day; no calculation uses it.

**D328 (27/12/2026, T248)**: a word the company wrote itself is never translated: only the words HYDRA brings have an Arabic one.

**D329 (27/12/2026, T249)**: the evening report stores nothing and shows no amount; a chantier without news is said. HYDRA sends nothing: a person copies the text.

**D330 (27/12/2026, T250, T251)**: the map is our own component, without a library. The streets of OpenStreetMap are off until the gérant switches them on. A message on the map is a ticket.

**D331 (27/12/2026, asked by the owner: « 20 m is fine, exact when we make the paper », T252, T253)**: T89 and T90 are no longer waited for; a light version of the lines is built. **What is « environ » is never read by an amount, an attachement, a décompte, the stock or a cost.**

**D332 (27/12/2026, T254)**: a real measure is a normal entry of the site, to check. The same part of the same step is never measured twice.

**D333 (27/12/2026, T255)**: the pieces of a structure are calculated once from its dimensions, then the plan is right: everything stays editable.

**D334 (27/12/2026, T256, T257, T258)**: before the concrete, the photo of the steel or a reason; the level under poured or a reason. Days of stock only after exits on three days. Three alerts at most for one chantier.

**D335 (27/12/2026, T265)**: a step said done says the work before it too, in the same metres; the person can untick it. A test is asked, never deduced. The company writes the order and the nature of its steps (work, test, covers).

**D336 (27/12/2026, T266)**: jumping is allowed. The hole is kept with its reason and said in « Ce soir » after a number of days that the company chooses (10). It never stops the work.

**D337 (27/12/2026, T267 to T270)**: a problem is a ticket with a place and a kind, not a second system. The time is counted by HYDRA; the hours lost and the cost are written by a person, empty is « nobody knows ». The cost enters no account. Numbers are counted for a kind of problem and a chantier, never for a person or a subcontractor.

**D338 (27/12/2026, T271)**: a difficult place is said before the work arrives, with what must be ready. The warning is the distance divided by the metres of a day of work, both written on the page.

**D339 (27/12/2026, T272)**: before a step that covers, HYDRA says which metres have no test and no photo. The company chooses: nothing, a word, or a reason. Never a block.

**D340 (27/12/2026, T274, T275)**: the map shows layers and groups what is nearer than a finger; no library, no real-time position of a person. « Ce soir » has the map of all the chantiers.

**D341 (27/12/2026, T276)**: the owner leaves his voice on the map. It is a ticket with a sound; « écouté par » is written when it is played, and means only that. The sound goes with the delay of the company.

**D342 (27/12/2026, T259)**: without network the phone warns and never asks a reason: a question that blocks in a trench is answered with anything. The missing reason is written as missing. What is said on the phone is « seen », never a quantity to pay.

**D343 (27/12/2026, T277)**: a problem or a difficult place is on one line or on one piece. For a piece the warning looks at the level under, because a reservoir has no metres a day.

**D344 (27/12/2026, T285, T286)**: a validated attachement and an issued décompte keep the list of the accepted entries behind them, fixed that day. The quantity stays the one a person typed. An entry is in one paper of the subcontractor and in one of the client.

**D345 (27/12/2026, T287)**: a correction accepted after a paper is signed goes in the next paper, in words, and the old one does not change. What no entry proves is said and blocks nothing new.

**D346 (27/12/2026, T288)**: « Le dossier » joins the subcontractor and the client by the entries of the site that both papers hold, never by comparing amounts.

**D347 (27/12/2026, T289)**: no new page « À traiter »: « Mes actions » is the one inbox and receives the problems. The registers of voices, requests and problems go under « Plus » in the simple menu.

**D254 (24/12/2026, owner's yes to small fixes before the trial, recommended option taken, T127)**: on the phone of the site, the act done most is first and wide, everything else stays one press away; every form of the site has the same panel, photo button,
save button over the whole width and sentences in French; a form says what is missing when it is pressed, instead of a grey button. « Recevoir » is one press and proposes what is left of the order. In the browser nothing is promised without network: the application of the
phone will do it. `docs/modules/purchase/receptions.md` RC5 to RC8, `docs/modules/field/README.md`.

**D261 (24/12/2026, owner's yes to « the five small steps », T138)**: before the trial the site gets small corrections only, no new design: an error stays until it is closed or corrected, shared pieces, home with pictures, tabs of Chantiers in groups, old green pages in the common look. HYDRA stays on PrimeNG 21, its themes 2 and PrimeIcons 7, the last free versions; the next ones ask for a key and have conditions of size. A guard refuses them; to change, the owner decides.

**D268 (24/12/2026, owner's yes to step 1 of the money plan, T148)**: a photographed invoice or delivery note is never only filed: it becomes a draft invoice or a receipt, joins one already typed, or is refused. Every employee may hand one in (`PAPER_SEND`), without seeing an amount. A cancelled invoice gives its paper back. `docs/modules/field/papiers.md`. D266 and D267 are on branch `docs/design-plan`.

**D217 (23/12/2026, recommended option taken, default of `52` U-04, T65)**: (a) the client bills enter the forecast by themselves, at the date a person said, else last filing + the real delay of this client;
never at the delay of the contract; (b) money without a date is in no week: it is a list with its total and its reasons; (c) an entry whose date is passed is not counted any more, because it did not arrive;
(d) the retention is expected 4 months after the final acceptance (décret 2014-1039, art. 111) and its receipt pays no bill; (e) of a caution, only the blocked money is an entry. Rules AA1 to AA11:
`docs/modules/market/argent-attendu.md`.

**D216 (23/12/2026, recommended option taken, T85)**: (a) the first rate stays on the market or contract and is locked as before; a new legal rate is a dated line of the company, applied to the records a person ticked; (b) the last day of the period decides the rate of a décompte or attachement, so a change starts the day after the last paper already made; (c) a mixed period is not cut by HYDRA: it is said, and the person makes two papers; (d) only TVA, client RS and client retenue de TVA are dated; RG, advance and caution come from each contract. Spec `docs/modules/platform/taux-dates.md`. The accountant confirms the rates and whether RS follows the day of the payment (`52` H-15).

**D214 (23/12/2026, recommended option taken, T62)**: the page of a chantier says what is still missing for right figures (fiche, responsable, visas, bordereau, marché, situations de départ, caisse), only to who may
complete it. Read from the records, never ticked by hand; « pas nécessaire » needs a name and a reason; nothing is blocked. `docs/modules/project/dossier-de-depart.md`.

**D213 (23/12/2026, recommended option taken, T88)**: (a) an issued décompte gets dates (filed, sent back, accepted, sent for payment), which change no amount; (b) the money of the client goes to the oldest
debt first, advance included, calculated each time and stored nowhere; a person may say which bill a receipt pays, and that comes first; (c) the real delay of a client is the median of his last five paid
bills, from the last filing to the full payment; without a dated paid bill it is « inconnu », never guessed (default of `52` U-04); (d) late is said, never blocking, by two delays per market (8 and 45 days
of the décret 2014-1039 by default). Rules CB1 to CB10: `docs/modules/market/vie-du-decompte.md`.

**D212 (23/12/2026, recommended option taken, T79)**: orders, invoices, third parties, chantiers and users are saved only over the state the person read, taken from the history of the database (no new
column); a refusal says who, when and what; deciding (confirm, validate) counts as saving; no « save anyway ». Rules CO1 to CO7: `docs/core/CHANGED-BY-OTHER.md`.

**D211 (23/12/2026, recommended option taken, T83)**: who may open a page may read its history, with no new right, and never sees there what the page hides (a price, a RIB). One save is one entry; every field has its
French word or is not shown. Not chosen: a separate right « see the history » (one more thing to grant, and the people who ask the question are those who use the page); undoing from the history (a correction is made
on the page and leaves its own entry). Rules HI1 to HI8 in `docs/modules/platform/historique.md`.

**D210 (23/12/2026, recommended option taken, default of `52` U-05, T87)**: (a) an article of the bordereau has one identity, `project_article`, shared by bordereau, market, costs, site entries and
subcontract; its words are what a version says of it; (b) same writing = same article; any other likeness is proposed by a named rule and answered by a person, never merged alone; (c) activation waits
only for a proposal about an article already used; (d) an article gone from the bordereau keeps its history. Rules AR1 to AR9: `docs/modules/project/identite-article.md`.

**D209 (23/12/2026, recommended option taken, T61)**: the Monday report leaves by e-mail with its PDF, off by default, only to the persons the gérant names among those who may see the company money. The amounts
stay in the PDF. Not chosen: sending it to everybody with the right (the gérant would not know who holds a copy). Rules MR1 to MR6 in `docs/modules/platform/mail-du-matin.md` §4.

**D208 (23/12/2026, recommended option taken, T81)**: HYDRA has one clock. Its first job is an e-mail each morning with what waits for each person: off until the gérant turns it on, at most one per person and
day, no amount and no name in it, never on Sunday; each person can stop it. Not chosen: a message at each event (too many), phone alerts (later). Rules MM1 to MM10 in `docs/modules/platform/mail-du-matin.md`.

**D207 (22/12/2026, recommended option taken, T24d)**: one more money alert, `SUB_ADVANCE`: a subcontractor paid ahead of his work above the cap of his contract. Orange, followed by finance, no limit
to set (the cap is in the contract), switched off or postponed like the others. It warns, it blocks nothing.

**D206 (22/12/2026, owner's yes for this menu, T76)**: who works on site has a menu of five pages: Accueil, Mes saisies, Ma caisse, Problèmes, Chantier. Chosen by rights, never by a role name; a storekeeper
keeps Stock. No right changes, and « Ctrl K » finds every page as before. Rules: `docs/core/FRONT-V2.md` §3.

**D205 (22/12/2026, recommended option taken, T75)**: « Tiers » shows « Factures à payer » for each party, the largest first, the same amount as « À payer »; without the right of « À payer »
the column is absent. Rules TI1 to TI4: `docs/modules/cash/tiers.md`.

**D204 (22/12/2026, recommended option taken, T74)**: « Réceptions » begins with the orders that should have arrived, one press to receive; the list has the shared filters and Excel, without
any price. Rules RC1 to RC4: `docs/modules/purchase/receptions.md`.

**D203 (22/12/2026, recommended option taken, T73)**: the list « Chantiers » shows what is wrong on each one and puts those first, closed ones last. The table and the cards become the one
shared list. Rule PC7: `docs/modules/project/page-du-chantier.md`.

**D202 (22/12/2026, recommended option taken, T72)**: the page of a chantier opens on its progress (time gone, works billed, articles started: three facts, never one mark), its problems
(with the list of what was checked) and its money; the folders are a tab. Rules PC1 to PC6: `docs/modules/project/page-du-chantier.md`.

**D201 (22/12/2026, recommended option taken, T71)**: the money form opens above any page; after sending, HYDRA says where the money went, never a balance; an order, an invoice and an
operation show the same chain up to the bank, and a step that the person may not open is absent. Rules CH1 to CH6: `docs/modules/cash/chaine.md`.

**D200 (22/12/2026, recommended option taken, T70, screen only)**: every shared list has one line of filters: search, the states as buttons when there are six or fewer, « Filtres » for
the rest. A state without a line is hidden when the list knows its counts. On a phone a row is a card of four lines at most; nothing is lost, « Tout voir » opens the rest.

**D199 (22/12/2026, recommended option taken, T69)**: a payment or an order is approved or refused in the line. Several payments at once only when each has its paper and nothing to check, one
visa is enough, and the amount is not above the limit of one person (`cash_self_post_limit`). Every check of the approval stays as it was. Rules DL1 to DL7:
`docs/modules/process/decider-dans-la-ligne.md`.

**D198 (22/12/2026, recommended option taken, T68)**: the holder of a box reads its lines on « Ma caisse », for that box only, without the right `CASH_READ`; the other account of
a transfer is not named; nothing is shown before a count that is due (D154). Saying « Reçu » and counting keep the right they ask for today. Rules MC1 to MC6:
`docs/modules/field/ma-caisse.md`.

**D197 (22/12/2026, recommended option taken, T58)**: the 17 pages of « Argent » are in three groups by moment: **Chaque jour**, **Contrôler**, **Décider**. Nothing is hidden
under « Plus », no page disappears, no address or right changes. The list is in `docs/core/FRONT-V2.md` §3.

**D196 (22/12/2026, recommended options taken, T60)**: « Qui bloque quoi » (a) is for the gérant only in the first version; (b) a bank operation to check or approve is late
after 2 days, a refused payment or order after 7 days, in « Mes actions » too; (c) for work given by a right, a colleague is asked before the gérant; (d) it names facts, never
a score. Rules QB1 to QB8: `docs/modules/process/qui-bloque.md`.

**D195 (22/12/2026, recommended option taken, T56)**: (a) the holder of a box reads on the home page what is still to justify, which is the balance of the box, without
the right `CASH_READ` and for that box only; (b) it stays hidden while the holder must count it (D154); (c) an advance given to a person without a box is not shown there: a
name is not a sure link between a third party and an account. Rules MA1 to MA6: `docs/modules/field/mes-tickets.md`.

**D190 (22/12/2026, recommended option taken, as the owner asked; starting position, T55)**: (a) a contract or a market already running is entered once, as its last
paper: the attachement (décompte) n°k already validated, with the money already paid or received; the past is not typed bon by bon; (b) one day cuts the money in two: what is
dated up to that day and was already in HYDRA is inside, all the rest counts, and what comes later with an older date is said; (c) after the next document only the money amounts
change, with a written reason; (d) the margin of the chantier starts after that day. Rules SD1–SD12: `docs/modules/subcontract/situation-de-depart.md`.

**D191 (22/12/2026, recommended option taken, as the owner asked; payment source, T57)**: (a) HYDRA finds by itself the document each payment pays (invoice, cash ticket, account of
the subcontractor, delivery note, order, added paper); (b) without one it asks for a reason, one click, before or after the payment, and never blocks; (c) one figure per month: the share of
the money paid with a document, a reason not counting as one; (d) the signed bon and the bank line prove the payment, not the debt: they are not a source. Rules PS1–PS8:
`docs/modules/cash/source-du-paiement.md`.

**D178 (22/12/2026, recommended option taken, as the owner asked; T37 A6)**: a corrected « bon pour paiement » is a new bon that names the old one, its amount and why
(`docs/modules/cash/bon-remplace.md`). Not a « version 2 » of the same number: two papers with one number would both look valid. The reason is never typed again: it is the one of
the refusal or of the « contre-passation ».

**D177 (22/12/2026, recommended option taken, as the owner asked; account with the main contractor, T26, spec only)**: (a) it is a second kind of client market (« Par un titulaire »), not a
new module: the works are counted once; (b) our sale is calculated from the share, the guarantee and the taxes of the contract; (c) what he takes off is subtracted only once accepted, and a supply is
proved by a delivery; (d) each statement received is a version, compared with ours and with the one before. Rules TL1–TL11: `docs/modules/market/titulaire.md`.

**D173 (22/12/2026, recommended option taken, as the owner asked: « make the 6 steps automatically and always take best action as expert »; delivery notes on a
payment, T37 A4)**: (a) a payment for materials or machine days without an invoice gives the delivery number, or why there is none; (b) a double payment is searched by
delivery number, the amount only when a number is missing; (c) said to who asks and to who approves, never blocked. Rules BL1–BL6: `docs/modules/cash/bon-de-livraison.md`.
**D182 (22/12/2026, recommended option taken, as the owner asked: « do the 6 next steps automatically and always as expert take best recommendation »; delivery number on
tickets and bank payments, T37 A4 second part)**: (a) the number is asked on the material and machine tickets of a relevé, and on a payment created from a bank line once its
supplier is chosen; never required there; (b) the name written on a ticket is compared only when exactly one third party has it, otherwise the screen says it is not compared;
(c) said, never blocked. Rules BL7–BL9: `docs/modules/cash/bon-de-livraison.md`.
**D164 (21/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; cash batch, T25)**:
(a) the tickets of a cash box are checked together in a « relevé de caisse » (`/tresorerie/releves`): one relevé per box and per chantier, the pending « Bons de caisse »
of the holder enter by themselves, paper tickets are typed with one photo of the stack; (b) each line is retained, reduced or refused with a reason; a ticket above the
company cap (`company_profile.cash_ticket_cap`, default 500 TND, `52` F-10) never enters a relevé; (c) the validation is all or nothing, by a second person (not the
holder, not who typed; the gérant may, logged): one `REAL` payment per retained line, posted at once, the relevé being its visa; refused terrain tickets are refused with
the reason; (d) the refill is one internal transfer of the retained total to the millime, from the usual account, sent at once when the self-post limit allows (else it
waits for a second person); the box must hold the money (no negative box); (e) an advance is a payment of type « Avance à justifier » to a person; « Avances ouvertes »
shows given − returned − justified per person, late after the A12 days; a relevé of the person justifies it (IN `ADVANCE` + OUT `REAL` in the box); (f) a terrain ticket
in a relevé being prepared cannot be accepted alone; a validated relevé is frozen (trigger). Spec `docs/modules/cash/caisse-chantier.md` CB1–CB12.
**D171 (22/12/2026, recommended option taken, as the owner asked: « make the 6 steps automatically and always take best action as expert »; deliveries without a
price, T37 A8)**: (a) « À valoriser » lists what is delivered, without an ordered price and not invoiced; (b) a person may write the price told by the supplier, 0 =
free; (c) this price moves no stock, debt or cost, the invoice decides; (d) the last known price is shown and copied only by a tap. Rules AV1–AV5: `docs/modules/purchase/a-valoriser.md`.
**D168 (22/12/2026, recommended option taken, as the owner asked: « make the 3 next steps automatically and take best recommendation as expert »; client quantity
checks, T40)**: (a) client cumul above the market quantity = « À vérifier », above 110 % = « Urgent », total above the market HT = « À vérifier » (avenant); (b) client
cumul above the quantity **accepted** on site by more than 5 % = « À vérifier » (5 % until `52` J-05 is answered); (c) nothing entered on site is said, never read as
in order; (d) said, never blocking, one line on the home page of who may write the market; (e) never in the Excel of the décompte. Spec `docs/modules/market/spec.md` MK8–MK10.
**D172 (22/12/2026, recommended option taken, as the owner asked: « make the 6 steps automatically and always take best action as expert »; one price per supplier
and article, T37 A9)**: (a) the order form asks the supplier and the prices, a missing one is said, not blocking; (b) the price in force comes from confirmed orders and
validated invoices, no price list to maintain; (c) another price is said with its document, date and gap, to who writes and to who confirms. Rules PF1–PF5:
`docs/modules/purchase/prix-fournisseur.md`.
**D183 (22/12/2026, recommended option taken, as the owner asked: « do the 6 next steps automatically and always as expert take best recommendation »; deliveries without a
price on the home page, T37 A8)**: (a) one line on the home page of who may write a price, same number as the list, never late; (b) « À valoriser » and the order form read the
known price from one query, with one rule: the price in force on the day. Rules AV5, AV6: `docs/modules/purchase/a-valoriser.md`.
**D167 (22/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; client market, T27)**:
(a) one market per chantier and client, its prices read from the active bordereau (an article is keyed by n° + designation, so an avenant keeps its cumul); (b) a
décompte holds the quantities **of the period**, the cumul is calculated, over the market is said (« avenant à prévoir ») and a negative cumul refused; (c) lines A–J:
A travaux cumulés HT, B = A of the previous décompte, C = A − B, D TVA, E = C + D, F retenue de garantie (on E or C), G advance repaid (rate × C, never more than what is
left), H retenue à la source on E, I retenue de TVA on D, J net = E − F − G − H − I; each line rounded to the millime; (d) an issued décompte is frozen (trigger), and
the client, rates and advance lock with it; (e) dû par le client = advance + Σ J; reste à encaisser = dû − money in (read from the ledger: IN, posted, same client and
chantier); « Reçu en plus » when negative; (f) no invoice is made from a payment. Rates of H and I to confirm by the accountant (`52` K-02). Spec `docs/modules/market/spec.md` MK1–MK7.
**D169 (22/12/2026, recommended option taken, as the owner asked: « make the 3 next steps automatically and take best recommendation as expert »; margin and client
debt on the dashboards, T43)**: (a) « On nous doit » = sum of the positive « Reste à encaisser »; (b) margin = works billed HT − costs HT dated up to the last issued
décompte, later costs written beside; (c) it always says its day and that it knows only the entered costs; (d) never « bénéfice ». Rules TB10, TB11: `docs/modules/cash/tableaux-de-bord.md`.
**D163 (21/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; subcontractor account, T24)**:
(a) one contract per sous-traitant and chantier, with priced lines (HT + TVA or TTC); terms locked once an attachement is validated; (b) an attachement holds the
quantities **of the period**, the cumul is calculated, over the contract is said (orange) and a negative cumul refused; (c) reste à payer = travaux (TTC) − retenue
(5 % by default, 0 after réception) − fourni par nous − payé à sa place − déjà payé − bons en circuit; payments are read from the money ledger (party + chantier), never
typed twice; (d) what we gave him (stock exit priced at the last order price, or a payment to someone else) is never deducted alone: « Déduire », « Offert » or
« À décider »; (e) money paid ahead is an advance: orange within the cap (10 % of the contract by default), red « Trop payé » above, no new bon either way; (f) « Faire le
bon » opens the money form filled with the reste and the label « Situation n°k »; a relevé PDF gives the same numbers. Rules ST1–ST12: `docs/modules/subcontract/spec.md`.

**D162 (21/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; forecast, T31)**:
(a) « Prévision » is a tab of « Argent » (`/tresorerie/prevision`, `BANK_READ`): 13 weeks Monday to Sunday, week 1 = this week from today; the start is today's money
(banks + boxes + road, dated today or before); (b) the lines are read, never typed twice: invoices left to pay at their due date (none: invoice date + 30 days, « échéance
supposée »), payments waiting for their visa, operations posted with a later date, the tax calendar, and lines typed by a person (client money at the date she expects,
salaries monthly); the past goes to week 1, marked; (c) the tax calendar is a company setting with proposed dates to confirm (`52` K-09); an empty amount counts 0 and is said;
(d) point bas = the lowest end of week, compared with the sum of the account minimums: red below, orange within one average week of exits; (e) alerts `FORECAST_LOW`
(doc 50 A1, only with a minimum, not beside `LOW`) and `TAX_DUE` (A13, 7 days, only once the company saved its calendar); (f) the dashboard shows the point bas as its sixth
figure and the Monday PDF the 13 ends of week. Rules PV1–PV10: `docs/modules/cash/prevision-13-semaines.md`.

**D161 (20/12/2026, recommended option taken, as the owner asked: « make the steps automatically and always take the best recommendation »; dashboards, T30)**:
(a) the company dashboard is the 2nd tab of « Accueil » (`/tableau-de-bord`, `BANK_READ`), the home page « À faire » stays first (D155); a chantier has its own
dashboard (`/projects/:id/tableau`), each figure only with its right; (b) a sentence built by written rules comes before at most six figures, each with its date and
one click to the page that gives the same amount; (c) « this month » is compared with the **same days** of the month before; (d) encaissé and payé count only the money
that stays (`REAL`), money that must come back is « avancé », transfers are nothing; « encaissé − payé » is never called a profit, and HT is never subtracted from TTC;
(e) new alert `SITE_CASH` (doc 50 A12), default 20,000 TND, followed by the gérant, set and postponed like the others (D159); (f) the Monday summary is one A4 PDF made
on demand from the same figures; sending it waits for `52` N-05. Rules TB1–TB9: `docs/modules/cash/tableaux-de-bord.md`.

**D180 (22/12/2026, recommended option taken, as the owner asked; paid by a partner, T37 A12)**: a current account (partner or sister company) is a pocket of the same ledger whose balance is a debt; a payment from it is a real cost with the normal approval, giving the money back is a transfer; it never enters banks, boxes, available money, forecast, alerts or counts; the debt is said on its own line. A partner who would owe the company is a warning for the accountant. Spec: `docs/modules/cash/compte-courant.md`.
**D175 (22/12/2026, recommended option taken, as the owner asked: « do the 6 next step automatically and always as expert take best recommendation »; T37 A2)**:
a payment to a person or a supplier who holds an open advance says it, with what stays to pay, to who asks and to who approves; never blocked, never deducted by HYDRA (only the relevé turns
an advance into a cost); not for a subcontractor (ST1). Rules AP1–AP6: `docs/modules/cash/avance-avant-paiement.md`.

**D181 (22/12/2026, recommended option taken, as the owner asked: « do the 6 next step automatically and always as expert take best recommendation »; month close, T38 S3)**:
(a) open gaps of « Deux preuves » warn before the close and do not block, unless the company chose it control by control; (b) the counts and the total are written once at the close and never move,
even when a gap is settled later; (c) they count all the money of the company, whoever closes; who does not see all of it reads the number only. Rule DC7: `docs/modules/check/spec.md`.
**D174 (22/12/2026, recommended option taken, as the owner asked: « make the 6 steps automatically and always take best action as expert »; controls engine, T38)**:
(a) a control compares two **independent** records and shows both; (b) it is calculated at each reading (D159), only decisions and the picture of a closed month are stored; (c) a control is a class of
the code, its settings are data; (d) first controls: subcontractor paid beyond his work, delivery paid twice, large payment seen by one person, advances above a ceiling; (e) module `check`,
apart from `controle`. Rules DC1–DC9: `docs/modules/check/spec.md`.

**D179 (22/12/2026, recommended option taken, as the owner asked; a holder who leaves, T37 A11)**: closing an account first shows the boxes, gaps, tickets and advances the person still holds; a silent closing is refused, cutting the access at once stays possible and is written down; the box stays on the home page until it has a new holder; paying a holder is a warning, not a block, because HYDRA does not know which payment is the last one. Spec: `docs/modules/cash/depart-detenteur.md`.
**D176 (22/12/2026, recommended option taken, as the owner asked; tenders, T36, spec only)**: (a) an offer has its own tables; won, it creates once the chantier, its bordereau and its
market; (b) the Word file is read exactly, what is not sure is a doubt a person confirms; (c) « Prête » is refused while a cause of rejection remains; (d) what remains on a price is shown after
the rabais; (e) not built before the owner says how many tenders a year (M-13). Rules TD1–TD11: `docs/modules/tender/spec.md`.

**D160 (20/12/2026, asked by the owner: « don't use external AI or any model, these money things are maths, we can do them with algorithms »)**:
(a) HYDRA uses **no external AI service and no machine-learning model** for now: no LLM, no OCR, no speech recognition, no learned
prediction, in the backend, the frontend or a script; (b) every money result, control, match, alert and suggestion is a **deterministic
algorithm**: exact arithmetic, written rules, counts of past choices; the same data always gives the same result, and HYDRA names the rule
that produced it; (c) a paper or a photo is **attached** as proof, never read by a machine (a QR code or a barcode is exact data, not a model: HYDRA may decode it, as for the El Fatoora reference of `45` A2); HYDRA pre-fills from what it already knows
(order, delivery, supplier habits, D156 (b)) and reads exactly only **structured files** (bank Excel/CSV/MT940, El Fatoora TEIF XML);
(d) set aside until a new decision: OCR of invoices and scanned bons (`45` A3, `32` F12), « suggestion par lecture » (`46` §2.3),
voice turned into data (`38` I-12, Q43); voice notes and photos stay as files; (e) lifting this needs a new written decision of the owner,
with where the data goes. Rule AI-17 in `docs/AI-RULES.md`. All open questions to the owner: `52-QUESTIONS-GERANT-PAR-CATEGORIE.md`.

**D159 (20/12/2026, recommended option taken, as the owner asked; « État des comptes », branch `feature/m2-accounts-alerts`)**: (a) an alert is calculated each time, never stored: repaired = gone;
(b) one responsible person and one action per alert; the home page shows it to that person, and the red ones to the gérant too; (c) the difference with the bank is cut into « not seen », « to explain » and
« without explanation », and only the last part is an alert; (d) an alert is postponed with a date (60 days at most) and a reason, never deleted, and comes back before the date when the amount gets worse;
(e) every limit has a default and changes per company; no minimum = no minimum alert; (f) the cash limit warns in the form before the payment and does not block. The defaults (15 days for a statement,
5 working days, 7 days, 30 days, 5,000 TND) wait for the answers to `52` (§0 Q6, E-01, E-02, F-03, N-01). Rules AL1–AL8: `docs/modules/cash/etat-comptes-alertes.md`.

**D158 (20/12/2026, recommended option taken, as the owner asked; « Où va l'argent », branch `feature/m1-money-tree`)**: (a) the tree, the lines, the Excel file and the totals read **one view**, `money_flow`;
(b) start + entries − exits is compared with the accounts and the money on the road, computed apart, and a difference is shown in red: a report that hides its own error is worse than no report;
(c) a transfer is never an exit, and money that must come back (advance, caution, loan) is apart from expenses; (d) « proven » for a bank account means **seen on the statement**, a paper is not
enough; (e) a payment for two chantiers is cut by its invoices, then by its cost key; (f) a person who sees a part of the money sees no balance, and the page says so; (g) the path of a payment shows
only links that exist: for a cash box the notes are mixed and HYDRA says it. Rules MT1–MT9: `docs/modules/cash/ou-va-argent.md`.

**D157 (20/12/2026, recommended option taken, as the owner asked; invoice against delivery, branch `feature/c1-invoice-match`)**: (a) an invoice is compared with what was **received** and with the price
of the order, per order line, all validated invoices together, before it is validated; (b) a quantity above the received one is always a gap; a price is a gap above 1 % **or** 50 TND per line,
whichever comes first, because a percentage alone lets large lines pass and an amount alone stops small ones; a total HT that differs from its lines by more than 5 TND is a gap; (c) the company
chooses: show only, **ask for a reason (default)**, or block. In « block » only the gérant validates, with a reason. The default does not block, because a wrong block stops a real payment while a
written reason is read by the payer and stays in the history; (d) the reason is shown in the payment form and on the payment; (e) HYDRA fills the lines (received, not invoiced yet) but **never** the total
of the paper, otherwise the comparison would compare HYDRA with itself; (f) an invoice without an order passes, with a notice when the same supplier has an order received and not invoiced.

**D156 (20/12/2026, recommended option taken, as the owner asked; one money form, branch `feature/front-v2-money-form`)**: (a) one form for Payer, Encaisser and Transférer, also from an
invoice; it writes nothing itself and calls the services that already write the money; (b) rule of the sure value: a value comes from a document, or is a habit shown with its origin, or is only a
suggestion to click; amount and chantier stay empty without a document; (c) the consequences are shown **before** sending and asked to the same rules that apply at sending; a possible double payment
(same beneficiary, same amount, 7 days) warns and never blocks; (d) one key per sending: a double click or a lost answer never pays twice; (e) a refused payment, or a draft, is given up by its author
or the gérant (DRAFT → VOID, kept in the history, possible even in a closed month because no money moved); sending it again makes a new request and gives up the old one in the same
transaction. This replaces D155 (c), second sentence. Rules T31–T33 of `docs/modules/tresorerie.md`.

**D155 (20/12/2026, plan approved by the owner; home page, branch `feature/front-v2-home`)**: (a) one definition of « what waits for me » (`MyActionsSql`), read by the bell,
« Mes actions » and the home page; (b) a number on the home page is the total of the list it opens; (c) a refused payment or order comes back to its author only. A refused payment is sent again
as a **new** payment, so its line leaves when the author makes a new one for the same beneficiary and chantier, and after 30 days in any case (a draft cannot be cancelled today; to redo in T21);
(d) a delivery is expected until the received quantities are complete, not until the order is closed by hand; (e) a list opens on the person's work through the menu link, visible and removable;
(f) the total of the boxes is hidden from who must count one first, as its balance is (D154).

**D154 (20/12/2026, plan approved by the owner; V1.10, branch `feature/v1-10-before-trial`)**: (a) one bank line may be linked to several payments now, not later:
without it the warning against double entry has no way out and people create the double to close the month; (b) « Créer l'opération » is refused while
operations already entered make the amount, unless the person confirms (logged); (c) an operation absent from the statements warns and never blocks; (d) a
month closes only when it is over, the gérant may force it with a reason; (e) the balance is hidden from who must count: the holder when the count is due,
the appointed person for a surprise count, never the holder in that case because it would give the surprise away. Rules T27–T30 of `docs/modules/tresorerie.md`.

**D152 (20/12/2026, approved by the owner; asked how stock, subcontractors, décompte, bank and cash box work together)**: (a) an invoice is validated against a proof (delivery, days worked, measured work) and closed by a second one
(bank line, or signed receipt and cash count); (b) one calculated account per subcontractor: work, less guarantee, material given, bills paid
for them, advances and payments; what is left becomes the bon; (c) the same calculation, reversed, is the account with the main contractor;
(d) HYDRA never deducts alone: the contract says « deducted » or « offered »; (e) small cash tickets are checked as one batch, without a bon;
(f) order T17, T23, then T24 to T27. Study: `docs/plan-metier/49-UNE-SEULE-CHAINE-COMMANDE-STOCK-ST-DECOMPTE-BANQUE-CAISSE.md`.

**D153 (20/12/2026, approved by the owner; asked to see where money goes, dashboards, warnings per bank)**: (a) one new screen, a tree that reads like
Excel, « Où va l'argent », with four ready views; no flow diagram at first; (b) transfers and money that must come back are never shown as a cost; (c) three short
dashboards (company, chantier, account), at most six figures, each with its date and its lines; (d) alerts are computed, not stored: one person, one action, five at most
on the home page; (e) « encaissé − payé » is shown now, « marge » only after the client décomptes (T27); (f) no screen keeps its own total: all read the same view.
Study: `50`. Questions: `51`. Order: T28 → T29 → T30 → T31, after T17 and T18.

**D151 (18/12/2026, proposed by Claude when the owner asked for a new design of all screens; waits for the owner's approval)**:
(a) the menu is six places at most, built from permissions, pages become tabs; (b) rights per job are put in place before any new screen
(`docs/core/ACCESS-MATRIX.md`); (c) purchase orders, invoices and bank accounts get their own rights, separate from stock and cash
boxes; (d) one form for all money, where HYDRA writes only sure values and suggests the rest; (e) V1.10 closes the gaps of
`docs/modules/cash/QUI-FAIT-FOI.md` §4 before the trial month; (f) Angular and PrimeNG go to 21, not 22: PrimeNG 22 changed its licence;
(g) the trial month starts after the new form, so people learn one form only. Plan and order: `docs/core/FRONT-V2.md`.

**D150 (18/12/2026, V1.9, branch `feature/v1-9-bon-paiement`; plan approved by the owner, point e asked by the owner)**: (a) HYDRA
makes the « bon pour paiement »: one series per company and year (D136), the project is written on the bon; (b) the number is given
when the request is sent, so it is on the paper before the signatures; a refused bon keeps it; (c) the bon is not a second payment:
no amount is copied (D143 d); (d) the old paper number stays possible, « N° du carnet papier »; (e) payment modes, their fields,
their proof and the look of the bon belong to each company, with ready-made defaults. Limit chosen on purpose: settings, not a
free form builder, and six fixed families underneath, because the controls, the RIB and the bank matching must mean the same thing
in every company; (f) one PDF library (OpenPDF 3.0.8, LGPL / MPL) and the free DejaVu font, for French and Arabic names.

**D149 (18/12/2026, documents, branch `chore/docs-one-path`; proposed by Claude when the owner asked to fix the documents, the
owner can change it)**: two rules disagreed and are settled. (a) Code folders: one sub-package per subject with short
`…Controller`, `…Service`, `…Query`, `…Rules` classes, as in `cash/bank/`; it replaces `api / application / domain / infra`,
used by no module. (b) Module documents: one folder `docs/modules/<module>/` with a `README.md` (start page) and a `spec.md` for a
new module; it replaces `docs/plan-metier/modules/`.

**D148 (18/12/2026, V1.8, branch `feature/v1-8-field-entries`; same condition as D144)**: (a) one inbox with three kinds
(delivery, work, cash voucher), decided once; accepting calls the receipt or the payment service, nothing is copied; (b) a
voucher accepted is a payment **waiting for its visa**: the check of the paper does not replace the approval of the money;
(c) the quantity received is never prefilled from the order, or one click would put the whole order in stock; (d) in a small
company the same person may enter and check, it is written on the page; (e) warnings never block; (f) a refused entry or a
quantity is corrected by a new entry, a receipt or a payment on its own page. Module fiche: `docs/modules/saisies-terrain.md`.

**D147 (18/12/2026, V1.7, branch `feature/v1-7-couts-par-lot`; same condition as D144)**: (a) the key sits on the document, cut in
percentages, not on each line: one choice for the usual invoice, shares for the others; (b) the price of the bordereau is
shown as « Marché (prix de vente) », never as a budget: HYDRA has no cost budget before the sub-detail; (c) a missing key
never blocks an approval or a payment, it is a warning before the month is closed; (d) a key may be corrected after the
close, because no money moves; (e) a chantier without bordereau needs only the nature, so a small company types nothing
more. Module fiche: `docs/modules/couts.md`.

**D146 (18/12/2026, V1.6, branch `feature/v1-6-month-review`; same condition as D144)**: (a) `44` §6.3 without the parts that do
not exist yet (green lane, sampling, certified signature); (b) warnings never block, so a small company closes its month
knowing what is missing; (c) overrides are read from the log, by the day they were done, and shown for the company only;
(d) the pack is an Excel file, read again at each export and not frozen at the close: a frozen signed pack comes with the
signature (`16`).

**D145 (18/12/2026, V1.5, branch `feature/v1-5-supplier-rib`; same condition as D144: the owner was away)**: (a) R9 is built now,
with the field; (b) the approver must say how the RIB was checked, and the screen says not to call the number written in the
message that announces the change; (c) the gérant may approve their own proposal (one-person office), recorded; (d) a transfer
without an approved RIB is a warning by default, a refusal if the company chooses it (existing suppliers have no RIB yet: a
block on day one would stop payments); (e) the approval is its own small flow, not the F7 engine, because F7 needs a
chantier and a third party has none.

**D144 (18/12/2026, V1.4, branch `feature/v1-4-cash-count`; the owner was away and asked for the best recommendation at each
choice, so each point can still be changed)**: (a) the count is blind: HYDRA shows the expected balance only after the count
is saved (the balance stays readable on other pages: the surprise count is the real control); (b) a gap up to a per-company
tolerance, default 1 TND, is a cost at once; above, only the gérant decides (`CASH_GAP_DECIDE`, may be given to a role, never
for one's own box); (c) money owed by a person is an ADVANCE, not a cost; (d) a transfer received in part follows the same
decision, so the missing money always ends in a pocket, a cost or a debt; (e) fixed float and count frequency are optional
per box: a small company that sets nothing is never blocked; (f) a box with money changes holder on a count of the same day,
and the gérant may go on without it, with a reason; (g) a box without a holder still receives money (`47` M7), with a notice.

**D143 (18/12/2026, owner, V1.3, branch `feature/v1-3-invoice-payment`)**: (a) a supplier may be paid without an invoice,
with a reason; the payment stays in « Sans facture » until an invoice is linked; (b) every company has one permanent
« Siège » for office costs (D-IM1 of `46`), seen by the gérant and the people who validate payments, not by site managers;
(c) the same supplier invoice (supplier + number + year) is refused, with a link to the first one; a cancelled invoice
does not count; (d) finance prepares, the gérant approves: the existing payment visa is the voucher, no second object.
The withheld amount (tax, guarantee) is typed, not computed, until the accountant confirms the rules.

## Sources

[TigerBeetle transfers](https://docs.tigerbeetle.com/reference/transfer) ·
[TigerBeetle two-phase](https://docs.tigerbeetle.com/coding/two-phase-transfers/) ·
[Stripe Ledger](https://stripe.dev/blog/ledger-stripe-system-for-tracking-and-validating-money-movement) ·
[Square Books](https://developer.squareup.com/blog/books-an-immutable-double-entry-accounting-database-service/) ·
[Modern Treasury](https://www.moderntreasury.com/journal/enforcing-immutability-in-your-double-entry-ledger) ·
[Airbnb double payments](https://medium.com/airbnb-engineering/avoiding-double-payments-in-a-distributed-payments-system-2981f6b070bb) ·
[Odoo internal transfers](https://www.odoo.com/documentation/18.0/applications/finance/accounting/bank/internal_transfers.html) ·
[Odoo bank reconciliation](https://www.odoo.com/documentation/19.0/applications/finance/accounting/bank/reconciliation.html) ·
[Odoo inalterability](https://www.odoo.com/documentation/18.0/applications/finance/accounting/reporting/data_inalterability.html) ·
[SAP reversal](https://learning.sap.com/learning-journeys/outlining-the-record-to-report-process-in-sap-s-4hana/identifying-how-to-reverse-journal-entries_c7c33143-d978-4dcf-9e36-d598531a44c6) ·
[SAP JVA cash calls](https://help.sap.com/saphelp_sfin100/helpdata/de/44/67d0531d8b4208e10000000a174cb4/content.htm) ·
[Dynamics 365 letters of guarantee](https://learn.microsoft.com/en-us/dynamics365/finance/cash-bank-management/letters-of-guarantee) ·
[Sage Intacct commitments](https://www.intacct.com/ia/docs/en_US/help_action/Construction/commitments/commitments-basics.htm) ·
[Procore pay applications](https://en-gb.support.procore.com/products/online/user-guide/company-level/erp-integrations/general-erp-tutorials/send-subcontractor-invoices-to-erp-integrations-for-accounting-acceptance) ·
[IAS 7](https://www.ifrs.org/content/dam/ifrs/publications/html-standards/english/2026/issued/ias7.html) ·
[IFRS 11](https://www.ifrs.org/content/dam/ifrs/publications/html-standards/english/2026/issued/ifrs11.html) ·
[PCG 58](https://www.dougs.fr/ressources/pcg/classe-5/compte-58/) ·
[BOFiP](https://bofip.impots.gouv.fr/bofip/10691-PGP.html/identifiant=BOI-TVA-DECLA-30-10-30-20251001) ·
[CFMA WIP](https://cafe.cfma.org/blogs/michael-dedo/2026/07/06/how-to-actually-read-a-wip-schedule) ·
[MJCPA on ACFE 2024](https://www.mjcpa.com/the-latest-on-occupational-fraud-in-the-construction-industry/) ·
[GBQ on ERP failures](https://gbq.com/why-erp-implementations-fail-in-construction-how-to-succeed)
