# The problems of a company that keeps its money in Excel, played on HYDRA

> Every name and amount is invented. The kinds of mistake come from a real money file kept in Excel (24/12/2026).
> New tests: `backend/src/test/java/tn/hydra/scenario/ExcelProblemsTest.java`. The model of a scenario: `FULL-STORY.md`.

**Stopped** = HYDRA refuses, or the money cannot be lost from sight. **Said** = HYDRA warns, the person decides.
**Gap** = HYDRA lets it pass without a word, or cannot write what really happened.

## 1. Stopped

| # | The story | What HYDRA does | Test |
|---|---|---|---|
| 1 | 5 000 leave the bank for a box and nobody writes the other side | The money is « en route » until the holder confirms; the month does not close | `MoneyGuardsTest` m5 |
| 2 | 5 000 sent, 4 800 received | The 200 stay visible as a gap until someone decides | `MoneyGuardsTest` b, `CashCountTest` |
| 3 | A box pays more than it holds | Refused | `MoneyGuardsTest` m2, `ExcelProblemsTest` |
| 4 | A closed month is changed later | Refused; reopening is written | `ScenarioFaultsTest` |
| 5 | A page of the statement is missing, or two statements overlap | The missing page is refused; a line is never read twice | `BankReconcileTest` |
| 6 | The running balance of the file is broken | The file is refused | `BankFileReaderTest` |
| 7 | One transfer at the bank, several payments in the books | Linked as a group when the sum is exact | `BeforeTrialTest`, `ExcelProblemsTest` |
| 8 | The bank sends a transfer back | The payment is reversed, the two lines are explained, « Total payé » is 0 | `ExcelProblemsTest` |
| 9 | Bank fees nobody wrote | The month waits for the line; it is created from the statement | `BankReconcileTest` |
| 10 | The same company under two spellings | « Ce tiers existe peut-être déjà », a reason is needed; two can be merged | `PartyDuplicateTest` |
| 11 | The same cheque number used twice | A reason is needed and the approver reads it | `RealMistakesTest` |
| 12 | The same invoice twice, or paid above what is left | Refused | `InvoicePaymentTest` |
| 13 | The owner's personal expense charged to a site | Kind « Associé »: no cost of the site, no expense of the month | `ExcelProblemsTest` |
| 14 | A partner pays for the company | A current account: the cost is real, our cash does not move, the debt is shown | `CurrentAccountTest` |
| 15 | One payment for two sites | Cut by site through its invoices, same total | `MoneyTreeTest` |

## 2. Said

| # | The story | What HYDRA does | Limit | Test |
|---|---|---|---|---|
| 16 | The same diesel on the box and on the bank | « Même bénéficiaire et même montant » | Not seen under another name | `ExcelProblemsTest` |
| 17 | A subcontractor paid above his work | Said before paying, then a red line in « Contrôles » | — | `ScenarioFaultsTest`, `CheckTest` |
| 18 | Paid without a paper | « Aucun document lié », followed on the dashboard | The payment leaves | `PaymentSourceTest` |
| 19 | A cheque the bank has not shown | « Non vue en banque » | Only for days covered by a statement of that account | `BeforeTrialTest` |
| 20 | An advance that never comes back | Alert | — | `MoneyAlertTest` |
| 21 | An invoice paid in cash above the limit | Said before paying | — | `MoneyAlertTest` |
| 22 | A box nobody counts | Reminder, then it receives no more money | — | `CashCountTest` |
| 23 | 803,400 at the machine = 800 + 3,400 of fee | Found as a group | Only when somebody already wrote the fee | `ExcelProblemsTest` |

## 3. Gaps, in the order to close them

Each one has a test that describes what HYDRA does **today**. The test turns red when the gap is closed: change it then.

| # | The story | Today | Proposed rule |
|---|---|---|---|
| G1 | A cheque is written in HYDRA. At the bank it shows 80 days later, or on another account, or with another amount | « Créer l'opération » writes it a **second time** without a word. The first one stays « non vue en banque » if its account has a statement for that day, else nothing shows it | Before creating, look for the same cheque number, or the same third party and amount, on every account and without limit of days. Say it and ask a reason |
| G2 | A receipt dated three years ahead by mistake | Said, then accepted in one press; it is in today's balance | Refuse a receipt or a transfer dated after today. A post-dated cheque belongs to the forecast |
| G3 | 7 000 enter a box from nowhere | No giver asked, no paper asked, no warning | For cash that enters, ask who gave it and why, like a payment without a paper |
| G4 | The holder adds 200 of his own to pay | Refused, rightly; the screen does not say what to do | « Payé de ma poche »: the box pays what it has, HYDRA owes him the rest |
| G5 | A loan of 6 000, 5 000 given back | Both are written, nobody says that 1 000 is left | A balance per person: lent, given back, left |
| G6 | Three withdrawals at the bank, one entry of 1 200 | None of the lines can be linked | Link several lines to one entry when the sum is exact |
| G7 | An account closed at the bank | No screen closes an account; the server still writes on one that is not active | Close an account at balance 0, then refuse money on it |

Small: the 3rd of April written 4th of March is not said (the date is less than a year old).
