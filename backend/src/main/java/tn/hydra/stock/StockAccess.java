package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.stock.domain.StockItem;
import tn.hydra.stock.domain.StockLocation;
import tn.hydra.stock.domain.StockLocationType;
import tn.hydra.stock.repository.StockItemRepository;
import tn.hydra.stock.repository.StockLocationRepository;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Who may see or touch which place, article or paper of the store: one reading for {@link StockService}, {@link StockCatalog} and {@link StockPapers}. */
abstract class StockAccess {

    protected final JdbcTemplate jdbc;
    protected final AppUserRepository users;
    protected final EventLogService audit;
    protected final StockItemRepository items;
    protected final StockLocationRepository locations;
    private final FolderAccessService folders;

    protected StockAccess(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                          StockItemRepository items, StockLocationRepository locations, FolderAccessService folders) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.items = items;
        this.locations = locations;
        this.folders = folders;
    }

    protected AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    protected boolean hasPermission(Authentication auth, String perm) {
        String authority = "PERM_" + perm;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    /** Throw FORBIDDEN if caller lacks the perm (409 JSON, same as cash module). */
    protected void requirePermission(Authentication auth, String perm, String action) {
        if (!hasPermission(auth, perm)) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Permission manquante: PERM_" + perm + " — action: " + action);
        }
    }

    protected boolean isProjectMember(UUID userId, UUID projectId) {
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project_any(?, ?, 'STOCK_VIEW', 'PURCHASE_WRITE', 'INVOICE_WRITE') then 1 else 0 end",
                Integer.class, projectId, userId);
        return cnt != null && cnt > 0;
    }

    protected boolean isMemberOfAnyProject(UUID userId, UUID orgId) {
        Integer cnt = jdbc.queryForObject("""
                select count(*) from project p
                where hydra_sees_project(p.id, ?, 'STOCK_VIEW') and p.org_id = ?
                """, Integer.class, userId, orgId);
        return cnt != null && cnt > 0;
    }

    /**
     * Location access rule (Part 1.1 policy — see class javadoc):
     *   SITE    → owner OR project member of the location's project.
     *   CENTRAL → any caller that passed the STOCK_* permission gate
     *             (owner / oversight role / project member of any project).
     *             Enforced implicitly by the controller gate + org isolation;
     *             made explicit here for defence-in-depth.
     */
    protected void assertLocationAccess(Authentication auth, AppUser me, StockLocation loc, String action) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (loc.getType() != StockLocationType.CENTRAL) {
            if (loc.getProjectId() == null || !isProjectMember(me.getId(), loc.getProjectId())) {
                throw new BusinessRuleException("FORBIDDEN",
                        "Accès refusé à l'emplacement chantier — action: " + action);
            }
            return;
        }
        // CENTRAL: caller must be a member of at least one project in the org.
        if (!isMemberOfAnyProject(me.getId(), me.getOrgId())) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Accès refusé au dépôt central — action: " + action);
        }
    }

    /** Org-scoped fetch or 404. */
    protected StockItem itemOrNotFound(UUID orgId, UUID id) {
        return items.findByIdAndOrgId(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("ITEM_NOT_FOUND", "Article introuvable"));
    }

    protected StockLocation locationOrNotFound(UUID orgId, UUID id) {
        return locations.findByIdAndOrgId(id, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("LOCATION_NOT_FOUND", "Emplacement introuvable"));
    }

    protected boolean writesPurchases(Authentication auth) { return hasPermission(auth, "PURCHASE_WRITE") || hasPermission(auth, "INVOICE_WRITE"); }

    protected void requireProjectVisible(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (!isProjectMember(me.getId(), projectId)) {
            throw new BusinessRuleException("FORBIDDEN", "Projet inaccessible");
        }
    }

    protected List<UUID> myProjectIds(AppUser me) {
        return jdbc.queryForList("""
                select p.id from project p
                where hydra_sees_project(p.id, ?, 'STOCK_VIEW') and p.org_id = ?
                """, UUID.class, me.getId(), me.getOrgId());
    }

    /** The paper of a move: the one of its delivery, or one the person may open. */
    protected void assertPaper(AppUser me, UUID documentId, UUID blLineId) {
        assertDocumentAccessible(me, documentId);
        boolean ofDelivery = blLineId != null && !jdbc.queryForList("select 1 from bon_livraison_line l join bon_livraison b on b.id = l.bon_livraison_id where l.id = ? and b.org_id = ? and b.document_id = ?",
                blLineId, me.getOrgId(), documentId).isEmpty();
        if (!ofDelivery) folders.assertMayTie(me.getId(), documentId);
    }

    /** Document must exist in org and belong to a project the caller can access. */
    private void assertDocumentAccessible(AppUser me, UUID documentId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select d.id, f.project_id
                from document d
                join doc_folder f on f.id = d.folder_id
                where d.id = ? and d.org_id = ? and d.deleted_at is null
                """, documentId, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("DOCUMENT_NOT_FOUND",
                    "Document introuvable dans cette organisation");
        }
        UUID docProject = (UUID) rows.get(0).get("project_id");
        if (!Boolean.TRUE.equals(me.getIsOwner()) && !isProjectMember(me.getId(), docProject)) {
            throw new BusinessRuleException("DOCUMENT_ACCESS_DENIED",
                    "Document rattaché à un projet inaccessible");
        }
    }

    protected static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    protected static String jsonOrNull(String s) {
        return s == null ? "null" : "\"" + esc(s) + "\"";
    }
}
