# The advance of a subcontractor, repaid little by little (T167, D283, V158)

> Built on 25/12/2026. The study: `argent-du-sous-traitant.md` §2, AS5 and AS6. Every figure is invented.

## Why
We give 10 000 at the start. HYDRA took it back whole at the first situation: 7 800 to pay instead of 13 800. The contract often says « 10 % of each situation ».

## The example
Work 40 000 · retention 2 000 · given or paid for him 5 200 · **due 32 800**. He received 25 000, of which 10 000 as an advance.
| The contract says | Repaid | Still open | To pay now |
|---|---|---|---|
| At once (default, the rule of before) | 10 000 | 0 | **7 800** |
| 10 % of each situation | 4 000 | 6 000 | **13 800** |
| 2 500 per situation | 2 500 | 7 500 | **15 300** |

The account adds one line: due − paid **+ advance still open** = left to pay.

## Rules
| Rule | What | Where |
|---|---|---|
| AV1 | One calculation, in the database. The account, « À payer », « Tiers », the forecast, « Accueil » and the PDF read it | `hydra_sub_advance`, `hydra_sub_left` (V158) |
| AV2 | A situation repays the advances paid up to its last day. A situation from before the advance repays nothing | same |
| AV3 | A person with « Valider un attachement » changes the rule, or the amount of one situation, with a reason. Before the signature and the first situation the rule needs no reason | `AdvanceService` |
| AV4 | The part still open is never more than the work left to do. When the work ends, or the retention is released, nothing stays open: HYDRA never pays more than the contract because of an advance | `hydra_sub_advance` |
| AV5 | A contract started before HYDRA: « Dont avance encore à reprendre » is a part of « Déjà payé ». Empty changes nothing (T55) | `OpeningService` |
| AV6 | His advance is followed on his contract only: no more in « Avances ouvertes » nor in the alert of old advances, where it was a second total | `AdvanceQuery`, `AlertQuery` |
| AV7 | Before an advance leaves: what will be open. Larger than the work left: red, « Avance trop grande ». Above the cap of the contract: orange. It never blocks | `SubcontractorDue` |
| AV8 | **One figure for what must still come back** (T365). The page of the chantier says the figure of the contract: his advance still open, or what he has above his due. Before, it said the money given, with nothing taken off for his works | `SiteMoney.stillOut` |

- **A payment is an advance only when it is marked « Avance ».** « Faire une avance » on the contract marks it. An older payment that nobody marked is repaid at once.
- AS6 put the advance before the material. On the page it comes after « Dû »: it is money he already holds, not a deduction from his work.

## Short plan (as built)
- Data: V158, four columns of `sub_contract`, `sub_attachment.opening_advance`, table `sub_advance_word` (one row per amount changed by a person).
- Back: `subcontract/AdvanceService`, `AdvanceController`: `GET|PUT /api/subcontracts/{id}/advance`, `PUT /api/subcontracts/attachments/{id}/advance`. Read `SUBCONTRACT_READ`, change `SUBCONTRACT_VALIDATE`.
- Front: `features/subcontract/advance.component.ts` (tab « Compte »), `advance-way.component.ts` (also in « Nouveau contrat »).
- Touches: changing one amount, 3. Nothing to do when the proposal is right.
- Tests: `AdvanceRepaidTest` (8), `advance.spec.ts` (3).

## Not done
A repayment that starts only after a share of the work (« from 30 % ») is written with « Changer » on the first situations. To add if a real contract asks for it.
