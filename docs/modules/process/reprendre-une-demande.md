# Taking back a request (T77)

A request sent by mistake waited until somebody refused it, and a request that was stopped left its payment or its order blocked for ever. Now its author takes it back.

| Rule | What | Where |
|---|---|---|
| RD1 | « Reprendre ma demande » on the page of the payment: its author or the gérant, while nobody has done the step APPROVE | `OperationQuery.Draft.canTakeBack`, `movement-detail` |
| RD2 | After the visa of the gérant the author no longer takes it back (`ALREADY_APPROVED`): the money may be on its way. The gérant still can | `RequestStart.cancelInstance` |
| RD3 | The document is free again: a payment is a draft without request, any other document gets `onRejected` with « Demande retirée ». It is corrected, sent again or given up | `MovementApproval.handleProcessWithdrawn` |
| RD4 | One lock for all: approving, refusing and taking back lock the request, then its step. The second click reads the decision of the first | `StepApproval`, `StepRefusal`, `RequestStart` |
| RD5 | A page never says « validé » after a refusal of the server: `ProcessService` (front) gives the error back to the page | `refusal-said.spec.ts` |
| RD6 | The reason of a refusal is written on the page of the payment, not only in the history | `movement-detail` |

No migration, no new right. Tests: `DecisionOnceTest`, `refusal-said.spec.ts`.
