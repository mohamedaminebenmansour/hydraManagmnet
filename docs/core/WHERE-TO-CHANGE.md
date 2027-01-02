# Where to change what

> For the owner and for every AI. Find the line, open only these files. **⚙ = you change it yourself on a screen**, no code. **🔧 = a code change** (one branch, one pull request).
> GitHub checks that every place named here exists (`tools/where/where.py`). Move a file = correct this page in the same pull request.
> Short names: `B` = `backend/src/main/java/tn/hydra`, `T` = its tests, `F` = `frontend/src/app`, `S` = `frontend/src/styles`.

## 1. Who approves, and when
| I want to change | | Where | Protected by |
|---|---|---|---|
| Who approves, from what amount, for which nature or payment mode; number of steps | ⚙ | Screen `/processus`, then the model (gérant only) | `T/process/RuleMatcherTest.java`, `T/process/RuleBuilderTest.java`, `T/cash/PaymentRuleRoutingTest.java` |
| A new **kind** of condition | 🔧 | `B/process/template/TemplateConditions.java`, `B/process/RuleMatcher.java`, `B/process/ApprovalRuleService.java`, `F/features/process/process-builder.component.ts` | same tests |
| What an approval model or its steps may contain | 🔧 | `B/process/template/TemplateWriter.java`, `B/process/template/TemplateSteps.java` | `T/process/RuleBuilderTest.java` |
| The sentence that explains a model | 🔧 | `B/process/template/TemplateSentence.java` | `T/process/RuleBuilderTest.java` |
| Who receives a step, the substitute, giving a step to someone else | 🔧 | `B/process/run/StepAssignee.java`, `B/process/run/StepRights.java`, `B/process/run/StepReassign.java` | `T/process/ApprovalLifeTest.java`, `T/process/ApprovalPersonTest.java` |
| What happens when a request starts, is approved or refused | 🔧 | `B/process/run/RequestStart.java`, `B/process/run/StepApproval.java`, `B/process/run/StepRefusal.java` | `T/process/ProcessApprovalModeAllTest.java`, `T/cash/PaymentFacadeFlowTest.java` |
| Something new that can be approved | 🔧 | Copy `B/purchase/PurchaseOrderApproval.java` (it implements `ProcessSubjectHandler`) | `T/purchase/BcApprovalTest.java` |
| Who opens an address that names a chantier (the permission and the chantier) | 🔧 | `B/security/SiteDoor.java` | `T/security/WrongPersonTest.java` |
| How big an Excel may be | 🔧 | `B/common/ExcelFile.java` | `T/common/ExcelFileTest.java` |
| What a job may do | ⚙ | Screen `/roles` | `T/security/RoleMatrixTest.java`, `T/security/AccessMatrixTest.java` |

