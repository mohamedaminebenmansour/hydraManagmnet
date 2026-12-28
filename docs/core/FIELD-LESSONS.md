# General lessons for HYDRA from real records (no real names, no real amounts)

Six private studies were run on the owner's PC, outside this repository, on the real records of one company:
**A** the cash book, payment vouchers and site daily report of one hydraulic-works site;
**B** the invoices that company issued over two years;
**C** one public tender (Word cahier des charges) priced in Excel;
**D** six records of one subcontracted site; **E** the whole file of one public contract; **F** one finished site, each payment against its paper.
The records stay private. This file keeps only general rules. Every company, person and project here is **invented**
(SOC-A = the company doing the work, SOC-B = the main contractor, ST-1/ST-2 = subcontractors, FRN-1 = a supplier, PRJ-1 = a site,
MO-A = a public client). Amounts are invented. Rule for editing this file: no real name, no real amount, no file name from the studies.

Each lesson ends with **→ HYDRA** (the rule) and **Plan** (the task or document that carries it; « new » = not planned before).

---

## Part A — Cash, payments, subcontractors (study A)

### A1 — The site record is the best evidence; build on it
On PRJ-1 the site team kept a daily workbook: machine hours per day, sand trucks per delivery, purchase orders.
Matched line by line with the payments, machine pointage agreed exactly on most machines. The weak points were in the office.
→ **The site's daily entries (pointage, deliveries) are the source documents; payments are generated from them.**
Plan: D148 (field entries are not money), T25.

### A2 — Advances are where money leaks
Two machine owners received an advance during the month; the month-end payment was the full amount. One subcontractor advance
was not deducted from the next attachement payment, while others were: deductions depended on someone's memory.
→ **An advance is a document linked to a party and a period, open until consumed. The next payment proposes « gross − open advances »
and cannot be approved while an advance stays open without a reason.**
Plan: T24 (ST advances), T25 (open advance per person). Machine owners and suppliers: **new** (T37).

### A3 — A payment must name what it pays
One sand payment was booked to ST-2 while the trucks were logged to ST-1. Since sand is deducted from the subcontractor's account,
one ST paid for the other's sand.
→ **A payment line points to the delivery / pointage / invoice it settles. A payment to ST-2 for a delivery logged to ST-1 is refused.**
Plan: T23 (invoice ↔ delivery), T24c (« Pour qui ? »).

### A4 — « Possible double payment » needs the delivery side
Pairs of bons with the same text and amount a few days apart looked like doubles. The site log showed enough deliveries for both.
Amount + beneficiary alone gave many false alarms.
→ **Duplicate detection compares delivery numbers, not amounts. A bon that pays material or machine days must carry the supplier's
delivery number (BL).**
Plan: T37 A4, done: money form (D173), cash tickets and bank lines (D182).

### A5 — Typed totals lie
Summary boxes and SUBTOTAL headers were not updated or skipped hidden rows; the lines were right. A broken formula hid one bank balance.
→ **No typed total anywhere. Every total and every balance is computed from the lines. A filtered view says « filtered: this is not the balance ».**
Plan: AI-RULES; T28 (money tree uses the same lines).

### A6 — A bon written early must be versioned
A bon said « hours up to day 24 »; the month's full hours were paid. Paper and bank disagree, with no trace of why.
→ **The bon is generated from the pointage or invoice; if the amount paid differs, a new version with the reason.**
Plan: T15 (automatic bon); versioning **new** (T37).

### A7 — Link documents by id, not by file path
The purchase-order register linked each BC to its invoice by a path in a shared drive. Half the chain was missing; two BC numbers were used twice.
→ **BC → BL → invoice → payment linked by ids; BC numbers unique per project; each BC shows its stage (ordered, delivered, invoiced, paid).**
Plan: F8 (numbering), T23.

### A8 — Deliveries without a price
Trucks delivered and logged without a price were not yet billed; they come back later as a surprise.
→ **A « à valoriser » list for every delivery without a price.**
Plan: T37 A8, done (D171), with its line on the home page (D183).

