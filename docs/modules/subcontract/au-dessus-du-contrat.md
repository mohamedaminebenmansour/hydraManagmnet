# Spec — work above the contract (T442)

> Owner's order of 02/01/2027 (ROAD-16, step 2). Before: one person with one sentence passed it, and the amount to pay followed. An exception to « a new control warns on the first day », asked by the owner.

- **AC1 — From the first unit.** A cumul above the quantity of the contract is said, with the quantity and the amount more: amount of the cumul less amount of the contract, each rounded as the account rounds it. Nobody is stopped.
- **AC2 — Above the accepted limit** (`SUB_OVER`, 20 % on the first day): the mode « Demander une deuxième personne ». The person who wrote or changed the attachement gives a reason; the paper **stays a draft** and waits.
- **AC3 — A draft counts nowhere.** So while it waits it is not « à payer » on the account, « À payer », « Tiers », his phone, « Égal ou pas ? », and it cannot be paid. The **whole paper** waits: to have the rest paid now, take the extra metres off and put them on the next one.
- **AC4 — Who confirms.** Another person with the right to validate, who wrote nothing on this paper. In « À faire »: « Travail au-dessus du contrat à confirmer », never for the person who asked. Validating it as it is = confirming. Changing a quantity makes this person a writer, and the question begins again.
- **AC5 — The gérant may confirm alone**, with a reason. The reason, the name and the day are kept (« Qui a continué malgré un contrôle »).
- **AC6 — A signed avenant removes the question**, because the quantity of the contract goes up.
- **AC7 — The sets**: small = a reason; medium and large = a second person. A company that chose a mode itself keeps it.

Code: `AttachmentService.validate`, `Control.Mode.SECOND`, `ControlGate.second`, V249 (`sub_attachment.over_asked_by`, `over_asked_at`, `over_reason`). Test: `AboveContractTest`.
