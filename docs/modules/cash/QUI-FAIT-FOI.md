# Argent — what is true, and which test proves it

> 18/12/2026. From an outside review sent by the owner; the points kept here were checked in the code. One page, to read before changing money code.
> Rules in detail: `docs/modules/tresorerie.md`. Decisions: `docs/plan-metier/39-ARGENT-LECONS.md` §9.3.

## 1. One question, one source
| Question | Source | Never from |
|---|---|---|
| What did we promise? | Confirmed purchase order | An invoice |
| What do we owe? | Validated invoice, less what is withheld and paid (`facture_balance`) | A typed « reste » |
| Who allowed it? | The visa (process step: who, when) | A signature on a photo alone |
| Did money move in HYDRA? | Posted `cash_movement` | The bon: it holds a number and files, no amount |
| How much is in this account? | View `cash_pot_leg`, summed | A stored balance, another sum |
| Did it really leave the bank? | The matched bank line. **The bank wins** | « Payé » in HYDRA |
| What did the chantier cost? | Cost key of the document (`cost`) | The payment |

Double-entry accounting is **not** built now: one movement, its legs, one view are enough for this version.

## 2. Always true
| Invariant | Proven by |
|---|---|
| The balances stay true all month long | `MoneyGuardsTest.wholeMonth_balancesStayTrue` |
| A posted movement does not change | `MoneyGuardsTest.a_theDatabaseFreezesEveryField_andOnlyAllowsTheNormalStates` |
| A reversed movement, or a reversal, is not cancelled | `MoneyGuardsTest.m1_aReversedMovementAndItsReversal_cannotBeVoided` |
| An invoice is never paid beyond what is left, even by two people at once | `InvoicePaymentTest.partialPayments_thenTooMuchIsRefused`, `twoPaymentsAtTheSameMoment_onlyOnePasses` |
| A partial receipt leaves a visible gap | `MoneyGuardsTest.b_aPartialReceipt_leavesAVisibleGap_evenAfterAReversal` |
| A month with money in transit, or an unexplained bank line, does not close (the gérant may force it, with a reason) | `MoneyGuardsTest.m5_aMonthWithMoneyInTransit_doesNotClose_unlessTheGerantForcesIt`, `BankReconcileTest.aMonthWithAnUnexplainedBankLineDoesNotClose` |
| A statement never counts a line twice | `BankReconcileTest.overlappingStatementsNeverDoubleALine_andAGapIsRefusedUnlessTheGerantForcesIt` |
| A count is a proof nobody changes | `CashCountTest.aCountIsAProof_theDatabaseRefusesAnyChange` |

## 3. Kinds of money: how each one ends
| Kind | Real cost? | Ends when | Followed in HYDRA today |
|---|---|---|---|
| Supplier payment | Yes, through the invoice | Invoice fully paid, bank line matched | Yes |
| Advance to a person or supplier | No, not before the proof | Receipts or invoice = amount | Payment without invoice: yes. Balance per person: **no** |
| Loan, money of a partner | No | Paid back | Label only, **no balance left** |
| Caution, guarantee | No | Released | Label only, **no balance left** |
| Transfer between our accounts | No | Received by the holder | Yes |

## 4. Closed before the trial month (V1.10, T17, D154)
| # | The gap was | Now | Test in `BeforeTrialTest` |
|---|---|---|---|
| 1 | A payment in HYDRA, absent from the bank statement, said nothing | Warning `NOT_AT_BANK` on the month, and the list « Dans HYDRA, pas à la banque » (`/tresorerie/non-vues`). Only between the first and the last statement date. Never blocks | `whatTheStatementDoesNotShow…` |
| 2 | « Créer l'opération » on a grouped bank line counted the money twice | HYDRA looks for 1 to 6 operations already entered that make the amount (30 days around) and refuses (`ALREADY_ENTERED`). « Rapprocher avec ces opérations » links the line to all of them, or the person confirms it is other money (logged) | `aGroupIsTheExactSum…`, `createIsRefused…`, `twoPeopleLink…` |
| 2b | The payment was written more than 30 days away, on another account or with another amount: « Créer l'opération » wrote it again (T133) | HYDRA looks among the operations no statement has shown: same cheque number (any account, amount, date), or same amount on any bank account up to a year before (`BankTwinFinder`). It refuses (`MAYBE_ENTERED`) and says which one: link it, or open it to correct it, or confirm it is other money (logged) | `theBankLineOfAWrittenPayment…`, `aNewLineOfTheBank…` in `ExcelProblemsTest` |
| 3 | « Payé » only meant posted in HYDRA | « Vu en banque le … » or « Pas encore vu en banque » on the invoice and on the operation | `fromTheOrderToTheClosedMonth…` |
| 4 | A month could close before its last day | Block `MONTH_NOT_OVER`; the gérant may close with a reason | `theCurrentMonth_isNotClosed…` |
| 5 | The holder could read the balance, then « count » it | The server does not send it: to the holder when the count is due, to the person asked for a surprise count. The screen says « Comptez d'abord », never 0 | `theHolderDoesNotReadTheBalance…`, `aSurpriseCount…` |
| 6 | No test of the whole life | Order → delivery → invoice → two payments → transfer partly received → reversal → bank → count → close | `fromTheOrderToTheClosedMonth…` |

« Did the bank see it? » has one answer, the view `bank_seen` (V79). A transfer between two of our banks is seen once per account.
Limits: a holder who writes down every operation can still calculate the balance; hiding stops copying, not arithmetic. HYDRA proposes one group,
the smallest and closest in date; another group needs the person to undo and link the lines one by one.
Later: balance of loans, cautions and advances.
Known and accepted: a box without a holder receives money at once (`47` M7). To confirm with the accountant: withholding rates, stamp duty, forms.

## 5. What the owner sees first (proposed)
Banks, cash boxes, money in transit, what is due to suppliers. Cost per chantier comes second.
Proof so far: invented data only. The trial month is the first real proof.
