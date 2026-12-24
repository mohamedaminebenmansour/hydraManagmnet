# Signalements — Reference v3 (T1–T9)

> **Older note (November 2026).** If it disagrees with the code or with `docs/modules/<module>/README.md`, they win.

## Types

| Code | Label (FR) | Icon | Colour | Default delay | « après » photo to resolve |
|------|-----------|------|--------|---------------|----------------------------|
| PROBLEME | Problème chantier | pi-exclamation-triangle | #ea580c | 2 days | no |
| RESERVE | Réserve / non-conformité | pi-flag | #dc2626 | 15 days | yes |
| DEMANDE | Demande | pi-question-circle | #2563eb | 3 days | no |
| TACHE | Tâche | pi-briefcase | #0891b2 | 3 days | no |
| VISA_DOCUMENT | Visa de document | pi-file-check | #7c3aed | — | no |

### Categories
- **PROBLEME**: MATERIEL_MANQUANT, PANNE_ENGIN, EQUIPE_ABSENTE, METEO, ACCES_TERRAIN, ERREUR_PLAN, AUTRE
- **RESERVE**: MALFACON, NON_FACON, ESSAI, SECURITE, AUTRE
- **DEMANDE**: MATERIEL, INFORMATION, DECISION, AUTRE
- **TACHE**: DOCUMENT « Document à préparer », ADMINISTRATIF « Administratif », ACHAT « Achat », FINANCE « Finance », TECHNIQUE « Technique », AUTRE « Autre »
- **VISA_DOCUMENT**: none

A RESERVE also carries an **origine**: `CLIENT` (visite client / MOA) or `INTERNE` (contrôle interne, default).

A TACHE is an **office task** (« Préparer le dossier de consultation PEHD »). Its
`project_id` is OPTIONAL (null = « Bureau », a company task with no chantier).
It carries an `is_private` flag (visible only to creator, assignee and owner).
`assignedToId` is REQUIRED. `origin`, `ouvrageId`, `locationText`,
`responsiblePartyId` are forbidden (400). `is_private` is rejected (400) for
every other type.

## Visibility (T9 A4) — one central rule

A user can read a ticket if he is the **owner**, OR the **creator**, OR the
**assignee**, OR:
- TACHE private OR TACHE without project → creator/assignee only (already covered).
- any ticket WITH a project → member of that project.
- non-TACHE WITHOUT a project → org-wide (unchanged).

Not readable → 404 « Signalement introuvable » (404, not 403, so private tasks
are not revealed). The rule lives in `TicketService.canRead(me, ticketRow)`
(Java) and `TicketService.readVisibilityFragment(me, args)` (SQL fragment used
by list/search/summary). Action endpoints (actions/photos/comments/timeline)
use `requireReadAccess` which throws `AccessDeniedException` (403) — this
preserves the existing T8 test contract; the read endpoints (get/list/search)
return 404/excluded.

## Statuses

**PROBLEME / RESERVE / DEMANDE / TACHE** — universal lifecycle:
```
OPEN → IN_PROGRESS → RESOLVED → CLOSED
  ↘ CANCELLED           ↘ IN_PROGRESS (reopen)
```

| Status | Label | Colour token | Who moves it out |
|--------|-------|-------------|------------------|
| OPEN | Ouvert | --proc-pending | Assignee or creator |
| IN_PROGRESS | En cours | --proc-running | Assignee |
| RESOLVED | Résolu — à vérifier | --proc-pending | Verifier (creator/owner/manager) |
| CLOSED | Clos | --proc-done | — |
| CANCELLED | Annulé | --proc-muted | — |

**VISA_DOCUMENT** — transmittal workflow (unchanged): DRAFT → IN_REVIEW → APPROVED → IFC → AS_BUILT.

## Rules
- **Resolve**: note ≥ 5 chars (saved in `resolution_note`). RESERVE also needs ≥ 1 AFTER photo.
- **Verify (close)**: creator, owner, or project manager (ADMIN/MANAGER). RESERVE: closer ≠ resolver.
- **Reopen / cancel**: comment ≥ 5 chars.
- **Overdue**: `due_at < today` and status not in CLOSED/CANCELLED/AS_BUILT → red « En retard » badge.
- A create call with no type defaults to VISA_DOCUMENT + DRAFT.

## Where photos are filed (FolderFilingService)
- RESERVE → `04_QUAL.RESERVES`
- PROBLEME, DEMANDE → `03_EXEC.PHOTOS`
- VISA_DOCUMENT → `02_TECH.PLANS`

Title format: « <type label> — <ticket title> — avant|après|autre ».

**Access (T8 fix)**: photos are stored via `DocumentService.uploadSystemFiled` (skips folder ACL — the right to attach comes from the ticket, not the folder). Photo endpoints (`addPhoto`, `listPhotos`, `deletePhoto`) check project membership (owner or project_member). `addPhoto` refuses on CLOSED/CANCELLED/AS_BUILT. `createWithPhotos` checks project access for the target project.

## Endpoints

### Catalog
`GET /api/tickets/catalog` → 4 types with labels, icons, colours, categories, statuses.
```json
[{"code":"PROBLEME","label":"Problème chantier","icon":"pi-exclamation-triangle","colour":"#ea580c","defaultDays":2,"requiresAfterPhoto":false,"categories":[{"code":"MATERIEL_MANQUANT","label":"Matériel manquant"},...],"statuses":[{"code":"OPEN","label":"Ouvert"},...]}]
```