### A9 — Same article, two prices, same day
The same sand from the same supplier was paid at two prices on the same days, depending on which subcontractor's site it went to.
→ **One price per supplier and article, with a validity date. A line at another price for the same article and day shows the other price.**
Plan: **new** (T37).

### A10 — Paid on behalf of a subcontractor
About a third of the money on PRJ-1 was material and machines from other suppliers, paid **through** the subcontractors.
If the contract says the ST supplies them, this money must come off the ST's décompte, and the décomptes had no such line.
→ **« Payé pour compte du ST »: the payment goes to the supplier and creates a deduction line in the ST's next décompte. The ST is never the
beneficiary of a supplier's money.**
Plan: T24c (« Pour qui ? »), T24 (material « for whom? »).

### A11 — A cash box belongs to a person and closes when the person leaves
A site manager's box was refilled, then the person left with final pay. Nothing shows the box was counted and closed.
→ **The final pay (STC) of an employee who holds a box is blocked until the box is counted: balance + tickets = refills.**
Plan: V1.4 count exists; leaving with a box: done, D179 (`docs/modules/cash/depart-detenteur.md`).

### A12 — A partner's personal account is not a company account
Several payments were made from a partner's personal bank account and from one company's account for another company's cost.
→ **The paying account is chosen from the company's list. A personal account is allowed only as « payé par l'associé », which books a
debt of the company to that partner (compte courant associé). Money of SOC-A paying SOC-C's cost creates an inter-company debt.**
Plan: done, D180 (`docs/modules/cash/compte-courant.md`). Left: profit distribution as its own movement type, never a project cost.

### A13 — The account with the main contractor is a ledger, not a monthly sheet
Two earlier reports gave opposite balances with the main contractor; each month's sheet started from a typed opening balance.
→ **Opening balance = previous closing balance, computed. Each transfer from SOC-B is matched to a bank line; unmatched ones on both sides are listed.**
Plan: T26 (C4).

### A14 — Décomptes are frozen once issued
Corrections were typed into formulas of past décomptes; cumulative columns did not always equal previous + month.
→ **An issued décompte never changes; a correction is a line in the next one, with a reason. Cumulative = previous + month, always.**
Plan: T27 (C5).

### A15 — Material balance per diameter, every month
Pipe delivered, laid (attachement) and counted were compared only at the end.
→ **Delivered (BL) − laid (attachement) − stock counted = loss, per diameter, visible every month.**
Plan: T27 (C5); stock counts exist.

### A16 — Two dates on a bon
Monthly totals mixed the date a bon was approved and the date it was paid.
→ **Each bon has the date approved and the date paid (from the bank line). Cash reports use the paid date.**
Plan: V1.2 bank matching gives the paid date; reports check it in T30.

### A17 — Read every record before designing screens
Two workbooks answered questions that interviews had left open.
→ **Read the records first; build the model from what they really contain.**

---

## Part B — Invoices issued by the company (study B)

### B1 — Invoices made backwards from payments
Most HT amounts had 12 to 15 decimals: each TTC × 0.99 gave a round number. The invoices were made from the money received
(after the 1 % withholding), not from the work done.
→ **An invoice issued by HYDRA comes from a décompte / situation / attachement and names it. HYDRA never computes an invoice from a payment.**
Plan: T27 (C5), `45` §4.4 (25-B).

### B2 — One number, two invoices
Paper invoices given to one client carried numbers that the company's own list gave to other invoices; later invoices re-used numbers
already issued.
→ **One continuous series per company (per year, to confirm, `52` K-10). A number is taken at issue, never typed, never re-used;
a cancelled number stays as « annulée ».**
Plan: F8 numbering applies to invoices issued: **new** (T35).

### B3 — An issued invoice was edited
One invoice file kept a note saying the paper copy given to the client had another amount than the file. Re-printing with new wording creates a second document with the same number.
→ **An issued invoice is locked. A mistake is fixed by a credit note (avoir) that names the original, then a new invoice.**
Plan: **new** (T35).

