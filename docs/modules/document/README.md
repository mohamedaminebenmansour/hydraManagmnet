# Module « Documents » (`document`)

> Start page of the module for every AI and every person. Keep it under 80 lines; details go in the documents of §4.

## 1. What it does
Files, revisions, folders and file storage (disk or S3).

## 2. Where the code is
| What | Where |
|---|---|
| Backend | `backend/src/main/java/tn/hydra/document/` |
| Screens | `frontend/src/app/features/document/` |
| Pages | `/projects/:projectId/folders/:folderId`, `/projects/:id/register`, `/documents/:id` |
| API | `/api/documents`, `/api/projects/{projectId}/documents`, `/api/projects/{projectId}/folders`, `/api/system`, `/api/tags` |
| Tables | `document`, `document_revision`, `document_tag`, `tag`, `doc_folder`, `doc_folder_template`, `folder_access`, `folder_access_default` |
| Permissions | `DOCUMENT_DELETE`, `DOCUMENT_DOWNLOAD`, `DOCUMENT_READ`, `DOCUMENT_UPLOAD` |
| Tests | `backend/src/test/java/tn/hydra/document/` |

## 3. Rules not to break
- Find or create a folder only through `FolderFilingService.folderFor(projectId, code)`.
- Who opens a folder: `FolderAccessService` only; the choice of the company is in `FolderDefaults` (AD1–AD8, `acces-dossiers.md`, D247).
- Red banner « Stockage temporaire » = files are lost at each deployment: configure S3 first.

## 4. Read next, in this order
1. `docs/plan-metier/34-DOCUMENTS-CLASSEMENT.md` — target design (one register, attributes)
2. `docs/modules/document/acces-dossiers.md` — who opens which folder, per company

## 5. State and next step
Document register: step S6 of `36`.

Files over 400 lines (18/12/2026). Do not make them longer: put new logic in a new class or component.

| File | Lines |
|---|---|
| `DocumentService.java` | 486 |
| `documents.component.ts` | 427 |