### List (old, kept)
`GET /api/tickets?projectId=&assignedTo=&status=&priority=&type=&mine=`

### Search (paginated)
`GET /api/tickets/search?projectId&type&status&mine&overdue&q&page&size` → `{items, total, page, size}`. Items = TicketResponse + photoCount. Order: overdue first, dueAt asc, createdAt desc.

### Summary
`GET /api/tickets/summary?projectId` → `{mine, overdue, toVerify, open, inProgress, byType}`.

### Create
`POST /api/tickets` → `{title, description, projectId, assignedToId, priority, startAt, dueAt, documentId, type, category, origin, locationText, ouvrageId, responsiblePartyId, isPrivate}`.
```json
{"title":"Fuite regard","projectId":"...","type":"PROBLEME","category":"METEO","dueAt":"2026-11-04"}
```
For a TACHE: `projectId` optional (null = « Bureau »), `assignedToId` required, `isPrivate` accepted. For other types: `isPrivate` rejected (400).
```json
{"title":"Préparer le dossier PEHD","projectId":null,"assignedToId":"...","type":"TACHE","category":"DOCUMENT","isPrivate":false}
```
Response: TicketResponse (with type, typeLabel, category, categoryLabel, origin, locationText, ouvrageId/Name, responsiblePartyId/Name, statusLabel, overdue, isPrivate).

### Create with photos
`POST /api/tickets/with-photos` (multipart): part "ticket" = JSON, parts "photos" = image files (all BEFORE). One transaction.
`ticket.id` (T127, optional): chosen by the phone and kept until the server answers; the same id sent again gives back the same ticket, without its photos twice. An id used by another person: 400 `TICKET_ID_USED`.

### Get one
`GET /api/tickets/{id}` → TicketResponse.

### Actions (PROBLEME/RESERVE/DEMANDE/TACHE)
`GET /api/tickets/{id}/actions` → `["START","RESOLVE","COMMENT","ADD_PHOTO"]` (filtered by role + status).

`POST /api/tickets/{id}/start` — OPEN → IN_PROGRESS.
`POST /api/tickets/{id}/resolve` `{note}` — → RESOLVED. RESERVE needs ≥ 1 AFTER photo.
`POST /api/tickets/{id}/verify` — RESOLVED → CLOSED. RESERVE: verifier ≠ resolver; TACHE: the resolver may verify (when he is the creator).
`POST /api/tickets/{id}/reopen` `{comment}` — RESOLVED → IN_PROGRESS.
`POST /api/tickets/{id}/cancel` `{reason}` — → CANCELLED.

Each = one transaction: status change + STATUS_CHANGE row in ticket_comment + TICKET_STATUS_CHANGED domain event.

### Status (VISA only)
`POST /api/tickets/{id}/status?status=XX` — VISA_DOCUMENT only; for other types returns 400 « Utilisez les actions du signalement ».

### Photos + deliverable files
`POST /api/tickets/{id}/photos` (multipart: file, phase) → PhotoResponse.
`GET /api/tickets/{id}/photos` → `[{id, documentId, phase, title, createdBy, createdAt, downloadUrl}]`. Returns BEFORE/AFTER/OTHER/DELIVERABLE rows (the `phase` field tells them apart).
`DELETE /api/tickets/{id}/photos/{attachmentId}` — uploader only, not CLOSED/CANCELLED.

`POST /api/tickets/{id}/files` (multipart: file) → PhotoResponse with phase `DELIVERABLE`. **TACHE deliverable**: the produced document. Allowed: what DocumentService accepts (pdf, office, images…), its size limit. Who: assignee or creator, ticket not CLOSED/CANCELLED. Ticket without project → 400 « Rattachez la tâche à un chantier pour joindre un fichier ». Folder by category: DOCUMENT/TECHNIQUE → `02_TECH`; ADMINISTRATIF → `01_ADMIN`; ACHAT → `05_ACHAT`; FINANCE → `06_FIN`; AUTRE → `03_EXEC`. Uses `FolderFilingService.folderFor` + `DocumentService.uploadSystemFiled` + the rollback file cleanup.

### Comments + Timeline
`POST /api/tickets/{id}/comments` `{body}` (1-2000 chars).
`GET /api/tickets/{id}/timeline` → comments + status changes, oldest first (authorName, authorRole, fromStatusLabel, toStatusLabel).

### Page of one ticket (T131)
Front `ticket-detail`, `ticket-photos`, `ticket-resolve`: only the actions of `GET /actions` are shown, one main button. The length of a note or reason (5) is said before sending. A réserve without an « Après » photo is stopped on the screen; the server refuses it too.

### Documents (old, kept)
`GET /api/tickets/{id}/documents` → linked documents.
`GET /api/tickets/{id}/transitions` → allowed next statuses (VISA).

## Schema
- `ticket` (V1+V6+V7+V13+V48+V51): type, category, origin, location_text, ouvrage_id, responsible_party_id, resolution_note, closed_at, closed_by, cancel_reason, is_private. `project_id` is nullable (TACHE « Bureau »).
- `ticket_attachment` (V49+V51): ticket_id, document_id, phase BEFORE/AFTER/OTHER/DELIVERABLE, unique(ticket_id, document_id).
- `ticket_comment` (V50): author_id, kind COMMENT/STATUS_CHANGE/SYSTEM, body, from_status, to_status.

## Domain events
- `TICKET_CREATED` — on create + with-photos (subjectType TICKET).
- `TICKET_STATUS_CHANGED` — on every action + VISA status move.
