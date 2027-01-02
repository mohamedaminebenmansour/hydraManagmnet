package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.stock.StockService.LinkDocumentRequest;
import tn.hydra.stock.domain.StockMove;
import tn.hydra.stock.repository.StockItemRepository;
import tn.hydra.stock.repository.StockLocationRepository;
import tn.hydra.stock.repository.StockMoveRepository;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The papers of a move and the folder that keeps them. Linking a paper never changes the move. */
@Service
public class StockPapers extends StockAccess {

    private final StockMoveRepository moves;

    public StockPapers(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, StockItemRepository items,
                       StockLocationRepository locations, StockMoveRepository moves, FolderAccessService folders) {
        super(jdbc, users, audit, items, locations, folders);
        this.moves = moves;
    }

    /** Links an existing document to an existing move (V31): the move itself never changes. */
    @Transactional
    public Map<String, Object> linkDocument(Authentication auth, UUID moveId, LinkDocumentRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "STOCK_MOVE", "link-document");

        StockMove m = moves.findById(moveId)
                .filter(x -> x.getOrgId().equals(me.getOrgId()))
                .orElseThrow(() -> new ResourceNotFoundException("MOVE_NOT_FOUND", "Mouvement introuvable"));
        if (req.documentId() == null) {
            throw new BadRequestException("DOCUMENT_REQUIRED", "documentId est requis");
        }
        assertPaper(me, req.documentId(), null);

        Integer dup = jdbc.queryForObject(
                "select count(*) from stock_move_document where move_id = ? and document_id = ?",
                Integer.class, moveId, req.documentId());
        if (dup != null && dup > 0) {
            throw new BusinessRuleException("LINK_EXISTS", "Ce document est déjà lié à ce mouvement");
        }
        jdbc.update("""
                insert into stock_move_document (org_id, move_id, document_id, created_by)
                values (?, ?, ?, ?)
                """, me.getOrgId(), moveId, req.documentId(), me.getId());

        audit.log("STOCK_MOVE_DOCUMENT_LINKED", "stock_move", moveId,
                "{\"documentId\":\"" + req.documentId() + "\"}");
        return Map.of("moveId", moveId, "documentId", req.documentId(), "linked", true);
    }

    /**
     * Documents linked to a move: the PRIMARY proof on stock_move.document_id
     * (set at creation time) + any ADDITIONAL docs linked via the junction
     * (stock_move_document). Each row carries title / reference / docType so
     * the frontend dialog can show a human-readable label instead of a raw UUID.
     */
    public List<Map<String, Object>> documentsOf(Authentication auth, UUID moveId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "STOCK_VIEW", "move-documents");
        StockMove m = moves.findById(moveId)
                .filter(x -> x.getOrgId().equals(me.getOrgId()))
                .orElseThrow(() -> new ResourceNotFoundException("MOVE_NOT_FOUND", "Mouvement introuvable"));
        List<Map<String, Object>> out = new ArrayList<>();
        if (m.getDocumentId() != null) {
            Map<String, Object> primary = docRow(me.getOrgId(), m.getDocumentId());
            if (primary != null) {
                primary.put("primary", true);
                out.add(primary);
            } else {
                // Document was deleted or moved out of org — still report the id so
                // the UI can show "document introuvable" rather than hide the link.
                Map<String, Object> stub = new java.util.HashMap<>();
                stub.put("documentId", m.getDocumentId());
                stub.put("primary", true);
                stub.put("title", null);
                stub.put("reference", null);
                stub.put("docType", null);
                out.add(stub);
            }
        }
        jdbc.queryForList("""
                select smd.document_id as "documentId", d.title, d.reference, d.doc_type::text as "docType",
                       false as "primary"
                from stock_move_document smd
                left join document d on d.id = smd.document_id and d.org_id = ? and d.deleted_at is null
                where smd.move_id = ?
                order by smd.created_at
                """, me.getOrgId(), moveId).forEach(out::add);
        return out;
    }

    /** Fetch a single document row (org-scoped, not deleted) → title/reference/docType. */
    private Map<String, Object> docRow(UUID orgId, UUID documentId) {
        try {
            return jdbc.queryForMap("""
                    select id as "documentId", title, reference, doc_type::text as "docType"
                    from document where id = ? and org_id = ? and deleted_at is null
                    """, documentId, orgId);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            return null;
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  STOCK DOCUMENT FOLDER HOOK (minimal, non-breaking)
    // ══════════════════════════════════════════════════════════════

    private static final Map<String, String> STOCK_FOLDER_CODES = Map.of(
            "BL", "05.01 BL",
            "BC", "05.02 BC",
            "FACTURE", "05.03 FACTURE",
            "AUTRE", "05.04 AUTRE");

    /**
     * Resolve-or-create the STOCK subfolder (under "05 ACHAT") for a project.
     * Returns the folderId the frontend passes to the EXISTING upload API —
     * no upload endpoint is modified (Part 1.2 minimal hook, non-breaking).
     *
     *   GET /api/stock/doc-folder?projectId=…&kind=BL
     *     → { "folderId": "…", "code": "05.01 BL", "created": false }
     */
    @Transactional
    public Map<String, Object> ensureStockFolder(Authentication auth, UUID projectId, String kind) {
        AppUser me = currentUser(auth);
        if (!writesPurchases(auth)) requirePermission(auth, "STOCK_VIEW", "doc-folder");
        requireProjectVisible(me, projectId);

        String code = STOCK_FOLDER_CODES.get(kind == null ? "" : kind.trim().toUpperCase());
        if (code == null) {
            throw new BadRequestException("INVALID_KIND", "kind doit être BL, BC, FACTURE ou AUTRE");
        }

        // Parent = the project's "05 ACHAT" top folder (V9 underscore codes; accept legacy space form).
        List<Map<String, Object>> parents = jdbc.queryForList("""
                select id from doc_folder
                where project_id = ? and parent_id is null and code in ('05_ACHAT', '05 ACHAT')
                limit 1
                """, projectId);
        if (parents.isEmpty()) {
            throw new ResourceNotFoundException("ACHAT_FOLDER_NOT_FOUND",
                    "Ce chantier n'a pas encore ses dossiers. Ouvrez sa page une fois : HYDRA les crée, puis recommencez.");
        }
        UUID parentId = (UUID) parents.get(0).get("id");

        List<Map<String, Object>> existing = jdbc.queryForList("""
                select id from doc_folder
                where project_id = ? and parent_id = ? and code = ?
                limit 1
                """, projectId, parentId, code);
        if (!existing.isEmpty()) {
            return Map.of("folderId", existing.get(0).get("id"), "code", code, "created", false);
        }
        UUID newId = UUID.randomUUID();
        jdbc.update("""
                insert into doc_folder (id, project_id, parent_id, code, name, sort_order, created_at)
                values (?, ?, ?, ?, ?, 10, now())
                """, newId, projectId, parentId, code, stockFolderName(code));
        audit.log("STOCK_FOLDER_CREATED", "doc_folder", newId,
                "{\"projectId\":\"" + projectId + "\",\"code\":\"" + code + "\"}");
        return Map.of("folderId", newId, "code", code, "created", true);
    }

    private static String stockFolderName(String code) {
        return switch (code) {
            case "05.01 BL" -> "Bons de livraison (stock)";
            case "05.02 BC" -> "Bons de commande (stock)";
            case "05.03 FACTURE" -> "Factures fournisseurs (stock)";
            default -> "Autres documents stock";
        };
    }
}
