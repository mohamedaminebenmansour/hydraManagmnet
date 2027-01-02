# Spec — lists from Excel: suppliers, articles, subcontractors, stock, balances (T82, T455)

> Decision **D215** (`docs/plan-metier/39-ARGENT-LECONS.md` §9.3), base item B5. The owner delegated the choices on 23/12/2026: each one is the recommended option, written here so the owner can change it.

## 1. Purpose
A company arrives with its list of suppliers and its list of materials in Excel. Typing 80 names by hand takes a day and creates doubles. Here: one file, one look, one confirmation.

## 2. Rules
- **IX1 — Nothing is written before the confirmation.** The file is read and shown, line by line, with what will happen to each line. The file itself is not kept.
- **IX2 — An import only creates.** A line that is already in HYDRA is left as it is: never an update, never a merge. Running the same file twice creates nothing.
- **IX3 — Four answers per line.** « Sera créé » · « Déjà là » (same tax id or name, in HYDRA or higher in the file) · « À vérifier » (a similar name in HYDRA or higher in the file) · « À corriger » (a name, a unit or a
  tax id that cannot be accepted, with the reason). Fixed rules on the words, no learned model; the similar record is always named.
- **IX4 — A similar name waits for a person**: « C'est le même » (not created) or « Créer quand même » (created, and the history says why). No answer = no import.
- **IX5 — Figures decide for articles.** DN110 and DN160 are two articles, whatever the words. Two suppliers with the same name and two different tax ids are « À vérifier ».
- **IX6 — A line to correct is left out**, said on the screen, and does not stop the others. Everything else is created together or not at all, and every rule is checked again at the confirmation.
- **IX7 — A RIB never comes from a file.** It is entered on the third party and approved by a second person (V1.6). The page says so when the file has such a column.
- **IX8 — Same rights as by hand**: `PARTY_MANAGE` for third parties, `ITEM_WRITE` for articles (T136), `SUBCONTRACT_WRITE` and `SUBCONTRACT_VALIDATE` for contracts, `STOCK_MOVE` for quantities, `BANK_RECONCILE` and `CASH_GAP_DECIDE` for balances (the gérant). Taking back asks the same. 500 lines and 5 Mo at most.
- **IX9 — The columns are found by their title**, in any order, with the usual words (« Raison sociale », « MF », « Unité »…). The page shows which column was read as what, and which were not used.

- **IX10 — One button takes an import back** (T455, « Annuler cet import », on the result and under « Voir ce qui est déjà importé »). Everything the file created goes, or nothing does. A third party or an article is deleted; a contract and its
  starting position are archived; a quantity and a balance get their opposite line, so both stay readable. The import stays in the list with who took it back and when.
- **IX11 — Not once one line was used.** A payment, an order, a movement, an attachement, a count or a statement after the import: the button refuses, names the first three and the reason. What was there before the import does not count.
- **IX12 — A subcontractor already at work is one line: one contract on one chantier.** HYDRA writes the contract with one line « Travaux du contrat » in dinars HT (the quantity is the amount, so nothing is rounded) and its starting position (T55):
  work done HT, money paid TTC. The line shows what is left to pay, calculated as his account does. Empty: TVA 19 %, retention 5 %, said on the line. Unknown chantier, similar name, work above the contract = « À corriger »: money is behind it, so nothing is guessed.
  A payment HYDRA already knows must be inside « Déjà payé »: else the import stops and names the line.
- **IX13 — The stock on hand is one line per article and place**, written as a correction of stock (ADJUST, « Stock de départ »). The articles come before, with their own list. No place = the central store, made if there is none. An article that already moved in this place
  is « Déjà là »: a count corrects it. Two lines for the same article and place are not added up: a person does it.
- **IX14 — The balances**: each account and each cash box that exists, by its name. A bank account: as in « Mise en route » (ME-11). A box: only while nothing moved there and nobody counted it. Both are in « Soldes de départ », to compare with a paper.

## 3. Columns
| File | Needed | Optional |
|---|---|---|
| Third parties | Nom | Type (fournisseur, sous-traitant, autre; empty = the choice made on the page), Matricule fiscal, Téléphone, Adresse, Ville, RNE |
| Articles | Désignation, Unité | Code, Autres noms (separated by « ; ») |
| Subcontractors | Sous-traitant, Chantier, Montant du contrat HT | Travaux faits HT, Déjà payé TTC, TVA %, Retenue de garantie %, N° de contrat, Objet, Signé le, Au |
| Stock on hand | Désignation (or Code), Quantité | Dépôt ou chantier, Unité, Compté le |
| Balances | Caisse ou compte, Solde | |

The usual ways to write a unit give the unit of HYDRA (m3 → m³, ml → mL, pce → pièce). An unknown one is kept as written.

## 4. API and screen
`GET /api/imports/{parties|items|subs|stock|cash}/template` · `POST …/preview` (file) · `POST …` (lines and answers) · `GET …/done` · `POST …/done/{id}/undo`. Tables `list_import`, `list_import_line` (V254): what each import created, never the file.
Back: `imports/` (`ImportFile` reads the titles; one class per list: `PartyImport`, `ItemImport`, `SubImport`, `StockImport`, `CashImport`; what they share: `ImportDesk`; a new list is one class that implements `ListImport`), `subcontract/ContractImport`, `common/SheetRows` (Excel or CSV to rows, shared with the bank statement), `common/WordMatch` (shared with the articles of the bordereau).
Front: `features/imports/`, pages `/tresorerie/parties/importer` and `/stock/articles/importer`, opened from « Tiers » and « Articles »; `/importer/{subs|stock|cash}`; all five from « Mise en route », in the order they need each other.

## 5. Tests
`imports/FirstDayImportTest` (the three new lists, the amounts of the account, taken back or refused), `imports/ExcelImportTest` (each answer, both kinds, twice the same file, rights, two companies), `common/WordMatchTest`, `import.spec.ts`.

## 6. Not in this step
Filling the empty fields of a record that exists. The client's contracts and their décomptes: « Situation de départ » of the market, one by one. Prices: they come from orders and invoices.
