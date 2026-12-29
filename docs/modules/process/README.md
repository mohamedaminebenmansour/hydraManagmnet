# Module « Circuits de visa, Mes actions » (`process`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
One approval engine for every document: rules, steps, who approves, absences. « Mes actions » lists what waits for me.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/process/` |
| Screens | `frontend/src/app/features/process/` |
| Pages | `/mes-actions`, `/qui-bloque` (gérant), `/processus` |
| API | `/api/my-actions`, `/api/blockers`, `/api/size-circuit`, `/api/process`, `/api/processes`, `/api/projects/{projectId}/pending-approvals`, `/api/projects/{projectId}/process-role-assignees`, `/api/projects/{projectId}/process-roles-needed`, `/api/projects/{projectId}/process-templates`, `/api/projects/{projectId}/processes` |
| Tables | `process_template`, `process_template_step`, `process_instance`, `process_step_instance`, `process_step_approval`, `process_step_document`, `project_process_template`, `project_role_assignee` (`named_by`, `stopped_at`, view `project_role_named`, V196), `process_version`, `process_version_step` (V128) |
| Permissions | `PROCESS_ADMIN` |
| Tests | `backend/src/test/java/tn/hydra/process/` |

## 3. Rules not to break
- A running request reads its own steps (`process_version_step`, by `process_instance.version_id`), never `process_template_step`, which is for the next request (D244, `RequestCircuitTest`).
- Is a circuit on for a chantier? Only `ApprovalRuleService.switches` says it, to the engine and to every page (T301, `RulesTabTest`). No row = on. Never read `project_process_template.enabled` elsewhere.
- Never write a second approval engine: implement `ProcessSubjectHandler` in your module.
- Whoever starts a visa cannot approve it; the gérant may, and it is recorded (D135). Written in `StepRights.ownRequest` (the approval and the page) and in `MyActionsSql` (the lists): change both.
- Who may act on a step = SQL `hydra_holds_role`, or the person named for the chantier, read only in the view `project_role_named` (never the table).
- **Who names whom** (D351, V196, `run/Naming`, `GerantStepTest`): the step of the gérant and its replacement are given by the gérant only. Nobody names themselves: not as the person, not as the replacement, not on a running step. A chantier administrator gives a step to somebody who holds its role. Nobody enters a chantier or raises their own role on it alone (`project/MemberRules`).
- A name the gérant did not give (`stopped_at`) does not count and is not deleted: it waits in « Mes actions » (`ROLE_TO_NAME`) and on the tab « Règles », where he confirms or removes it.
- **HYDRA chooses the circuit** (D351, `CircuitChosenByHydraTest`) of a payment, an order and a request of the chantier, from `ApprovalRuleService.findRule`, wherever it is sent from. `/api/processes/start` serves a signalement of the chantier only.
- **An approval belongs to one payment** (D351, `cash/movement/ApprovalOfPayment`, `ApprovalOfThisPaymentTest`): same amount, person and chantier, used once. Its number is written by the circuit, never received from a screen or a phone.
- **The amount asked is kept with the request** (D354, `process_instance.asked_amount`): a payment and an order. For an order, a higher amount is a new request; empty means that its price was not known.
- **Nobody who left** (T334, `NobodyWhoLeftTest`): a new step goes to an active account, somebody present first (`run/StepAssignee`). Nobody of the role: `chain/ApprovalChain` passes the step when a visa comes later, else the gérant has it; the reason is written.
- **Somebody leaves** (T336, `run/WorkLeft`, `/api/work-left/{person}`, `WorkLeftTest`): the window « Désactiver le compte » counts the open tickets and the approvals that wait for the person. The gérant gives them; each goes only to who may do it, the rest stays counted.
- « What waits for me » has one definition, `MyActionsSql`: the bell, « Mes actions » and the home page read it (D155), and « Qui bloque quoi » reads it for the company and for each person (D196). A new kind goes there, in `ACTION_TYPE_LABELS` and in `home-lines.ts`. `MONEY_CHECK` (T125): money received or sent that its author may not validate alone. A bill to issue or to hand in is one of these lines (T314, V210). When somebody else has already decided, the list shows the sentence of the server and removes the line.
- « À décider » (T69) shows and groups the visas; it never approves by another way than `ProcessService.completeStep` (DL1–DL8).
- `ProcessService` is only a door: read the class of `run/` or `template/` that it calls.

- Which step comes next, and why, is asked only to `chain/ApprovalChain`; only `chain/StepOpener` opens a step (T163, `circuit-par-taille.md`). « Essayer » uses the same class.

## 4. Read next, in this order
1. `docs/core/FOUNDATION-STEPS.md` F7 — D135
2. `docs/core/ROLES-ROUTINES.md`
3. `docs/modules/process/reprendre-une-demande.md` — take back a request, one lock for every decision: rules RD1–RD8
3. `docs/modules/process/une-seule-boite.md` — the one inbox, families, problems: rules BX1–BX5, D347
3. `docs/modules/process/qui-bloque.md` — « Qui bloque quoi », rules QB1–QB8, D196
4. `docs/modules/process/decider-dans-la-ligne.md` — deciding in the line, several at once, rules DL1–DL8, D199
5. `docs/modules/process/circuits-configurables.md` — T106. Built: a request keeps the circuit it started with (§2, V128). Proposal: blocks, strategy, person

Older notes from November 2026, useful for detail; **the code and the documents above win**:
- `backend/docs/process-engine.md`
- `backend/docs/process-project-assignees.md`
- `backend/docs/process-security.md`
- `backend/docs/PAYMENT_APPROVAL_DESK.md`
- `frontend/docs/ui-process-templates.md`

Who may act on a running request (T52, `ApprovalPersonTest`): **stop** it = its author, the gérant or an admin of the chantier; **give a step** to someone else = the gérant or an admin of the chantier (D351, §3).

## 5. State and next step
Split `ProcessService` in small steps (T14): the approval models are out, in `process/template/`; the requests come out in `process/run/`. Classes: `TemplateReads`, `TemplateWriter`, `TemplateSteps`, `TemplateConditions`, `TemplateSentence`, `ProjectTemplates`; `ProcessAccess` says who may use them. In `run/`: `RoleAssignees` (who approves on a chantier), `RolesNeeded`, `StepAssignee` (which person receives a step), `StepRights` (who may act), `StepReassign`, `RequestReads`, `ApprovalDesk`, `MyTasks`, `RequestStart` (start and stop), `StepApproval`, `StepRefusal`, `DocumentOwner`. `ProcessService` is now only the door and the shapes of the answers. `ApprovalLifeTest` (T46) holds today's behaviour through the page addresses: it stays unchanged during the split.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `ProcessService.java` | 557 |
| `process-builder.component.ts` | 643 |
| `approval-desk.component.ts` | 372 |
| `ProcessController.java` | 423 |