### B4 — Typed totals, again: one millime off
Several issued totals were one millime off because the spreadsheet added unrounded numbers and only rounded the display; TVA was
« forced by difference » from a typed TTC.
→ **Amount per line = round(qty × price, 3); TVA = round(base × rate, 3) per rate; TTC = HT + TVA + timbre. Never forced.**
Plan: T35; same rounding as `52` K-04.

### B5 — Missing mandatory mentions
Seen missing on real invoices: unit price HT (only TTC shown), timbre fiscal, client address, a complete client tax id, issuer RC,
RIB, payment terms; company name spelled differently from the register.
→ **Before an invoice can be issued, HYDRA checks the mentions (list in `52` K-08, to confirm by the accountant). The issuer's name,
tax id, RC and RIB come from the company record, never typed on the invoice.**
Plan: **new** (T35).

### B6 — Amount in words
Every invoice carries « Arrêtée la présente facture à la somme de … ». Typed by hand, it can disagree with the figures.
→ **One tested function writes amounts in French words (dinars, millimes), used by invoices, bordereaux and engagement forms.**
Plan: **new** (T35, shared with T36).

### B7 — Electronic invoicing may already be compulsory
Since the 2026 finance law, e-invoicing through TTN (El Fatoora) is reported to extend to service providers. If it applies, a Word/PDF
invoice is not the legal one.
→ **The TEIF XML export (`45` §4.5) may move up in priority. Ask the accountant first (`52` K-07).**
Plan: `45`, T35.

---

## Part C — Answering a public tender (study C)

### C1 — The bordereau arrives as a Word table, not Excel
The cahier des charges (Arabic and French) held the « Bordereau des prix et détail estimatif » as a Word table with merged cells.
→ **HYDRA needs a .docx table import (the XML is enough: rows, cells, `gridSpan`, `vMerge`). PDF is the fallback.**
Plan: **new** (T36). Today `BordereauImportService` reads Excel only.

### C2 — One article = two rows
Row 1: number + designation. Row 2: « Le mètre linéaire : …… » + unit + quantity. The number cell is merged down.
→ **An import that reads one row = one article gets everything wrong. The line « Le mètre cube : …… » is data: the prefix of the price in words.**
Plan: T36; adds to `BORDEREAU-ANALYSIS.md`.

### C3 — Headers carry pricing rules; numbers are text
Long série texts say what the price includes and who supplies what; a section header can itself be the priced line;
article numbers mix styles in one file (`30.1`, `30.01.01`, `50.01.1`).
→ **Store série text and show it while pricing; article number is text (`10.10` ≠ `10.1`); allow an article number equal to its section.**
Plan: confirms `BORDEREAU-ANALYSIS.md` §2.3.

### C4 — Subtotal rows are part of the official layout
Some groups have a printed subtotal, others not.
→ **Keep the printed subtotal rows as they are, compute and check them; do not invent a uniform « total per série » on the printout.**
Plan: T36.

### C5 — Price in words prevails over figures
Required for each unit price, the TTC « arrêté » line and the five amounts of the engagement form (HT, rabais, HT after rabais, TVA, TTC).
→ **Generated, never typed (B6). The rabais lives in the engagement, as a %, not in the unit prices.**
Plan: T36.

### C6 — One empty price rejects the whole offer
→ **Export is blocked while any price is empty or zero, with a list linking to each line.**
Plan: T36.

### C7 — Tender parameters drive the contract later
TVA rate, provisional and final guarantee, retention %, late penalty per day and cap, duration, offer validity, price nature
(firm / updatable / revisable) and its formula.
→ **Stored per tender; they become the contract's parameters when the tender is won (C5 décomptes, guarantees, penalties).**
Plan: T36, T27.

### C8 — The Excel the market expects, produced by the app
What worked: one printable sheet identical to the official table, side sheets (parameters, sous-détail, engagement amounts, checks),
one input colour, everything else formulas and protected, a checks sheet with one global status. Formulas must not depend on the Excel
language (no `TEXT()` with date or decimal formats). Test by recalculating in the real spreadsheet program.
→ **HYDRA keeps one source (the database) and generates the Excel; the same checks run in the app and in the Excel.**
Plan: T36.

