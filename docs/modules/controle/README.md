# Module « Contrôle caisse » (`controle`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Archive and check of the company's old cash Excel. Separate from the real treasury.

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/controle/` |
| Screens | `frontend/src/app/features/controle/` |
| Pages | `/controle` |
| API | `/api/controle` |
| Tables | `ctl_import`, `ctl_account`, `ctl_line`, `ctl_st_account`, `ctl_st_line`, `ctl_justification`, `ctl_validation`, `ctl_article_alias`, `ctl_recap` |
| Permissions | `CTL_IMPORT`, `CTL_JUSTIFY`, `CTL_READ` |
| Tests | `backend/src/test/java/tn/hydra/controle/` |

## 3. Rules not to break
- Never touches `cash_pot`, `cash_movement` or `/tresorerie`.
- Numbers must equal `tools/controle/analyse.py` on the same file.
- No real name in the code, the tests or the documents: they are in a private file (`docs/controle/NOMS-PRIVES.md`, D235).
- Line ids stay identical to `convert.py`: justifications and validations use them.

## 4. Read next, in this order
1. « Contrôle module rules » in `CLAUDE.md`
2. `docs/controle/PLAN-V2.md`
3. `docs/TEST-CONTROLE.md` — hand test

## 5. State and next step
Nothing planned.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `ControleExcelReader.java` | 826 |
| `controle-synthese.component.ts` | 643 |
| `ControleImportService.java` | 521 |
| `line-drawer.component.ts` | 487 |
| `lines-table.component.ts` | 444 |
