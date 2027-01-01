# Papiers du mois : the drafts of the attachements and of the décompte (T380)

`/papiers-du-mois`, a button of « Marchés clients » and of « Sous-traitants ». For who prepares them: `SUBCONTRACT_WRITE` or `MARKET_WRITE` on the chantier, each person for the contracts they may write.
It answers: the month ends, what do I pay each subcontractor, what do I ask the client, and what is missing? Before: open each contract, press « Nouvel attachement », « Prendre les quantités du chantier », for each. Now: one page, one press.

| Rule | |
|---|---|
| PM1 | One chantier, one last day. Proposed: the last day of the month before until the 10th, then today. Never a day to come. |
| PM2 | One card for each subcontract, then one for the market of the client. The quantity is the cumul accepted on the chantier until that day, minus the cumul already validated or issued: nothing is billed twice. Metre or m³: the unit of the line of the contract, never converted. |
| PM3 | The figures are those of the page of the contract (the same code: `AttachmentService.preview`, `DecompteService.preview`). |
| PM4 | The ordinary trench may go **down**, when its rock was paid as an ordinary trench before the price of the rock was said (`../line/prix-du-rocher.md`): the metres are taken back on the paper that pays the rock. Any other cumul of the site under what is billed is **said, never taken back alone**. |
| PM5 | « Préparer le brouillon » writes a draft. **Nothing is validated, nothing is issued**: that stays on the page of the contract, by who has the right. Nobody signs or is paid because of this page. |
| PM6 | A draft that exists is never changed here. The page says what the chantier has more or less than the draft; the person opens it. |
| PM7 | What is missing is a list, before and after: entries still to verify, work that nobody gave to a subcontractor, an accepted work in no line of the market, two lines on one article (typed by hand), rock without price or without answer, and the controls of the company (« Contrôles »). |
| PM8 | Nothing new: the card says it, with the last paper. A paper that already goes further than this day: no draft. |

Code: `draft/MonthPapers` (the page), `draft/MonthPapersController` (`/api/month-papers`), `market/MarketDraft`, `subcontract/ContractDraft` (one contract each), `place/RockDue.take`. No table. `market` and `subcontract` never read `draft`.
Screen: `features/draft/`. Tests: `MonthPapersTest`, `month-papers.spec.ts`, robots `frontend/e2e/stories/401-price-of-the-rock.mjs` and `409-the-month.mjs`.
Not done: a reminder on the last day of the month; the deductions (materials given) stay on the page of the subcontractor.
