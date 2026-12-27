# The real workflow against HYDRA: gaps, bugs and wrong assumptions

> Analysis of 27/12/2026. No product code was changed. Written for a public repository: SOC-A is the company, SOC-B its sister company, PRJ-A a site,
> ST-1 a subcontractor. Real names, amounts and dates stay in the private study.
>
> How to read « Proof »: **run** = the real file went through HYDRA's own code on a private machine; **read** = seen in the code, not run.

## 1. In short
- HYDRA already calculates like the real papers on works, TVA and guarantee. The contrôle reader gives the same result as the reference script on the newest cash workbook.
- **One bug blocks the loading of a new market**: the price list of a recent tender is imported with no quantity at all.
- **Three real things cannot be held yet**: the site worked for a main contractor, the tax kept by the client on the right base, and one invoice shared by two sites or issued by another company.
- **One wrong assumption**: the paper number of a « bon pour paiement » is counted per site, not per company.

## 2. The real workflow, and what HYDRA does

| # | Step | Who | Real paper and place | Where it goes wrong | HYDRA today |
|---|---|---|---|---|---|
| 1 | Answer a tender | Office, manager | Word file of the client, Excel price list with weight, supplier price, coefficient, margin; filed on the public portal | Copying from Word; prices in words | **Missing** (spec only) |
| 2 | Open the site | Office | Contract, guarantees, order to start, one folder tree | Papers in several places | Matches; some folders missing (G12) |
| 3 | Load the price list | Engineer | Excel, two rows per article | — | **Bug** (G1) |
| 4 | Take a subcontractor | Manager | Paper or spoken deal, price per unit | Work starts before the paper | Matches |
| 5 | Buy and receive | Office, site | Quote, order, delivery note, invoice | The invoice arrives months later | Matches (« Sans facture » exists) |
| 6 | Spend cash on site | Site cash holder | Small tickets and numbered bons, then Excel | Entered late, number missing | Matches in lots; bon number wrong (G4) |
| 7 | Measure the work | Site, engineer | Measures, then the ST's attachement | The cumul is typed, not calculated | Matches; HYDRA calculates the cumul |
| 8 | Bill the client | Engineer, office | Excel décompte, signed by the client | Quantities above the market | Works exact; **taxes differ** (G3) |
| 9 | Work under a main contractor | Manager | **His** Excel file is the only account | Two versions disagree | **Missing** (spec only) (G2) |
| 10 | Receive the money | Office | Bank statement in PDF | One bill arrives in two transfers | Partly (G3, G9) |
| 11 | Pay | Manager, office | Bon, cheque, transfer, cash | Invoice shared or in another name | Partly (G5) |
| 12 | Close the month | Office | One workbook, four cash books | Old lines rewritten months later | Matches by correction; habit to change (G7) |

How long each step takes is written on almost no paper. Do not invent a figure: measure it during the trial.

## 3. Real cases, to the millime

| Case | Result in HYDRA | Proof |
|---|---|---|
| Newest cash workbook, contrôle reader against `tools/controle/convert.py` | **IDENTIQUE** on every line (a names file rebuilt for this test) | run |
| Five client décomptes: works, period, TVA, guarantee | Equal; one bill differs by 0,001 because the client rounds the guarantee on the cumul | run |
| The same five: tax kept, TVA kept | **Different on all five** (G3) | run |
| The same five: advance repaid | Equal on two; the third differs, because the client took all the rest at once (G3) | run |
| One ST account (8 % TVA, 5 % guarantee) | Totals equal with the formula of `Account.java`; the cumuls typed on the paper cannot be kept when they are not « before + month » | formula |
| Bank account of two years, one sheet | Same number of operations and same totals in and out | run |
| Two cash months against the bank, two accounts | The books agree exactly for three of four on money out and for all on money in; HYDRA is not involved | script |
| Account with a main contractor | Cannot be entered | read |
| Price list of a recent tender | 0 quantity read | run |

## 4. Gaps, the worst first

### G1 — Bug: a real price list is imported without its quantities (high)
- **Fact.** The file has a title « Appel d'offres N° … » on one side and a calculation title with the word « prix » on the other. HYDRA takes this row as the header, so designation, unit and quantity are lost for every article.
- **Second fault, same file.** Without those calculation columns, quantities and prices are read, but **no article keeps its number**. Each article has two rows: number and designation, then price in words, unit, quantity, price. HYDRA makes the first row a section title and names the article with the price in words.
- **Code.** `project/BordereauImportService.java`, `parseWorkbook`: a header needs only two matching columns, with « n° » or a designation; the section rule runs before any pairing.
- **Fix.** Score the first 50 rows and keep the best one; ask for designation and quantity. Join a row « number + designation, no unit » with the next row « no number, unit + quantity ». Refuse an import with no quantity, in words. The tender spec already describes this two-row layout: write one reader for both.

### G2 — Missing: the site worked for a main contractor (high)
- **Fact.** The biggest site of the trial company works this way: the main contractor bills the client, keeps the guarantee, then his share, takes off supplies and advances, and pays the rest.
- **Code.** `docs/modules/market/titulaire.md` says « Not built »; nothing in Java, migrations or screens. The formula of the spec gives the real figures, except 0,001 on one middle line.
- **Fix.** Build step S1 of that spec before any new module. Without it the biggest account of the company stays in Excel.

