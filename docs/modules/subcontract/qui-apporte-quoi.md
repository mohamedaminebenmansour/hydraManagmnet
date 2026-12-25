# « Qui apporte quoi »: the contract says it once (T165, D280)

**Before, each exit of stock opened the same discussion: do we deduct it, and at which price?** Now the contract says it once, in one small table, and an exit proposes the right decision by itself.

## Rules
| Rule | What HYDRA does | Where |
|---|---|---|
| QA-1 | Six things: material, machine, driver, fuel, lodging, other. For each: *he brings it · we give it · given and deducted (at this price) · to decide* (AS2) | `SupplyTerms` |
| QA-2 | One price for all the material means nothing: an article is said apart, with its price per unit of the stock. An article wins over its kind. Without a price, material and fuel take the last order price, as today | `SupplyTermService.check`, `SupplyTerms.item` |
| QA-3 | Three places: the company, the chantier, the contract. The nearest **whole table** counts (VA5). The signature copies it into the contract and freezes it: the database refuses the rest | `SupplyTerms.of`, `hydra_supply_frozen_guard` |
| QA-4 | A stock exit to him proposes the decision and the price of the contract. A person links it with one press. Deciding against the contract, or at another price, asks why | `ChargeService` |
| QA-5 | Nothing said, or something he had to bring: « à décider ». Never a deduction by a guess (ST7) | `SupplyTerms.item` |
| QA-6 | The storekeeper reads it on the exit form before giving, and « J'ai besoin de… » says it too, without any amount. A thing he must bring himself goes one level higher (BE-4) | `/supply/said`, `SiteRequestAnswers` |
| QA-8 | Lent on the sheet of the day (FJ17): hours of a machine, of a driver (by the name of the trade), of other people, litres of fuel. Each follows its row. The price is the one of the contract, never what an hour costs us; without one, a person writes it | `SupplyTerms.lent`, view `sub_lent` |
| QA-9 | Proposed once, with its day and who wrote it. One press links all that the contract settles (price said, or lent free); the rest waits for a person | `ChargeService.linkReady` |
| QA-10 | The deduction keeps its own copy of the hours. A sheet changed later changes no money: the line says « la fiche dit maintenant 6 h », and a person takes it off and links it again | `sub_charge.quantity`, `AccountQuery.CHARGE_SQL` |
| QA-11 | The same thing by two ways is said, and never linked by the one press: fuel also given from the stock to him, a hired machine whose renter was already paid for him | `ChargeService.lent` |
| QA-7 | No table anywhere: the one rule of the contract counts, exactly as before. A contract signed before this page keeps it too; a person who validates may copy the paper once | `SupplyTerms.of` |

Four ready tables (`plan-metier/27` §3.2): **Clé en main** (he brings all), **Travail + appui** (material, machine, driver, fuel given and deducted; he has his lodging), **Régie** (the same given free), **Forfait** (material given free, he brings the rest).

An article is fuel by its name: gasoil, gazole, diesel, mazout, essence, carburant, fuel. A price in another unit than the exit is not used: a person writes it.

## Short plan (as built)
- Data: V155 (`sub_supply_term`; `sub_contract_check.supply_frozen_at`).
- Back: `SupplyTerms` (reads), `SupplyTermService` (writes, freezes), `SupplyTermController` `/api/subcontracts/supply`.
- Front: `supply-table.component` at the end of the tab « Contrat » of a subcontractor; « Tout le chantier » and « Toute l'entreprise » in the same place.
- Permissions: read `SUBCONTRACT_READ`; contract `SUBCONTRACT_WRITE` (signed: `SUBCONTRACT_VALIDATE`, once); chantier `SUBCONTRACT_VALIDATE`; company `ORG_SETTINGS`.
- Touches: 2 for a contract (a ready table, « Enregistrer »), 1 to link an exit.
- Tests: `SupplyTermTest`, `LentToHimTest` (T168), `supply.spec.ts`, `lent.spec.ts`.

## Not done
- Lodging is not on the sheet of the day: it stays a payment made for him. A payment made in his place still follows the one rule of the contract.
- After the signature the table does not change, not even by an avenant: a different case is decided line by line, with its reason.
- « Régie » looks like lent workers: a question for the lawyer (`argent-du-sous-traitant.md` §8). HYDRA states nothing.
