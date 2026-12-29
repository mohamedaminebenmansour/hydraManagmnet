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
- A paper follows its chantier (D348): a door asks `mayOpen` or `assertAccess`, never `canAccessFolder` alone. Test: `DocumentOfTheChantierTest`.
- To change a document needs the same rights as to add one in its folder; a visa needs « approuver », and to archive needs « supprimer »
  (`DocumentService.assertMayChange`). A reader who cannot open the folder gets 404, like everywhere.
- Kinds of file: `FileTypes` only, for a new file and for a revision. The server decides the kind from the name, never from what the sender says.
- What a person types (revision, code of the chantier) goes into a file name only through `FilenameBuilder`.
- The documents of a folder are a `hydra-grid`, like the register; what changes a document (revision, name, type, state, delete) is on the page of the document only (T300).
- A document is added by `document-add.component.ts` (T307): the files first, one or many. `document-guess.ts` proposes the title from the name and the type from the name, then the folder, then the kind of file. A refused file stays on the screen with the sentence of the server. The list of kinds of `hydra-file-input kind="any"` is the one of `FileTypes`.
- The page asks `GET /api/documents/{id}/rights` and offers only what the server accepts (T309). Every change of a document holds it first (`DocumentRepository.lock`), and a visa carries the revision that was read (`seenRev`): a newer file answers `DOCUMENT_NEW_FILE` (T332). There is no approval circuit: who has « approuver » in the folder presses one button.
- The next mark of a revision comes from `RevisionNumbers`, while the document is held by `DocumentRepository.lock`. A new file on an approved document puts it back to « Brouillon » (T302).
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