### G3 — Wrong assumption: the taxes kept by the client (high)
- **Fact.** The client keeps the income tax and the TVA share on what he **pays**: after the guarantee and after the advance repaid. HYDRA calculates both on the whole period (`market/Decompte.java`, lines H and I). The net is different on every bill.
- **Also.** (a) One bill is paid in two transfers: the HT by the lender, the TVA by the national budget, and both taxes are taken from the second one. (b) The advance was repaid at one rate, then the rest at once; HYDRA locks the rate at the first issued bill. (c) The default income tax rate in HYDRA is 1,5 %, the real papers use 1 %.
- **Fix.** On the market, a setting « base of the taxes kept »: whole period, or amount paid. On one bill, let a person type the advance repaid, with a reason. Show the two expected transfers. The accountant confirms the rule and the rate first (add to K-02 and K-03).

### G4 — Wrong assumption: one bon number, one payment, in the whole company (medium)
- **Fact.** Paper bons are numbered per site: most numbers exist on two sites or more. Some bons rightly pay several lines.
- **Code.** HYDRA gives its own number per company (`payment_voucher`, V77) and keeps the paper number as free text. Two payments with the same paper number on the same site are accepted with no word (run). `cash/operation/PayChecks.java` checks the cheque number, not the bon.
- **Fix.** A control « same bon number on the same site », as a warning that shows the other lines, never a refusal. Correct `docs/core/FIELD-LESSONS.md` F3. Show the two numbers with two names: « N° HYDRA » and « N° du bon papier ».

### G5 — Missing: an invoice shared by two sites, or issued by another company (medium)
- **Fact.** Some supplier invoices are paid on two sites or more. The work of some subcontractors is invoiced by another company.
- **Code.** `facture` has one site (V34). `AllocationService.link` refuses another site (`PAYMENT_FACTURE_PROJECT_MISMATCH`) and another beneficiary (`PAYMENT_SUPPLIER_MISMATCH`). `SubInvoices.contractOf` finds a contract only by the name on the invoice. Proof: read.
- **Fix.** A share per site on the invoice. On the contract, a field « facturé par », with the reason and the paper that allows it. The accountant says first if this is accepted for tax: HYDRA must not make a doubtful habit easy.

### G6 — Missing: the invoice to the client (medium)
- **Fact.** The company issues them outside any system. **Code.** `docs/modules/sales/spec.md`: only step S1 is built.
- **Fix.** Build S2 after G3, because the invoice copies the figures of the décompte.

### G7 — Too heavy: a cash box can never go below zero (medium)
- **Fact.** Several real cash books go below zero, because the money received is written after the spending. Invoice numbers are added months later on old lines.
- **Code.** `CashAccounts.requireSufficientBalance` refuses the payment, whatever its date. Adding an invoice later is possible (« Sans facture »).
- **Fix.** Keep the refusal: it is right. In the message, add a button « Une entrée manque ? » that opens the entry of money for this box. Watch this point during the trial: it can send people back to Excel.

### G8 — Missing: the tender (medium)
Spec only (`docs/modules/tender/spec.md`). The newest real work of the office is a tender. Do it after G1 to G3: Excel does this job today without losing money.

### G9 — The bank gives PDF, HYDRA reads Excel and CSV (medium)
`BankFileReader` accepts no PDF, and `SheetRows` opens only the first sheet. When a file has several accounts, say it and let the person choose the sheet. For PDF, first ask the bank for an Excel export. No learned reading (D160).

### G10 — A « traite » has no due date that warns (low)
A company can add the mode « Traite » (`PaymentModes`), but its date is only a detail on the bon. The forecast does not read it. **Fix.** One field type « échéance », read by the forecast.

### G11 — No word for profit paid (low)
Money given to a partner or a subcontractor as « avance sur bénéfice » has no kind in `MoneyKind`. It would be mixed with a cost or an advance. **Fix.** One kind « Bénéfice versé », outside the cost of the site.

### G12 — Folders (low)
The template (V46) has no place for: tender file, measures (« métrés »), stock papers, fuel, bank and cash statements. The list is configurable: add them to the default.

## 5. What HYDRA should not copy
- Rewriting an old paid line. HYDRA corrects with an opposite movement, and it is right.
- Typing a cumul. HYDRA calculates it. When the paper differs, show both numbers and ask.
- Hiding rows that carry figures. The filter must always say how many lines are hidden.

## 6. The five next steps
1. **Correct the import (G1)**, with a small invented file in the same layout as a test.
2. **Ask the accountant three questions**: base and rate of the taxes kept by the client; work invoiced by another company; one invoice for two sites.
3. **Correct the taxes of the client bill (G3)**, checked against the five real bills outside the repository.
4. **Build the account with a main contractor (G2)**, step S1 only.
5. **Play one real month of one cash box in HYDRA**, by the person who keeps it, with a watch: bon number (G4), box below zero (G7), time per ticket.

## 7. Proposed lines for `TASKS.md` (numbers to give when they are taken)

| Task | Depends on |
|---|---|
| Price list import: best header row, article on two rows, refusal when no quantity (G1) | — |
| Client bill: base of the taxes kept, advance typed on one bill, two expected transfers (G3) | accountant |
| Market « Par un titulaire », step S1 (G2) | bill (G3) |
| Control « same paper bon number on the same site »; correct F3 (G4) | — |
| Invoice shared by site; « facturé par » on a contract (G5) | accountant |
| Bank file: choose the sheet; « échéance » read by the forecast; kind « Bénéfice versé »; default folders (G9 to G12) | — |

## 8. Design ideas kept from the design reports of the day
- One task, one window: steps inside it, never a window over a window.
- Before money leaves, the button repeats the amount and the name.
- Show the calculation next to the result (« 200 − 160 = 40 »).
- A percentage says « of what, since when ». A zero does not need a big card.
- A colour always has a word.

## 9. Limits
- Only the five bills of one market and one ST account were recalculated. Other clients may use other rules.
- The screens were not opened: « too heavy » is a judgement from the code and the papers, not from a person using them.
- No new document described the workflow on the day of this analysis. It is drawn from the files themselves and the earlier private study.
