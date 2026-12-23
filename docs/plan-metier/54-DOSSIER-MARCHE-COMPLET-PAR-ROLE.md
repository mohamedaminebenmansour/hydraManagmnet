# 54 — A whole public-works file read by role (study E)

_2026-12-23. Study E: the full document folder of one finished public marché (PRJ-B, company SOC-A, public buyer MO-1,
three subcontractors ST-1, ST-2, ST-3). About 230 files: Excel, Word, scanned PDF, photos, plans.
All names are invented, and all amounts are invented or given as ratios. The real file stays in a private study and never comes here.
This adds to `26` and `32`, which had read a similar folder only in part, and to `53`, which compared records on one subcontracted project._

## 1. How the file was read
- Every Excel workbook was dumped cell by cell: values, formulas, hidden rows, numbers typed inside formulas.
- Word documents were extracted as text. Scans went through local OCR; pages in Arabic were read by eye, because the OCR did not read them.
- Four readings, one per area: prices, attachements and décomptes, purchases, cash, stock and machines, contract, administration and tests.
- Every finding was tied to a file and a cell or page. The strongest ones were re-checked by a second reader.

## 2. What the file shows (the pattern)
**The buyer's paper is formal and complete; the contractor's paper is informal and partial.**

| Buyer side (complete) | Contractor side (missing or weak) |
|---|---|
| Contract approved, registered, guarantee in place | No journal de chantier, daily report, pointage, machine hours or fuel log |
| Every ordre de service with a signed receipt | Stop requests with no proof, no end date, often no receipt stamp |
| Signed attachements on paper | Excel copies that differ from the signed paper, and from each other |
| Test lab reports for the old structure | No test PV for the new works, though the tests are already billed |
| — | Sub-contract unsigned; sub-contracting never declared to the buyer |
| — | Bons de commande with no price, supplier or signatory; no BL, no supplier invoice |

When a dispute comes (penalties, overruns, unpaid extra work), the contractor loses, because the proof it needs was never made at the right time.

## 3. Findings (all amounts invented; ratios are real)

### E1 — The délai is lost on paper, not on site
- The marché ran far past its end date. Only one short suspension was granted by OS.
- Five more stop requests had no rain figures, no end date and no answer, and most had no receipt stamp.
- The contract required: a request within 15 days, with proof (a rain or wind threshold); a journal de chantier as the only proof of délais; and reserves on an OS within 15 days. None of these was met.
- Exposure: penalties at 1/1000 per day up to the 5 % cap. Reaching the cap allows résiliation.

### E2 — A design change with no OS and no avenant
- A joint meeting decided to build a new tank inside the old one, and a bureau de contrôle PV asked for a new note de calcul.
- There was no OS, no avenant and no approved note de calcul.
- Result: the last attachement is about 115 % of the marché, with many lines above the marché quantity. The part above 100 % cannot be paid without an avenant.

### E3 — The signed paper is the contract; the Excel is not
- Three different versions of the same décompte were in Excel, and none equalled the signed paper.
- One file named « N°12 » held N°2. Sheets were copied, with old titles and dates left in them.
- The same number was typed on four unrelated lines, where the marché quantity is 1 to 3.

### E4 — Sub-contracting by habit, not by contract
- The sub-contract was unsigned and undated. Its price rule (« marché − x % ») and the line-by-line sub-bordereau gave totals about 13 % apart.
- It had no clause on materials supplied, deductions, penalties, insurance or withholding.
- One « competing » offer was the other offer × 0,98 on every line.
- A sub-contractor was paid at the client price instead of his own offer price on one line.
- The person named as chef de projet in the tender was also a paid sub-contractor: he measured the work he was paid for.
- An attachement was stamped by a « groupement » although one company was the sole titulaire.

### E5 — The margin cannot be computed
- The internal budget counted VAT twice: a total labelled HT held TTC, and it was multiplied by 1,19 again.
- The recap of the sub-contractor's cost pointed to an empty cell, so the supply cost disappeared and the margin looked about 30 % bigger than it was.
- There was no sous-détail for works lines. Nine supply costs were assumed as « selling price × 0,45 », and a few lines sold under the sub-contractor's price.
- Supplier quotes were dated after the prices were fixed, and none matched the prices used.

### E6 — Purchases and stock have no chain
- Bons de commande had a number only: no price, supplier or signatory. The year stayed frozen in the number, there were gaps and duplicate orders, and some files carried another number inside than in the name.
- A pipe diameter was billed far ahead of what was laid, and nothing shows where the difference is.
- Pieces handed to sub-contractors were on an unsigned list that said « supply + laying ».
- A material at the sub-contractor's charge was bought by the company and not deducted.

### E7 — Tests billed without proof
- Tests and commissioning were billed (about 4 % of the marché) with no pressure, watertightness or disinfection PV, and no 28-day concrete results.
- The récolement was a draft that contained another project's profiles.

