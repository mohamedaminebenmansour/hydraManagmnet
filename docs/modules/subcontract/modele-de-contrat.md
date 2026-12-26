# Contract models in French and Arabic (T179, ROAD-2 step 33, decision D308)

> Why: a contract is typed again in Word each time, an old number stays in it, and the figure and the words do not agree. HYDRA already knows the parties, the prices and the answers. It fills the text the company chose; people print it, sign it and scan it. Study: `docs/product/voice-and-contracts-2026-12/4-CONTRACTS.md` (CK-4 to CK-9).

## The one question of each screen
| Screen | Question | Answer in one press |
|---|---|---|
| Contract, tab « Contrat », before the signature | « Avec quel texte ? » | a model: « Faire le texte » |
| After it | « Est-ce que ce texte dit vrai ? » | « Ouvrir le PDF », then print, sign, scan, « Marquer signé » |
| « Modèles de contrat » | « Qu'est-ce que notre société écrit toujours ? » | « Enregistrer la version 3 » |

## Rules
| Rule | What HYDRA does |
|---|---|
| CM1 | A model belongs to the company. It has a French and an Arabic text, and **versions**: a change makes a new version, the old one is never changed nor deleted. A model may be stopped (« Ne plus proposer »), never deleted. |
| CM2 | The contract keeps the text it was made with, word for word, with its price table: changing the model, the answers or a price later changes no text already made. |
| CM3 | A number comes from HYDRA, through a word between braces (`{retenue}`). A number typed in a model is said to the writer (« Un nombre est écrit dans le texte : 10 % »), never refused. |
| CM4 | The amount in figures and in words come from one number, in French (`AmountInWords`) and in Arabic (`AmountInArabic`). |
| CM5 | An answer « rien n'est écrit » **leaves its paragraph out**, and the screen names it. An answer nobody gave stays visible, « [à compléter : …] », and the list opens the place that answers. Making the text anyway: said by default, a reason or a refusal if the company wants (control `SUB_TEXT_HOLES`). |
| CM6 | « Projet » is on every page until the contract is marked signed **and** its signed scan is there. After, the page says « Copie : le papier signé fait foi ». |
| CM7 | The four starting texts say « à faire lire par votre avocat », in the list, on the contract and on every page of the project. The words go when a person says « Notre avocat a lu cette version »: name and day are kept. A new version asks again. HYDRA never says that a clause is legal. |
| CM8 | French, Arabic, or both in one PDF (the French pages, then the Arabic pages). With both, the text says which one counts. The first choice is a setting of the company. |
| CM9 | What is only for this contract goes in « Conditions particulières », added at the end. |
| CM10 | If an answer, a price or a party changes after the text was made and before the signature, the contract says so and asks to make it again. Once signed, no other text can be made (also in the database). |
| CM11 | Rights: read `SUBCONTRACT_READ`; make a text `SUBCONTRACT_WRITE`; change a model and say that the lawyer read it `SUBCONTRACT_VALIDATE`. The chantier of the contract, always. |

Example (CM4): 100 ML at 120,000 HT, TVA 19 %: 14 280,000 TND TTC, « quatorze mille deux cent quatre-vingts dinars », « أربعة عشر ألفا ومائتان وثمانون دينارا ».

## The four starting texts
Pose with our material; supply and pose; labour only; small structures (civil works). They share their articles: object, price, delay, late, material, measure and acceptance, payment, retention, papers, signature. Each article is one place filled from an answer; no article of law is quoted.

## Data (V178) and API
`sub_model` (code, label, active) · `sub_model_version` (number, title and body in both languages, lawyer: by, on) · `sub_contract_text` (the filled texts, language, which counts, price lines, version used) · `sub_text_setting` (language, which counts).
`GET/POST /api/contract-models`, `PUT /{id}`, `POST /{id}/active`, `POST /{id}/read-by-lawyer`, `PUT /settings` · `GET/POST /api/subcontracts/{id}/text`, `GET /{id}/text/{text}/pdf`.
Code: `subcontract/ContractModels`, `ContractTextService`, `ContractPlaces` (pure), `ContractPdf`; `common/TextFill` (was `letter/LetterFill`), `common/AmountInArabic`. Screens: `features/subcontract/contract-text.component.ts`, `contract-models.component.ts`.

## Tests
`ContractPlacesTest` (each answer in both languages, « rien n'est écrit »), `AmountInArabicTest`, `ContractTextTest` (old text kept, frozen when signed, « Projet » on each page, refused right, other company, other chantier, sent twice, two people), story `e2e/stories/179-contract-models.mjs`.

## Choices taken (recommended option)
- Both languages one after the other, not in two columns: the company may cut its paragraphs differently in each language.
- An avenant keeps its own paper (T177); it has no model in this step.

## Open question
Y-13: the lawyer must read the four texts, in both languages, and say which language counts for a public buyer. H-12 (labour only) stays open.

## Not in this step
No electronic signature, no legal claim by HYDRA, no negotiation with comments, no model for a purchase, a hire of machine or a client.
