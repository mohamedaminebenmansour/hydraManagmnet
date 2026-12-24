# Views and Excel rules (extends UX-RULES §3)

Users live in Excel. HYDRA is not a spreadsheet, but every list must feel like one,
and any data can go to Excel and come back.

## 1. One data source, many views
> **D266**: table on a computer, cards on a phone. Any other view of this table needs a written reason in the module spec: a person must not choose between seven.

Every list of records (lines, tickets, movements, ouvrages…) is defined **once**
(columns, filters, actions) and can be shown in several views. The view switcher
(icon + word) sits top-right of the list.

| View | Libellé | Use it for | Required? |
|------|---------|-----------|-----------|
| Grid | « Tableau » | Everything — Excel-like (filters, totals, export) | **Always** |
| Cards | « Cartes » | Mobile and site users; projects, ouvrages, tickets | When records have a photo or a status that matters on phone |
| Board | « Tableau Kanban » | Records with a status workflow (tickets, approvals, BC) | When there is a status |
| Calendar | « Calendrier » | Records with dates (deadlines, tests, réunions, cautions) | When there is a due date |
| Gantt | « Planning » | Planning tasks, project phases | Planning module |
| Map | « Carte » | Sites, ouvrages, incidents with GPS | When records have coordinates |
| Pivot | « Synthèse » | Totals by 1–2 dimensions (project × famille, month × article) | Money / quantity lists |

The user's last view per list is remembered. Saved views (filters + columns + sort + view
type) per user; the owner can share a view with a role.

## 2. Grid (« Tableau ») — must have
- Server-side pagination; footer shows **total of filtered rows** and sums of amount/quantity
  columns for the filtered rows, plus the sum of selected cells.
- Excel-like column filter (value list with counts + search, ranges for numbers and dates).
- Group by a column with subtotals (« Grouper par chantier »).
- Column chooser, reorder, resize, freeze first column; density compact/normal.
- Computed columns defined in code (e.g. `reste = marché − cumul`), never user formulas
  in v1.
- Inline edit only on draft rows; `Entrée` saves the cell, `Échap` cancels; posted rows locked.
- Paste a block from Excel into the grid (bulk entry): rows validated, errors shown per cell,
  nothing saved until « Enregistrer ».
- Keyboard: arrows move, `Ctrl+C` copies the selection as tab-separated text.
- One shared component (`hydra-grid`); a module never builds its own table.

## 3. Excel round trip (export → work in Excel → import)
1. **Export** « Exporter Excel »: the current view with current filters, French headers,
   numbers as numbers (not text), money with 3 decimals, a hidden column `id`.
2. **Template** « Modèle Excel »: empty file with headers, data validation lists
   (projects, articles, units), one example row on a separate sheet « Exemple ».
3. **Import** « Importer Excel », always in 3 steps:
   - Upload → **preview**: each row marked *Nouveau* / *Modifié* (with old → new) / *Inchangé*
     / *Erreur* (with the reason in French).
   - User fixes or unticks rows.
   - « Confirmer » saves everything in **one transaction** (AI-RULES 14) and records an
     import entry (who, when, file kept in the project documents).
   Rows with an `id` update that record; rows without create a new one.
4. The app must give the **same totals** as the Excel file on the same data. Each importer
   has a test that builds a small Excel in code and checks totals.
5. Big files are parsed in streaming, in a background job (ARCHITECTURE-PLAN §3.4).

## 4. Cards (« Cartes »)
- Card = title, status chip (icon + word), 2–4 key figures, photo thumbnail if any,
  primary action button. Same filters and search as the grid.
- On a phone, cards are the default view for site roles.

## 5. Print and PDF
Official documents (attachement, décompte, PV, BC, bon de caisse) have a print layout
with company header/logo (`company_profile`). « Imprimer » = PDF, same numbers as the screen.

## 6. Checklist for every new list
- [ ] Grid view with filters, pagination, total of filtered rows, sums, « Exporter Excel »
- [ ] Other views chosen from the table in §1, written in the module spec
- [ ] Template + import with preview if users today keep this list in Excel
- [ ] Saved views work
- [ ] Mobile: cards view usable with one thumb
