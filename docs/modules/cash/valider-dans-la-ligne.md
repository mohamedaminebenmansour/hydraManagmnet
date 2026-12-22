# Decide a payment in its line (T68)

**Who**: the gérant and finance. **Before**: one page per payment, 4 clicks, and the warnings seen by the sender were not shown to the approver.
**Now**: « Valider » and « Refuser » are in the line, on « Aujourd'hui » (the first 3) and in « À faire » filtered on « Paiement » (20 at once).

| Rule | What | Where |
|---|---|---|
| VL1 | The list is the one of « Mes actions » (`MyActionsSql`). No second rule of « who approves » | `cash/operation/PaymentDecisions` |
| VL2 | The approver sees the same warnings as the sender: `OperationPreview.check`, the payment itself excluded | same |
| VL3 | A step of another person is said (« Le faire à sa place ») and comes after the steps of my job | `Decision.mine` |
| VL4 | « Valider les n en règle » takes only: my step, a document, no warning, and never « Paiement fait ». Visas leave one after the other through the normal address, so every rule is applied to each | `clearOnes`, `DecisionsComponent` |
| VL5 | Not enough money stops only the last step: before it, the money may still arrive | `canApprove`, `lastStep` |
| VL6 | A refusal needs a reason; the asker reads it on the payment | `REFUSALS`, `movement-detail` |
| VL7 | A step is decided once: `for update` in `StepApproval` and `StepRefusal`. The second person is told | `process/DecisionOnceTest` |
| VL8 | The author takes his request back until the gérant approved it (« Reprendre ma demande »): the payment is a draft again, a purchase order too | `RequestStart.cancelInstance`, `canTakeBack` |
| VL9 | An error of the server is an error on the page: `ProcessService` (front) no longer hides it | `decision.spec.ts` |

No migration. API: `GET /api/cash/decisions?page&size`. Tests: `PaymentDecisionsTest`, `DecisionOnceTest`, `decision.spec.ts`.
Not in V1: deciding purchase orders in the line (same idea, other facts to show).