## 2. Money
| I want to change | | Where | Protected by |
|---|---|---|---|
| Amount one person may validate alone; control of bank payments | ⚙ | `/tresorerie/caisses`, card of the settings (`F/features/cash/cash-settings-card.component.ts`) | `T/cash/bank/BankControlModesTest.java`, `T/cash/ledger/CashLedgerV1Test.java` |
| Payment modes, look of the bon | ⚙ | `/tresorerie/reglages-paiement` | `T/cash/voucher/VoucherTest.java` |
| Text or place of a line on the printed bon | 🔧 | `B/cash/voucher/VoucherPdf.java` | `T/cash/voucher/VoucherPdfTest.java` |
| What a payment must respect before it is validated | 🔧 | `B/cash/ledger/LedgerRules.java`, `B/cash/movement/MovementPosting.java` | `T/cash/ledger/MoneyGuardsTest.java`, `T/cash/BeforeTrialTest.java` |
| Who may see or write a line of money | 🔧 | `B/cash/movement/CashAccess.java` | `T/cash/PaymentLifeTest.java` |
| Balance, « solde insuffisant » | 🔧 | `B/cash/movement/CashAccounts.java` | `T/cash/CaisseInsuffisanteTest.java` |
| What the list, the detail, the history or the statement of an account show | 🔧 | `B/cash/movement/MovementReads.java`, `B/cash/movement/StatementReads.java` | `T/cash/PaymentLifeTest.java` |
| What a person may type in a movement (type, amount, date, accounts) | 🔧 | `B/cash/movement/MovementInput.java`; saved by `B/cash/movement/MovementWriter.java` | `T/cash/PaymentLifeTest.java` |
| What happens when a payment is accepted or refused by the circuit | 🔧 | `B/cash/movement/MovementApproval.java` | `T/cash/PaymentFacadeFlowTest.java`, `T/cash/PaymentLifeTest.java` |
| « Nouvelle opération »: fields | 🔧 | `F/features/cash/operation`, `B/cash/operation/OperationService.java` | `T/cash/operation/OperationTest.java` |
| « Ce qui va se passer »: a warning | 🔧 | `B/cash/operation/OperationPreview.java` | `T/cash/operation/OperationTest.java` |
| How a payment is shared between invoices | 🔧 | `B/cash/payable/AllocationService.java` | `T/cash/payable/InvoicePaymentTest.java` |
| Cash box: count, gap, relevé | 🔧 | `B/cash/count`, `B/cash/batch` | `T/cash/count/CashCountTest.java`, `T/cash/batch/CashBatchTest.java` |
| Bank file and matching | 🔧 | `B/cash/bank` | `T/cash/bank/BankReconcileTest.java` |
| Alerts: how they are calculated | 🔧 | `B/cash/alert/AlertRules.java`, `B/cash/alert/AlertKind.java` | `T/cash/alert/MoneyAlertTest.java` |

## 3. Purchases, subcontractors, client, controls
| I want to change | | Where | Protected by |
|---|---|---|---|
| Invoice against delivery: warn or block | ⚙ | `/stock/rapprochement` | `T/purchase/match/GapsTest.java` |
| How an invoice is compared | 🔧 | `B/purchase/match/Gaps.java` | `T/purchase/match/GapsTest.java` |
| Before a bill, a subcontractor's work, an order: say nothing, warn, ask a reason, block; from what amount; accepted gap | ⚙ | `/entreprise`, tab « Contrôles » | `T/guard/BillingProofTest.java`, `T/guard/SignedContractTest.java`, `T/guard/OrderCheckTest.java` |
| Look of the number of a paper (BC, bon pour paiement, opération, relevé, comptage) | ⚙ | `/entreprise`, tab « Logo et numéros » | `T/guard/OrderCheckTest.java`, `T/organization/TwoCompaniesTest.java` |
| What a new contract proposes: HT or TTC, retention, advance, supplies | ⚙ | `/entreprise`, tab « Taux et contrats » | `T/organization/TwoCompaniesTest.java` |
| List of tests, clauses of a subcontract | ⚙ | `/entreprise`, tab « Contrôles » | `T/guard/BillingProofTest.java`, `T/guard/OrderCheckTest.java` |
| A new check before an action | 🔧 | `B/guard/Control.java` (one line), then the module that finds the fact | `T/guard/BillingProofTest.java` |
| Limits of « Deux preuves », who follows them, block the month | ⚙ | `/deux-preuves`, « Régler » | `T/check/CheckTest.java`, `T/check/CheckMonthTest.java` |
| A new control | 🔧 | Copy `B/check/AdvanceCapCheck.java`: one class per control | `T/check/CheckTest.java` |
| Calculation of the client décompte | 🔧 | `B/market/Decompte.java` (pure calculation) | `T/market/DecompteTest.java` |
| Delays to ask a stop, alerts before the end, usual penalty, causes, proof: warn or block | ⚙ | `/arrets`, « Règles » | `T/market/delay/DelayTest.java` |
| Extra works: days to ask the client, photo required, causes | ⚙ | `/travaux-en-plus`, « Règles »; causes in `/entreprise`, tab « Contrôles » | `T/market/extra/ExtraWorkTest.java` |
| Tests of the site: photo, second person, measures with their limits, days before the result | ⚙ | `/essais-chantier`, « Règles » | `T/quality/site/SiteTestTest.java` |
| Site app: photos at once or on Wi-Fi, length of a voice message, hour of the reminder | ⚙ | `/entreprise`, tab « Connexion » | `T/mobile/MobileEntriesTest.java` |
| What the site app sends and reads | 🔧 | `contract/mobile/examples` first, then `B/mobile/MobileEntry.java`, `B/mobile/MobileIntake.java`, `B/mobile/MobileMine.java`; the same examples in `hydra_v0` | `T/mobile/MobileEntriesTest.java`, `T/mobile/MobileTeamAndMoneyTest.java` |
| Who answers a request of money of a chantier, and how | 🔧 | `B/cash/request/MoneyRequestService.java` | `T/mobile/MobileTeamAndMoneyTest.java` |
| Phones of the site app: stop one, days a silent phone stays signed in, after how many days without news the office is told | ⚙ | `/entreprise`, tab « Connexion » | `T/auth/phone/PhoneSignInTest.java`, `PhoneSilenceTest.java` |
| How the end of a contract and its penalty are calculated | 🔧 | `B/market/delay/DelayClock.java` (pure calculation) | `T/market/delay/DelayClockTest.java` |
| Number of the letters, their models, delays, signatory | ⚙ | `/courriers`, « Règles » | `T/letter/LetterTest.java` |
| Where a letter is, what is late; the words a model may use | 🔧 | `B/letter/LetterRules.java`, `B/letter/LetterDraft.java` | `T/letter/LetterRulesTest.java` |
| Interest rate for late payment, 360 or 365 days, days before a price update, minimum proposed | ⚙ | `/a-reclamer`, « Règles et taux » | `T/market/claim/ClaimTest.java` |
| What can be claimed from a client, and how late interest is counted | 🔧 | `B/market/claim/ClaimQuery.java`, `B/market/claim/LateInterest.java` | `T/market/claim/ClaimRulesTest.java` |
| Cost of one hour of a trade or a machine; names of the list | ⚙ | `/fiches`, « Métiers et engins » | `T/field/SiteDayTest.java` |
| What the sheet of the day asks and refuses | 🔧 | `B/field/SiteDayService.java`, `F/features/field/day-form.component.ts` | `T/field/SiteDayTest.java` |
| Which site quantities are proposed to bill or to pay a subcontractor | 🔧 | `MarketQuery.site`, `B/subcontract/SiteWorkQuery.java` | `T/field/SiteDayTest.java` |
| What the page of an article shows | 🔧 | `B/article/ArticlePageQuery.java` | `T/field/SiteDayTest.java` |
| Who sees the prices of the client | ⚙ | « Rôles », « Voir les prix du client » | `T/security/JobRightsTest.java` |
| Account of a subcontractor | 🔧 | `B/subcontract/Account.java` | `T/subcontract/SubcontractTest.java` |
| Points before closing a month | 🔧 | `B/period/MonthChecks.java` | `T/period/MonthReviewTest.java` |