### C9 — Sous-détail: one price, one place
The tender asks for the sous-détail (labour, materials, machines, overheads, profit, coefficient K).
→ **The selling price is entered once; the sous-détail shows the cost and the profit that remains (negative = alert).**
Plan: T36; `52` M-09.

### C10 — After the opening, keep the competitors' prices
→ **The opening record (PV) feeds a price library per article for the next tender.**
Plan: T36, later step.

### C11 — The estimator wants very few inputs, and one margin per article
A build-up with many cost columns (labour, transport, accessories) was refused by its user. What he uses: weight × price per kg, **or** a supplier's price; one coefficient for all the rest; one margin for the whole offer.
Then he asked for another margin on some articles. He also refused a locked sheet.
→ **Three inputs per line, a general margin, and an optional margin on the article that wins over it. Show which of the two is used. Checks turn red; nothing is locked.** Plan: T36.

## Part D — One subcontracted project, six records compared (study D)

Details, alert codes and gates: `plan-metier/53`.

### D1 — The gaps are between the records, not inside them
Client décomptes, the main contractor's account, ST décomptes, the site daily report, the cash workbook and the vouchers were each
correct inside themselves. About 500 automatic comparisons found ~10 % real gaps and ~17 % needing a human answer.
→ **A controls engine: « A vs B, by key, with tolerance, owned by a role », with both proofs on screen.** Plan: `53` §7, T38.

### D2 — « 70 % » is a share of the sales, not of the profit
The subcontractor's sale is the client décompte × share, after guarantee, VAT and withholding tax. The main contractor also resells
the main supplies (about half of the sale). The gain was about 15 % of the sale, almost all from one supply family.
→ **The subcontract vente is computed from the lead contract settings; Vente / Achat / Gain per project in HT.** Plan: R-53-01, R-53-04, T26.

### D3 — Some ST prices were above the company's own share
Two labour series lost money; other series paid for them. Nobody had compared before signing.
→ **Margin per price on the ST contract screen (warning).** Plan: R-53-02, W-03, T39.

### D4 — The guarantee share was written nowhere
About 5 % of the sale, retained by the client, owed back by the main contractor at réception définitive.
→ **A receivable line from day one.** Plan: R-53-03, W-18.

### D5 — The client paid more than the site laid, and more than the market
On a few diameters, the client's cumulative quantity was above the site's laid quantity; one price was at about twice its market quantity.
→ **Client décompte import and quantity controls before réception.** Plan: W-04, W-05, T40.

### D6 — The same subcontractor had three « paid » figures
His account sheet, the journal and the vouchers disagreed; materials bought « for » him were never settled.
→ **One ST account with « pour qui ? » on every payment, and a deduction clause in the contract before any deduction.** Plan: T24, W-10, W-11, G0.

### D7 — The main contractor edited closed months
Two versions of his account differed on months already closed.
→ **Every received statement stored as a version; differences listed.** Plan: W-08.

### D8 — Cement, steel and wood could not be reconciled
The cash lines gave amounts, not quantities; there were no issue notes.
→ **Quantities on BL lines, issue notes per ST or ouvrage, monthly reconciliation against theoretical consumption.** Plan: W-07, T41.

## Part E — A whole public-works file read by role (study E)

Details and rules: `plan-metier/54`.

### E1 — The délai is lost on paper
Stop requests without proof, end date or receipt stamp, and no journal de chantier: only one short suspension was granted.
→ **Contract card, délai clock, suspension workflow with proof and follow-up.** Plan: R-54-01, R-54-02, T94.

### E2 — The signed paper is the contract, not the Excel
Three Excel versions of one décompte, none equal to the signed paper; copied sheets with old titles.
→ **Signed attachement keyed back and frozen; next « précédente » checked line by line.** Plan: R-54-06, T96.

### E3 — Change decided in a meeting, never formalised
The last attachement was about 115 % of the marché with no avenant.
→ **Change record that must end in an OS or avenant; overruns linked or blocked.** Plan: R-54-04.