### E8 — Money never claimed
- Avance forfaitaire (10 %), price actualisation (more than six months between the offer and the OS), and interest for the buyer's delays.
- No reminder existed, and nobody owned the question.

## 4. By role: what goes wrong, and the guard-rail

| Role | Typical failure in this file | Guard-rail in HYDRA |
|---|---|---|
| Owner | Penalties and résiliation risk; undeclared sub-contracting; unknown margin | Contract card + délai clock (R-54-01); ST approval gate (R-54-07) |
| DAF | No cost ledger; VAT twice; hidden ST cost | One HT field, VAT computed (R-54-10); ST price locked to the signed contract (R-54-08) |
| Trésorerie | Pay-when-paid with no forecast; avance never asked | Claim reminders from the contract card (R-54-12) |
| Administratif | Late guarantee; letters without number or stamp | Letter register with stamped scan (R-54-03) |
| Prix / étude | No sous-détail; invented costs; lines under ST cost; hidden versions | Frozen bid versions + under-cost alert (R-54-09) |
| Ingénieur | No test PV for billed tests | Test-gated billing (R-54-05) |
| Chef de projet | Change with no OS; Excel ≠ signed paper | Change record (R-54-04); signed attachement = master (R-54-06) |
| Chef de chantier | No daily record | Daily sheet required where the contract asks for a journal (R-54-02) |
| Achats / magasin | BC without price; no BL; no stock card | `49` chain; BC number from the system (R-54-11) |
| Sous-traitant | Every payment a negotiation | Signed-contract checklist before the first attachement (R-54-07) |

## 5. Rules (R-54-xx)

1. **R-54-01 Contract card and délai clock.**
   - Filled once from the CCAP: délai, start rule, penalty rate and cap, guarantee % and deadline, avance %, actualisation condition, weather thresholds, sub-contracting approval required, documents due with each décompte.
   - The clock starts at the OS de commencement and moves with each suspension, restart or extension OS.
   - It shows the days left, the projected penalty, and the date the cap is reached. Alerts at 30, 15 and 0 days.
2. **R-54-02 Suspension workflow.**
   - A stop request needs a cause from a list, a start date and attached proof (daily sheet, weather figures, photos).
   - It stays open, shown red, until an OS or a restart is recorded. Alert after 10 days with no answer.
3. **R-54-03 Letter register.**
   - Every outgoing letter gets a number from the system, and the file name is that number.
   - The stamped scan is attached to the same record as the draft. A letter without a stamped scan shows « not proven ».
4. **R-54-04 Change record.** Any change decided in a meeting or by a control office opens a record that must end in an OS or an avenant. Quantities above the marché are linked to it, or blocked (as `53` W-rules).
5. **R-54-05 Test-gated billing.** An article tied to a test (pressure, watertightness, disinfection, concrete at 28 days) cannot be billed until its PV is attached.
6. **R-54-06 The signed attachement is the master.**
   - After signature, the signed quantities are keyed back and frozen.
   - The next « précédente » must equal them, line by line.
   - The company identity in the signature block must equal the titulaire.
7. **R-54-07 Sub-contractor gate.**
   - Before the first ST attachement: the contract is signed and dated, the buyer's approval is attached when the contract card requires it, and the clauses on materials, deductions, guarantee and penalties are present.
   - A person declared in the tender staff cannot be an ST without a flag.
   - Whoever is paid on an attachement cannot certify it.
8. **R-54-08 ST price locked.** ST lines must carry the signed price. A line at another price, or a lump sum with no article, is blocked. When the price rule (« − x % ») and the sub-bordereau disagree, warn.
9. **R-54-09 Bid versions and cost basis.**
   - Each bid version has a date, an author and a status; the submitted one is frozen.
   - A cost must point to a quote, or be marked « estimate ».
   - Warn on every line where the cost or the ST price is at or above the sale price.
10. **R-54-10 VAT computed, never typed.** Amounts are stored HT, and VAT comes from the settings. A column cannot mix HT and TTC.
11. **R-54-11 BC from the system.**
    - The number holds the project and the year of issue.
    - A BC needs a supplier, a price and an approver.
    - Warn on a duplicate BC, or when ordered + already ordered > the marché quantity.
12. **R-54-12 Money to claim.** From the contract card: avance (on request), actualisation (when the offer → OS gap is above the threshold), interest for the buyer's delays. Each has a reminder and an owner.
13. **R-54-13 Project tag on import.** A document whose text names another project is flagged when it is imported.

## 6. Tasks
- **T94**: contract card + délai clock + suspension workflow (R-54-01, R-54-02). Spec first.
- **T95**: letter register with stamped scan (R-54-03).
- **T96**: test-gated billing and signed-attachement master (R-54-05, R-54-06).
- **T97**: ST gate and locked ST price (R-54-07, R-54-08).