## 4. The look, without touching a service
| I want to change | Where | Works today |
|---|---|---|
| Main colour, colours of the states, text sizes, spaces, corners | `S/_tokens.scss` (main colour = the line `$brand`) | New screens: yes. Old screens: only partly (`docs/core/EASY-TO-CHANGE.md` §3) |
| Font | `S/_fonts.scss` and `--hy-font` | Yes |
| Shape of every button, panel, state, amount | `F/shared/ui` | Screens that use the `hydra-…` pieces |
| Shape of every field | `F/shared/forms`, `S/_forms.scss` | same |
| Every list: filters, table, cards on a phone | `F/shared/list` | same |
| An icon | `F/shared/ui/icons.ts` | same |
| Menu: places, groups of « Argent », order, names | `F/core/modules/places.ts`, then the `….manifest.ts` of the feature | Yes |
| Menu of who works on site (eight pages at most) | `F/core/modules/site-menu.ts` | |
| Lines of the home page: words, icon | `F/features/home/home-lines.ts` | Yes |
| Which lines are on the home page | `B/home/HomeQuery.java` (server), test `T/home/HomeTest.java` | Yes |
| See all the pieces on one page | `/modeles` (`F/features/modeles/modeles.component.ts`) | On a developer's PC only |

## 5. Not in this page?
`docs/modules/README.md` gives the start page of each module; `python tools/impact/impact.py who <word>` lists every file that uses a table, a column or a class.
Add the missing line here in the same pull request.
