# A circuit that fits each company (T163, D277)

**A company of 3 and a company of 60 do not have the same levels.** Three ready sizes, one press, then « Personnaliser ». Page: Réglages, Entreprise, « Commandes » (`/entreprise?onglet=commandes`). Why: `docs/modules/subcontract/argent-du-sous-traitant.md` §5 to §7 (DM, VA).

## The three sizes, for an order
| Size | Without visa | Levels, in order |
|---|---|---|
| Petite | up to 1 000 TND | gérant |
| Moyenne | up to 1 000 TND | chef de projet up to 10 000, then gérant |
| Structurée | up to 1 000 TND | chef de projet up to 10 000, direction up to 50 000, then gérant |

Every role and every limit can be changed; one to five levels. Example, 600 m of pipe at 60 TND = 36 000 TND: the gérant · chef de projet then gérant · chef de projet then direction.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| CT-1 | A level nobody holds on the chantier, or that only the asker holds, is passed over, and the reason is written on the request (DM2) | `ApprovalChain`, step `SKIPPED` + `note` |
| CT-2 | **The last visa is never passed over.** Nobody holds it, or only the asker: it waits, says so, and the gérant has it | `ApprovalChain`, `StepOpener` |
| CT-3 | « Le premier qui peut décider » (`HYBRID`): it stops at the first level whose limit covers the amount (DM1). The limit itself is inside, to the millime. Said by the gérant: it ends | `decide_upto` |
| CT-4 | One doubt of the checks (« Contrôles », accepted with a warning or a reason) sends it to the next level, with the words of the doubt | `ProcessSubjectHandler.doubts` |
| CT-5 | « Chaque niveau signe » (`MANUAL`): every level somebody holds signs, whatever the amount | `process_template.way` |
| CT-6 | « Automatique » exists in the engine for what spends nothing. For an order or a payment it is refused by the screen, the server **and** the database (VA1) | `ck_process_template_money_way` |
| CT-7 | No answer (DM6): after the delay of the step (2 days) a reminder; after twice, the replacement; after three times, the level above. Written each time. **Silence is never a yes**: the last visa goes to the gérant and waits | `LateSteps`, every 30 minutes |
| CT-8 | A payment is reminded and given to the replacement, and never leaves its level | `LateSteps.above` |
| CT-9 | The amount is the total of the same supplier, on the same chantier, in 30 days (D138): cutting an order in small ones changes nothing | `PurchaseOrderApproval` |
| CT-10 | A running request keeps its circuit, its way and its limits (D244) | `process_version` |
| CT-11 | Nothing changes before the gérant chooses. A circuit the company built itself passes first; HYDRA's own one (5 000 TND) no longer answers once a size is chosen | `ApprovalRuleService` |
| CT-12 | « Essayer » asks the same class as the engine, with the people of a real chantier, and writes nothing | `CircuitTry` |

- Who pays a subcontractor or a supplier stays in « Paiements » (T156). A size does not change it.
- Two people hold the role and one of them asks: the other one decides.
- The gérant asks: he finds his own request and may approve it; it is recorded (D135).

## Short plan (as built)
- Data: V152 (`way` and `decide_upto` on a circuit and its versions, `note` and `late_stage` on a step, `company_profile.company_size`). A circuit without a way keeps the hash and the behaviour of before.
- Back: `process/chain/`: `ApprovalChain` (pure), `StepOpener` (the only place that opens a step), `LateSteps`, `CompanySize`, `SizeCircuits`, `CircuitTry`, `SizeCircuitController` (`/api/size-circuit`, `PROCESS_ADMIN`); `run/RequestEnd`.
- Front: `features/entreprise/size-circuit`, `circuit-try`; the reason is shown in « À décider » and in the steps of a request.
- Touches: 2 to choose a size (the card, « Enregistrer »).
- Tests: `ApprovalChainTest` (no database), `SizeCircuitTest` (the three sizes with the 600 m of pipe, the asker alone, nobody at the last visa, limits, doubt, silence, rights, two people at once), `size-circuit.spec.ts`.

## Not done
- One circuit per chantier or per contract (VA5): a chantier can only stop the circuit of the company in « Règles de validation ».
- Weekends and public holidays count in the 2 days.

## Since T164
The size also writes who decides of « J'ai besoin de… » (`CompanySize.requests`, circuit `SIZE_REQUEST`). « Personnaliser » shows both lists of levels.
