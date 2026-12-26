# What is missing, before (T42, D306)

> Road step 34 (`docs/product/ROAD-2.md`). Gates G0 and G7 of `docs/plan-metier/53` §6. No migration.

**Why.** A subcontractor starts, and only at his first bill somebody sees that the contract was never signed. A month is closed, and only later the invoice of a delivery is looked for. HYDRA knows these things already. It says them **before**, in two short lists.

## Rules
| Rule | What HYDRA does |
|---|---|
| MB1 | Nothing is ticked by hand. Both lists are calculated each time from what is already written. A thing that arrives disappears from the list alone |
| MB2 | Each line opens the page that corrects it |
| MB3 | **Before the work of a subcontractor**, on the page of his contract: the signed contract and its scan, the agreement of the public buyer, the answers of the contract (and the second reading of the ones about money), who brings what, his guarantee |
| MB4 | It says the day: « Il commence le vendredi 8 janvier, dans 13 jours ». Everything is there: one green line. The site works for him already: « Le travail a commencé » |
| MB5 | On « Accueil » of who validates his work, one line from 7 days before the start (a setting), or as soon as the site works for him, until his first attachement is validated |
| MB6 | At his **first** attachement: control `SUB_NOT_READY`. What the older controls say (not signed, no agreement of the buyer) is not said twice |
| MB7 | **Before the month closes**, four more lines on « Valider le mois »: deliveries of the month without a validated invoice (`MONTH_DELIVERY`), attachements of the month not validated (`MONTH_ATTACHMENT`), messages of the month not closed (`MONTH_MESSAGE`), differences with the Excel without a name (`MONTH_EXCEL`). Boxes not counted were there already, and block (V1.4) |
| MB8 | Each of the five is a control of the company (« Entreprise », « Contrôles »): say nothing, **say (first day)**, ask a reason, block. A blocked month is still closed by the gérant alone, with a reason (D140) |
| MB9 | Closing anyway keeps, for ever, the whole list of that day and the reason: the page of the closed month shows « Ce qui manquait à la clôture » |
| MB10 | A closed month with nothing missing: empty list, one press |

**The site is asked nothing more**: every line is for the office.

## Screens: the one question
| Screen | The question | Presses |
|---|---|---|
| Contract of a subcontractor, top of the page | « Il peut commencer ? » | 1 to the place that corrects |
| « Accueil » | « Un sous-traitant commence, il manque des choses : je regarde ? » | 1 |
| « Valider le mois » | « Je ferme novembre avec ça ? » | 1 to close, or the reason and 1 |

## Choices
- A delivery counts by the day it arrived. Without invoice = no **validated** invoice covers it all: a draft invoice is not a proof (and has its own line).
- The guarantee « pas nécessaire » is an answer. HYDRA never says that the law asks one: `papiers-du-sous-traitant.md`.
- The other lines of « À regarder » (drafts, payments without invoice, RIB…) stay what they were: said, never settable. Too many settings help nobody.
- No workflow template was made (`53` §6 imagined one): a circuit asks a person to press « c'est bon »; a calculated list cannot be wrong and asks nobody.

## Tests
`period/WhatIsMissingTest` (month), `subcontract/BeforeWorkTest` (contract, home, first attachement), `month-review.spec.ts`, `contract-ready.spec.ts`. Played: `SCENARIOS-2.md`, story `42-what-is-missing.mjs`.

## Not in this step
- His insurance and his CNSS paper have no place of their own on the contract: they are asked with each payment when the contract wants them (`SUB_PAPERS_DUE`).
- A chantier without a client market is not looked at (G0 of the market itself).
- Questions: none. Nothing here says what the law asks.
