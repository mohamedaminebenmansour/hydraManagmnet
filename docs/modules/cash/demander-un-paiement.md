# Asking for a payment, and who approves it (T156, D274)

**The request comes from who knows the work; the money leaves after the right people said yes, and only them.** Before, the gérant approved every payment, 80 TND like 80 000.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| DP-A | One button, « Demander le paiement », on an invoice, on a subcontractor's account, and a press on a line of « À payer ». It opens the one money form, filled | `facture-detail`, `contract.component`, `payables.component` |
| DP-B | Four acts: ask, « le travail est fait » (chef de projet), finance checks and pays, the gérant from the limit. Asking by the chef de projet of the chantier **says** the work is done: the act is written with their name and the hour, nobody presses twice | step key `SERVICE`, `RequestStart.saidByAsking` |
| DP-B2 | One person may hold two acts, never all of them: who asked and said the work is done cannot pay too. The gérant may, and it is recorded | `StepRights.aloneOnPayment` |
| DP-C | Three circuits, one press in « Réglages », « Entreprise », « Paiements ». « Équilibrée » is proposed. The limits can be changed | `cash/circuit/PayCircuit` |
| DP-D | Before saving: « Sur 8 paiements des 30 derniers jours, 6 auraient demandé le gérant ». Nothing is written | `POST /api/cash/pay-circuit/effect` |
| DP-E | The amount compared is the total to the same person, on the same chantier, over 30 days (D138): paid, or waiting for a yes. Refused, withdrawn and reversed payments do not count. Payments without a named person are added together too, by kind of cost (T174). The form says it when this total changes who approves | `PayTotal` |
| DP-F | A running request keeps its circuit (D244). A refusal comes back to who asked, with the reason | `process/run/` |
| DP-N | « Le travail est fait » is not asked twice (T174): a validated attachement whose work still covers the payment, or a delivery received and invoiced without a difference, says it, with the name of who signed. An advance is always asked; « Stricte » always asks the chantier | `WorkProof`, `StepProof` |

| Circuit | Finance alone | Chantier, then finance | The gérant too |
|---|---|---|---|
| Souple | up to 5 000 | — | above |
| Équilibrée | up to 1 000 | up to 10 000 | above |
| Stricte | — | up to 1 000 | above |

- The limit itself is inside: 1 000,000 is « finance alone », 1 000,001 is not.
- **Nothing changes until the gérant chooses.** « Le gérant valide tout » is the circuit of before and can be taken back at any moment.
- The three circuits are ordinary circuits of the one engine (`process_template`, keys `PAY_SMALL`, `PAY_MIDDLE`, `PAY_LARGE`, priority 900 to 902). A circuit the company built itself still passes first, and the page says so.
- DP-E also counts for the circuits a company built itself: ten payments of 900 are one of 9 000, whoever wrote the rule.
- A chantier without chef de projet: the gérant says the work is done. The page counts these chantiers before saving.
- The bon de paiement prints each act with its person and its hour, as before.

## Short plan (as built)
- Data: V149, three columns of `company_profile` (`pay_circuit`, `pay_finance_upto`, `pay_owner_above`). No new table.
- Back: `cash/circuit/` (`PayCircuit` pure, `PayCircuits`, `PayTotal`), `/api/cash/pay-circuit`. Right: `PROCESS_ADMIN` (the gérant).
- Front: `features/entreprise/pay-circuit.component.ts`; the act `SERVICE` in « À faire » (« Travail fait »).
- Touches: choosing a circuit, 2. Asking from an invoice, 2 when nothing changes. Saying the work is done, 1.
- Tests: `PayCircuitTest` (14), `pay-circuit.spec.ts` (3).
- `WorkProofTest` (3): DP-N.
