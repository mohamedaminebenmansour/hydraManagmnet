# Spec — suppliers and articles from Excel (T82)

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
- **IX8 — Same rights as by hand**: `PARTY_MANAGE` for third parties, `STOCK_ADMIN` for articles. No new right. 500 lines and 5 Mo at most.
- **IX9 — The columns are found by their title**, in any order, with the usual words (« Raison sociale », « MF », « Unité »…). The page shows which column was read as what, and which were not used.

## 3. Columns
| File | Needed | Optional |
|---|---|---|
| Third parties | Nom | Type (fournisseur, sous-traitant, autre; empty = the choice made on the page), Matricule fiscal, Téléphone, Adresse, Ville, RNE |
| Articles | Désignation, Unité | Code, Autres noms (separated by « ; ») |

The usual ways to write a unit give the unit of HYDRA (m3 → m³, ml → mL, pce → pièce). An unknown one is kept as written.

## 4. API and screen
`GET /api/imports/{parties|items}/template` · `POST …/preview` (file) · `POST …` (lines and answers). No table, no migration.
Back: `imports/` (`ImportFile` reads the titles, `PartyImport`, `ItemImport`), `common/SheetRows` (Excel or CSV to rows, shared with the bank statement), `common/WordMatch` (shared with the articles of the bordereau).
Front: `features/imports/`, pages `/tresorerie/parties/importer` and `/stock/articles/importer`, opened from « Tiers » and « Articles ».

## 5. Tests
`imports/ExcelImportTest` (each answer, both kinds, twice the same file, rights, two companies), `common/WordMatchTest`, `import.spec.ts`.

## 6. Not in this step
Filling the empty fields of a record that exists. Starting quantities in stock: they need a place and a date, the first count gives them. Prices: they come from orders and invoices.
