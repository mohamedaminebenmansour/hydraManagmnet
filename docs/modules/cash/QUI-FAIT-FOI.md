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

## 4. Still missing (step S1, V1.10, before the trial month)
| # | Gap | Smallest answer |
|---|---|---|
| 1 | A transfer posted in HYDRA but absent from the bank statement neither stops nor warns at month end: `MonthChecks` only looks at bank lines | Warning « N virement(s) non vus en banque », with the list |
| 2 | « Créer l'opération » on a bank line that groups payments already entered counts the money twice: `BankReconcileService.doCreate` looks for nothing | Before creating: show the unmatched movements of the same account whose total is the amount; ask to confirm |
| 3 | « Payé » means posted in HYDRA (`payment_allocation_state`), not seen at the bank | Read-only mark « vu en banque » beside « payé » |
| 4 | A month can be closed before its last day (`PeriodCloseService.close` only refuses a future month) | Refuse; the gérant may force it, with a reason, as for the others |
| 5 | The holder can read the balance of the box on its page before counting it | Hide it for the holder when a count is due or open, until it is saved |
| 6 | No single test chains the whole life | One test: partial payment, partial transfer, reversal, other company, ordered / invoiced / paid, then closing |

Later, not before the trial: one bank line for several payments (1:N), balance of loans, cautions and advances.
Known and accepted: a box without a holder receives money at once (`47` M7). To confirm with the accountant: withholding rates, stamp duty, forms.

## 5. What the owner sees first (proposed)
Banks, cash boxes, money in transit, what is due to suppliers. Cost per chantier comes second.
Proof so far: invented data only. The trial month is the first real proof.