### E4 — Sub-contracting by habit
Unsigned sub-contract, two price bases about 13 % apart, never declared to the buyer; the tender's chef de projet paid as a sub-contractor.
→ **ST gate before the first attachement; ST price locked; payee cannot certify.** Plan: R-54-07, R-54-08, T97.

### E5 — Tests billed without PV, money never claimed
About 4 % of the marché billed as tests with no PV; avance and actualisation never asked.
→ **Test-gated billing; claim reminders from the contract card.** Plan: R-54-05, R-54-12.

## Part F — One finished site, each payment against its paper (study F)

About 200 vouchers, four cash boxes, invoices, photos of receipts and bank statements, compared line by line.

### F1 — « Missing » was often « filed somewhere else »
A first list said that all the invoices of one supplier were missing. They were on the same computer, in another folder.
→ **One inbox of papers per company; before HYDRA says « missing », it searches by number and by amount, and says where it searched.** Plan: new, with T37.

### F2 — Two boxes of one company, two levels of proof
In one box most of the expenses had a paper, in another almost none. One average hides it.
→ **Share of proved money per box and per holder, not only per company.** Plan: T57, F-11 of `52`.

### F3 — One voucher written in two boxes
The two books looked right alone. The bank showed one payment.
→ **The paper numbers start again on each chantier, so the number alone proves nothing.** HYDRA warns: always on the same chantier; on another one only for the same person or the same amount. The person reads and decides (T324, D359, point `PAY_PAPER`).

### F4 — Money that only the partner's list shows
Some payments were in the partner's list and in no box of the company.
→ **Compare the partner's list with ours each month, in both directions.** Plan: T26, A13.

### F5 — Goods given back, credit forgotten
A return note existed. No later invoice took it off.
→ **A return to a supplier opens « avoir à recevoir », red until an invoice or a refund closes it.** Plan: new.

### F6 — Money sent to a site needs two sides
A transfer left the office and was never written by the site; another was written on the wrong site.
→ **Sent, then received, by two persons, with an alert after some days.** Built for boxes (T99); the wrong site is still possible.

### F7 — One site pays for another
A box paid for another site, and nobody gave the money back.
→ **An expense paid for another site makes a debt between the two sites.** Plan: M-03 of `52`.

### F8 — One invoice, two sites
The parts written on each site did not add up to the invoice.
→ **Split by line; the parts must equal the total.** Cost keys do it by percent; the total is guaranteed there.

### F9 — A round amount proves little
Several transfers of the same round amount in one week: each can be matched with any of them.
→ **HYDRA proposes, with its reason; cheque number first. A round amount without a name is never matched alone. A month without a statement is « no statement », never « not paid ».** Plan: bank module, to check in the trial.

### F10 — Half a paper
Page 1 of 2 only; figures and words that differ; one receipt that fits two sites.
→ **Ask for the missing page, and warn when the same receipt is used twice.** No reading by AI (D160): a person answers. Plan: new.

### F11 — A list of what is missing is useful only with a name
The list became useful when each line said whom to ask and the sentence to send.
→ **Each missing paper has a person, a message ready to copy, and a date.** Plan: T37, T60.

## Part G — Contracts and spoken requests (study G, T175)
Details: `docs/product/voice-and-contracts-2026-12/`.

### G1 — A message about material can be money
One subcontract makes him ask by message some days before; if the company is late, it pays the idle workers and the days come off his delay.
→ **Keep the hour of the message and the days of notice of the contract.** Plan: T176 to T178.

### G2 — What a contract does not say is what is argued
Who pays the sand, the machine, the fuel and the losses was absent from the French subcontract; a hire contract had no price.
→ **« Rien n'est écrit » is an answer, shown before signing.** Plan: T177, T179.

### G3 — The work starts before the signature
A contract by steps was signed days after its own start, by one side only.
→ **Say it on the contract, then let the company choose to block.** Built in part (T97); T177.

### G4 — The decision is spoken, the paper never comes
Replaced pieces and « à vérifier » lived in calls and in comments of an Excel.
→ **One place to listen, one owner, one end.** Plan: T176.
