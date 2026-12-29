package tn.hydra.ticket;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.PhotoProof;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentResponse;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

/**
 * Photos attached to a signalement. Each photo is stored as a document through
 * {@link DocumentService#upload} (so folder rights and local/S3 storage are
 * respected), filed in the folder chosen by type, and linked to the ticket by a
 * {@code ticket_attachment} row with a phase (BEFORE / AFTER / OTHER).
 *
 * <p>One user action = one transaction (AI-RULES 14): {@link #createWithPhotos}
 * creates the ticket and all photos atomically; if one photo fails, no ticket is
 * created and any file already written to storage is deleted on rollback (same
 * pattern as {@code BordereauImportService.deleteStoredFileOnRollback}).
 */
@Service
public class TicketPhotoService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final long MAX_BYTES = 5L * 1024 * 1024; // 5 Mo
    private static final int MAX_PHOTOS = 10;

    /** The first photo of the ticket t, for a list. A voice and a paper delivered are no photo. */
    static final String FIRST = "(select a.id from ticket_attachment a where a.ticket_id = t.id and a.phase not in ('VOICE', 'DELIVERABLE') order by a.created_at, a.id limit 1)";

    private final TicketService tickets;
    private final DocumentService documents;
    private final FolderFilingService folderFiling;
    private final FileStorage storage;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    @PersistenceContext
    private EntityManager em;

    public TicketPhotoService(TicketService tickets, DocumentService documents,
                              FolderFilingService folderFiling, FileStorage storage,
                              JdbcTemplate jdbc, AppUserRepository users) {
        this.tickets = tickets; this.documents = documents;
        this.folderFiling = folderFiling; this.storage = storage;
        this.jdbc = jdbc; this.users = users;
    }

    public record PhotoResponse(UUID id, UUID documentId, String phase, String title,
                                UUID createdBy, Instant createdAt, String downloadUrl, @JsonInclude(JsonInclude.Include.NON_NULL) String proof) {

        PhotoResponse(UUID id, UUID documentId, String phase, String title, UUID createdBy, Instant createdAt, String downloadUrl) { this(id, documentId, phase, title, createdBy, createdAt, downloadUrl, null); }
    }

    // ══════════════════ 1. CREATE WITH PHOTOS (one transaction) ══════════════════

    /**
     * Create a ticket and attach 0..10 BEFORE photos in ONE transaction. Photos
     * are validated up front (type / size / count); if any is invalid, no ticket
     * is created and nothing is stored. If a photo fails while being stored, the
     * transaction rolls back (no ticket row) and every file already written is
     * deleted by the rollback synchronizations registered in {@link #attachPhoto}.
     */
    @Transactional
    public TicketService.TicketResponse createWithPhotos(Authentication auth,
                                                          String title, String description,
                                                          UUID projectId, UUID assignedToId, String priority,
                                                          java.time.LocalDate startAt, java.time.LocalDate dueAt,
                                                          UUID documentId,
                                                          String type, String category, String origin,
                                                          String locationText, UUID ouvrageId, UUID responsiblePartyId,
                                                          List<MultipartFile> photos) {
        return createWithPhotos(auth, title, description, projectId, assignedToId, priority,
                startAt, dueAt, documentId, type, category, origin,
                locationText, ouvrageId, responsiblePartyId, false, photos);
    }

    @Transactional
    public TicketService.TicketResponse createWithPhotos(Authentication auth,
                                                          String title, String description,
                                                          UUID projectId, UUID assignedToId, String priority,
                                                          java.time.LocalDate startAt, java.time.LocalDate dueAt,
                                                          UUID documentId,
                                                          String type, String category, String origin,
                                                          String locationText, UUID ouvrageId, UUID responsiblePartyId,
                                                          boolean isPrivate,
                                                          List<MultipartFile> photos) {
        return createWithPhotos(auth, null, title, description, projectId, assignedToId, priority, startAt, dueAt, documentId,
                type, category, origin, locationText, ouvrageId, responsiblePartyId, isPrivate, photos);
    }

    /**
     * T127: {@code newId} is chosen by the phone and kept until the server answers, so a second press after a cut never
     * makes two problems: the ticket already there is given back, without its photos twice.
     */
    @Transactional
    public TicketService.TicketResponse createWithPhotos(Authentication auth, UUID newId,
                                                          String title, String description,
                                                          UUID projectId, UUID assignedToId, String priority,
                                                          java.time.LocalDate startAt, java.time.LocalDate dueAt,
                                                          UUID documentId,
                                                          String type, String category, String origin,
                                                          String locationText, UUID ouvrageId, UUID responsiblePartyId,
                                                          boolean isPrivate,
                                                          List<MultipartFile> photos) {
        if (newId != null) {
            TicketService.TicketResponse before = alreadySent(auth, newId);
            if (before != null) return before;
        }
        if (photos != null) {
            if (photos.size() > MAX_PHOTOS)
                throw new BusinessRuleException("TOO_MANY_PHOTOS", "10 photos maximum par signalement");
            for (MultipartFile f : photos) validatePhoto(f);
        }

        // check project access before creating (null project = TACHE « Bureau »; no check)
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (projectId != null) tickets.requireProjectAccess(me, projectId);

        // create the ticket (also publishes the TICKET_CREATED domain event)
        TicketService.TicketResponse t = tickets.create(auth, newId, title, description, projectId,
                assignedToId, priority, startAt, dueAt, documentId,
                type, category, origin, locationText, ouvrageId, responsiblePartyId, isPrivate);

        if (photos != null) {
            for (MultipartFile f : photos) {
                attachPhoto(auth, t.id(), t.projectId(), t.type(), t.title(), f, "BEFORE");
            }
        }
        return t;
    }

    /** The ticket this phone already sent under this id; null the first time. The lock makes two presses at once wait for each other. */
    private TicketService.TicketResponse alreadySent(Authentication auth, UUID newId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "ticket:" + newId);
        List<Map<String, Object>> found = jdbc.queryForList("select org_id, created_by from ticket where id = ?", newId);
        if (found.isEmpty()) return null;
        if (!me.getOrgId().equals(found.get(0).get("org_id")) || !me.getId().equals(found.get(0).get("created_by")))
            throw new BusinessRuleException("TICKET_ID_USED", "Ce signalement existe déjà. Fermez le formulaire, puis recommencez.");
        return tickets.get(auth, newId);
    }

    // ══════════════════ 2. ADD ONE PHOTO ══════════════════

    /** Attach one photo (phase BEFORE/AFTER/OTHER) to an existing ticket. */
    @Transactional
    public PhotoResponse addPhoto(Authentication auth, UUID ticketId, MultipartFile file, String phase) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        validatePhoto(file);
        String phaseNorm = normalizePhase(phase);
        Map<String, Object> t = requireTicketRow(me, ticketId);
        tickets.requireReadAccess(me, t);
        String status = (String) t.get("status");
        if ("CLOSED".equals(status) || "CANCELLED".equals(status) || "AS_BUILT".equals(status))
            throw new BusinessRuleException("TICKET_CLOSED",
                    "Impossible d'ajouter une photo à un signalement clos ou annulé");

        Integer existing = jdbc.queryForObject(
                "select count(*) from ticket_attachment where ticket_id = ? and org_id = ?",
                Integer.class, ticketId, me.getOrgId());
        if (existing == null) existing = 0;
        if (existing + 1 > MAX_PHOTOS)
            throw new BusinessRuleException("TOO_MANY_PHOTOS", "10 photos maximum par signalement");

        UUID projectId = (UUID) t.get("project_id");
        String typeCode = (String) t.get("type");
        String ticketTitle = (String) t.get("title");
        return attachPhoto(auth, ticketId, projectId, typeCode, ticketTitle, file, phaseNorm);
    }

    // ══════════════════ 3. LIST PHOTOS ══════════════════

    public List<PhotoResponse> listPhotos(Authentication auth, UUID ticketId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicketRow(me, ticketId);
        tickets.requireReadAccess(me, t);
        return jdbc.query("""
                select ta.id, ta.ticket_id, ta.document_id, ta.phase, d.title, ta.created_by, ta.created_at,
                       dr.id as revision_id,""" + PhotoProof.columns("f", "f.captured_at is null", "ta.created_at") + """
                from ticket_attachment ta
                join document d on d.id = ta.document_id
                left join document_revision dr on dr.document_id = d.id and dr.rev_label = d.current_rev
                left join lateral (select p.captured_at, p.lat, p.accuracy_m, p.position_mocked, p.clock_gap_seconds from site_problem_media m join site_problem p on p.id = m.problem_id where m.document_id = ta.document_id
                                   union all select e.captured_at, e.lat, e.accuracy_m, e.position_mocked, e.clock_gap_seconds from site_media m join site_entry e on e.id = m.entry_id where m.document_id = ta.document_id and not m.imported
                                   limit 1) f on true
                where ta.ticket_id = ? and ta.org_id = ?
                order by ta.created_at, ta.id
                """, (rs, i) -> toPhotoResponse(rs), ticketId, me.getOrgId());
    }

    /** T363: the photo or the voice of a ticket is read by who reads the ticket, not by who opens the folder where it is kept. Null: no photo. */
    static String url(UUID ticketId, UUID attachmentId) { return attachmentId == null ? null : "/api/tickets/" + ticketId + "/photos/" + attachmentId; }

    @Transactional(readOnly = true)
    public DownloadFile read(Authentication auth, UUID ticketId, UUID attachmentId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        tickets.requireReadAccess(me, requireTicketRow(me, ticketId));
        return jdbc.query("""
                select r.storage_key, r.file_name from ticket_attachment a join document d on d.id = a.document_id join document_revision r on r.document_id = d.id
                 where a.id = ? and a.ticket_id = ? and a.org_id = ? and a.phase <> 'DELIVERABLE' order by (r.rev_label = d.current_rev) desc limit 1
                """, (rs, i) -> new DownloadFile(storage.loadAsResource(rs.getString(1)), rs.getString(2)), attachmentId, ticketId, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ATTACHMENT_NOT_FOUND", "Photo introuvable"));
    }

    // ══════════════════ 4. DELETE PHOTO ══════════════════

    /** Only the uploader, and only while the ticket is not CLOSED/CANCELLED. */
    @Transactional
    public void deletePhoto(Authentication auth, UUID ticketId, UUID attachmentId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicketRow(me, ticketId);
        tickets.requireReadAccess(me, t);
        Map<String, Object> att = requireAttachment(me, ticketId, attachmentId);
        if (!me.getId().equals(att.get("created_by")))
            throw new AccessDeniedException("Seul l'auteur de la photo peut la supprimer");
        String status = jdbc.queryForObject(
                "select status from ticket where id = ? and org_id = ?", String.class, ticketId, me.getOrgId());
        if ("CLOSED".equals(status) || "CANCELLED".equals(status))
            throw new BusinessRuleException("TICKET_CLOSED",
                    "Impossible de supprimer une photo d'un signalement clos ou annulé");
        jdbc.update("delete from ticket_attachment where id = ? and org_id = ?", attachmentId, me.getOrgId());
    }

    // ══════════════════ 5. DELIVERABLE FILE (TACHE) ══════════════════

    /**
     * Attach a produced document (a TACHE deliverable) to a ticket. Stored as a
     * ticket_attachment with phase DELIVERABLE, filed in the folder chosen by
     * the ticket's category. Only the assignee or creator may upload, and only
     * while the ticket is not CLOSED/CANCELLED. A ticket without a project
     * cannot carry a deliverable (400).
     */
    @Transactional
    public PhotoResponse addDeliverable(Authentication auth, UUID ticketId, MultipartFile file) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicketRow(me, ticketId);
        tickets.requireReadAccess(me, t);
        UUID projectId = (UUID) t.get("project_id");
        if (projectId == null)
            throw new BusinessRuleException("PROJECT_REQUIRED",
                    "Rattachez la tâche à un chantier pour joindre un fichier");
        // only assignee or creator may upload a deliverable
        UUID assignedTo = (UUID) t.get("assigned_to");
        UUID createdBy = (UUID) t.get("created_by");
        if (!me.getId().equals(assignedTo) && !me.getId().equals(createdBy))
            throw new AccessDeniedException("Seul le responsable ou le créateur peut joindre un livrable");
        String status = (String) t.get("status");
        if ("CLOSED".equals(status) || "CANCELLED".equals(status))
            throw new BusinessRuleException("TICKET_CLOSED",
                    "Impossible d'ajouter un livrable à un signalement clos ou annulé");

        Integer existing = jdbc.queryForObject(
                "select count(*) from ticket_attachment where ticket_id = ? and org_id = ?",
                Integer.class, ticketId, me.getOrgId());
        if (existing == null) existing = 0;
        if (existing + 1 > MAX_PHOTOS)
            throw new BusinessRuleException("TOO_MANY_PHOTOS", "10 fichiers maximum par signalement");

        String typeCode = (String) t.get("type");
        String category = (String) t.get("category");
        String ticketTitle = (String) t.get("title");
        return attachDeliverable(auth, ticketId, projectId, typeCode, category, ticketTitle, file);
    }

    /** Store one deliverable as a document + create the DELIVERABLE ticket_attachment row. */
    private PhotoResponse attachDeliverable(Authentication auth, UUID ticketId, UUID projectId,
                                             String typeCode, String category, String ticketTitle, MultipartFile file) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        UUID folderId = folderFiling.folderFor(projectId, folderCodeForCategory(category));
        String title = "Livrable — " + (ticketTitle == null ? "" : ticketTitle);
        DocumentResponse doc = documents.uploadSystemFiled(auth, folderId, title, DocType.PHOTO,
                ticketId, file);
        em.flush();

        List<Map<String, Object>> revs = jdbc.queryForList(
                "select id, storage_key from document_revision where document_id = ? and rev_label = ?",
                doc.id(), doc.currentRev());
        if (revs.isEmpty())
            throw new IllegalStateException("deliverable revision not found after flush");
        UUID revId = (UUID) revs.get(0).get("id");
        String storageKey = (String) revs.get(0).get("storage_key");
        registerDeleteOnRollback(storageKey);

        Map<String, Object> att = jdbc.queryForMap("""
                insert into ticket_attachment (org_id, ticket_id, document_id, phase, created_by)
                values (?, ?, ?, 'DELIVERABLE', ?) returning id, created_at
                """, me.getOrgId(), ticketId, doc.id(), me.getId());
        UUID attachmentId = (UUID) att.get("id");
        Instant createdAt = toInstant(att.get("created_at"));
        String downloadUrl = "/api/documents/" + doc.id() + "/revisions/" + revId + "/download";
        return new PhotoResponse(attachmentId, doc.id(), "DELIVERABLE", title, me.getId(), createdAt, downloadUrl);
    }

    // ══════════════════ HELPERS ══════════════════

    /** Store one photo as a document + create the ticket_attachment row + register rollback cleanup. */
    private PhotoResponse attachPhoto(Authentication auth, UUID ticketId, UUID projectId,
                                      String typeCode, String ticketTitle, MultipartFile file, String phase) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        TicketType t = TicketType.from(typeCode);
        UUID folderId = folderFiling.folderFor(projectId, folderCodeFor(t));
        String title = t.label() + " — " + (ticketTitle == null ? "" : ticketTitle) + " — " + phaseLabel(phase);
        DocumentResponse doc = documents.uploadSystemFiled(auth, folderId, title, DocType.PHOTO,
                ticketId, file);
        em.flush(); // make the revision row visible to the JDBC read below

        List<Map<String, Object>> revs = jdbc.queryForList(
                "select id, storage_key from document_revision where document_id = ? and rev_label = ?",
                doc.id(), doc.currentRev());
        if (revs.isEmpty())
            throw new IllegalStateException("photo revision not found after flush");
        UUID revId = (UUID) revs.get(0).get("id");
        String storageKey = (String) revs.get(0).get("storage_key");
        registerDeleteOnRollback(storageKey);

        Map<String, Object> att = jdbc.queryForMap("""
                insert into ticket_attachment (org_id, ticket_id, document_id, phase, created_by)
                values (?, ?, ?, ?, ?) returning id, created_at
                """, me.getOrgId(), ticketId, doc.id(), phase, me.getId());
        UUID attachmentId = (UUID) att.get("id");
        Instant createdAt = toInstant(att.get("created_at"));
        String downloadUrl = url(ticketId, attachmentId);
        return new PhotoResponse(attachmentId, doc.id(), phase, title, me.getId(), createdAt, downloadUrl);
    }

    private void validatePhoto(MultipartFile f) {
        if (f == null || f.isEmpty())
            throw new BusinessRuleException("PHOTO_REQUIRED", "Une photo est requise");
        String ct = f.getContentType();
        if (ct == null || !ALLOWED_CONTENT_TYPES.contains(ct.toLowerCase()))
            throw new BusinessRuleException("INVALID_PHOTO_TYPE",
                    "Seules les images JPEG, PNG ou WebP sont acceptées");
        if (f.getSize() > MAX_BYTES)
            throw new BusinessRuleException("PHOTO_TOO_LARGE", "Photo trop lourde (max 5 Mo)");
    }

    private static String normalizePhase(String phase) {
        if (phase == null || phase.isBlank()) return "OTHER";
        String p = phase.trim().toUpperCase();
        if (!Set.of("BEFORE", "AFTER", "OTHER").contains(p))
            throw new BusinessRuleException("INVALID_PHASE", "Phase invalide : BEFORE, AFTER ou OTHER");
        return p;
    }

    private static String folderCodeFor(TicketType t) {
        return switch (t) {
            case RESERVE                     -> "04_QUAL.RESERVES";
            case PROBLEME, DEMANDE           -> "03_EXEC.PHOTOS";
            case TACHE                       -> "03_EXEC.PHOTOS"; // photos not expected for a TACHE; default
            case VISA_DOCUMENT               -> "02_TECH.PLANS";
        };
    }

    /** Folder code for a TACHE deliverable, by category (A6). */
    private static String folderCodeForCategory(String category) {
        return switch (category == null ? "AUTRE" : category.toUpperCase()) {
            case "DOCUMENT", "TECHNIQUE"     -> "02_TECH";
            case "ADMINISTRATIF"             -> "01_ADMIN";
            case "ACHAT"                     -> "05_ACHAT";
            case "FINANCE"                   -> "06_FIN";
            default                          -> "03_EXEC"; // AUTRE
        };
    }

    private static String phaseLabel(String phase) {
        return switch (phase) {
            case "BEFORE" -> "avant";
            case "AFTER"  -> "après";
            default       -> "autre";
        };
    }

    /**
     * Nothing half-saved: if the surrounding transaction rolls back, delete the
     * stored object too (storage is not transactional). Same rule as
     * BordereauImportService.deleteStoredFileOnRollback.
     */
    private void registerDeleteOnRollback(String storageKey) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try { storage.delete(storageKey); } catch (RuntimeException ignored) { /* best effort */ }
            }
        });
    }

    private Map<String, Object> requireTicketRow(AppUser me, UUID ticketId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select project_id, type, title, status, category, created_by, assigned_to from ticket where id = ? and org_id = ?",
                ticketId, me.getOrgId());
        if (rows.isEmpty())
            throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Ticket introuvable");
        return rows.get(0);
    }

    private Map<String, Object> requireAttachment(AppUser me, UUID ticketId, UUID attachmentId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, ticket_id, created_by from ticket_attachment where id = ? and org_id = ?",
                attachmentId, me.getOrgId());
        if (rows.isEmpty())
            throw new ResourceNotFoundException("ATTACHMENT_NOT_FOUND", "Photo introuvable");
        Map<String, Object> att = rows.get(0);
        if (!ticketId.equals(att.get("ticket_id")))
            throw new ResourceNotFoundException("ATTACHMENT_NOT_FOUND", "Photo introuvable");
        return att;
    }

    private static PhotoResponse toPhotoResponse(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("id", UUID.class), doc = rs.getObject("document_id", UUID.class), rev = rs.getObject("revision_id", UUID.class);
        String phase = rs.getString("phase"), url = rev == null ? null : !"DELIVERABLE".equals(phase) ? url(rs.getObject("ticket_id", UUID.class), id) : "/api/documents/" + doc + "/revisions/" + rev + "/download";
        return new PhotoResponse(id, doc, phase, rs.getString("title"), rs.getObject("created_by", UUID.class), toInstant(rs.getTimestamp("created_at")), url,
                "DELIVERABLE".equals(phase) || "VOICE".equals(phase) ? null : PhotoProof.of(rs));
    }

    private static Instant toInstant(Object v) {
        if (v == null) return null;
        if (v instanceof Instant i) return i;
        if (v instanceof java.sql.Timestamp ts) return ts.toInstant();
        return null;
    }
}
