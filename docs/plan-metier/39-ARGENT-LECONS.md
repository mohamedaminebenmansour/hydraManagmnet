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
