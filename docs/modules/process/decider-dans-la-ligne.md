# Spec — Deciding in the line, and several at once (T69)

> Decision **D199** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3). Design study of December 2026, `docs/product/design-study-2026-12/1-COMPONENTS.md` §6. The owner delegated the
> choices: each one is the recommended option, written here so the owner can change it. Pages: `/` and `/mes-actions`.

## 1. Purpose
The gérant approved a payment in three clicks and came back to the list each time. One line now shows what is needed to decide, with « Valider » and « Refuser ». Click budget
(DS-03): 1 to approve, 2 to refuse with a ready reason.

## 2. Rules
- **DL1 — Same items.** The lines come from `MyActionsSql`, like the bell. « À décider » holds payments and orders; the other kinds stay in the list, never twice (`others=true`).
- **DL2 — The server decides, not the screen.** « Valider » and « Refuser » in the line call the addresses of the approval page. Rights, own request (D135), required paper, balance: nothing changed.
- **DL3 — What to look at** (`PaymentLooks`): no paper, no linked document, an invoice accepted with a gap, the same amount to the same person within 7 days, a RIB new or waiting,
  a delivery note already seen, an open advance, a box still held. The approval page keeps the full sentences.
- **DL4 — Several at once has limits.** Only payments, only a visa, with a paper and nothing of DL3. Decided alone: a request of the approver, a circuit of two visas or more, an amount above
  « une autre personne valide » of the company (`cash_self_post_limit`, 1 000 TND by default). An order is never in the group: its lines must be read.
- **DL5 — Each one alone.** The group sends each visa through the same approval, in its own transaction, after reading its state again. What is not in order is left out even when it is sent. One
  refusal does not stop the others, and its reason is shown on its line. 50 at most.
- **DL6 — No « Annuler ».** A visa is a decision and stays in the history. The group asks one question first, with the names and the total. A refusal always has a reason: three ready ones, or written.
- **DL7 — One click counts once.** Of two clicks at the same moment the second waits, then is told that the step is done (row lock in `StepApproval` and `StepRefusal`).
- **DL8 — Mine, then the steps of others.** The gérant may do every step, so his list mixed his visas with « Envoyer » and « Exécuter » of the finance, on the same line just after « Valider ».
  His own come first; the others are a second group « À la place d'un autre », with whose step it is, a plain button, never in a group, and one question before « Exécuter ».
- **DL9 — « Voir » opens the order here** (T343). Supplier, chantier, delivery date, lines, prices and the last price of the supplier, in the side panel, with « Valider ». The page gives the content
  (`stock/order/order-look.component`), so the shared list knows nothing of orders. A payment keeps its own page: it has more papers.

## 3. API and tests
`GET /api/my-actions/decisions?type=&page=&size=`, `POST /api/my-actions/decisions/approve {steps}`. No table, no right, no migration.
Tests: `process/DecisionTest` (rights, own request, limits, paper, balance, double click, yes and no together, other company), `shared/approval/decisions.spec.ts`, `decision-order.spec.ts`,
`my-actions-decisions.spec.ts`, `home.spec.ts`.

## 4. For the owner to confirm
- The amount limit of DL4. The company has no separate limit for a group: the existing one is used because it is strict. Raising it also lets one person post more alone.
