# Spec: « Voir la preuve » on each line of his account (T434, ROAD-15 step 14)

> Why: story 427 and faults FF19, FF20 of `docs/product/FINANCE-FAULTS.md`. Thirteen lines of an account, and not one opened its paper.

## 1. Purpose
The subcontractor asks « where does this amount come from? ». The person of the office presses once on the tab, once on the line, and both look at the same photo.

## 2. Rules
- **PL1, each line has its evidence.** Work: the attachements, then the last 12 entries of the site with their photos. TVA: his invoices. Guarantee and late days: the signed contract.
  Deduction: the exit from the store with its photo, the sheet of the day, or the papers of the payment made for him. Payment: the bon, its signed paper, the receipts, the invoices it pays.
- **PL2, two clicks at most** from the account: the tab, then « Voir la preuve ». The panel shows pictures and files, who, when, and what is missing.
- **PL3, never a false door.** No file: the line says « Pas de papier » and why. « Voir la preuve » is written only when a file opens. Something that misses beside a paper is said under it (« Il manque : »).
- **PL4, each right stays.** Photos ask `SITE_DAY_READ`, papers of money `CASH_READ`, invoices `INVOICE_READ`. Without the right the line says it, it does not say that there is no paper.
  A bon that HYDRA drew says what was asked, not that he received it: while its proof did not come back, « Il manque : le bon signé par lui » (or the proof of the bank, or the receipt).
- **PL5, one door for the files.** `GET /api/subcontracts/{id}/evidence/{document}` opens a file only when it is behind a line that this person reads. Another paper of the company: « introuvable ».
- **DO13** (`docs/modules/cash/dossier.md`): « Le dossier » of a delivery says who took the same article from the store of this site since, and shows his contract.

## 3. Not done, on purpose
- HYDRA does not follow one pipe by its own number: a store mixes the deliveries. It says « the same article », not « this pipe ».
- His phone does not show these papers: some carry names and prices of other people.

## 4. Code and tests
`LineEvidence` (reads only, no table), `LineEvidenceController`, front `line-proof.component.ts`, cell `door` of `hydra-grid`. Tests: `LineEvidenceTest`, `line-proof.spec.ts`, story 427.
