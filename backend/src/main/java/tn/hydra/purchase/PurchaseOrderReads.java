package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.match.LineStateQuery;
import tn.hydra.purchase.domain.PurchaseOrder;
import tn.hydra.purchase.domain.PurchaseOrderLine;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.purchase.repository.PurchaseOrderLineRepository;
import tn.hydra.purchase.repository.PurchaseOrderRepository;
import tn.hydra.stock.domain.StockItem;
import tn.hydra.stock.repository.StockItemRepository;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.purchase.PurchaseOrderService.BcLineResponse;
import tn.hydra.purchase.PurchaseOrderService.BcListRow;
import tn.hydra.purchase.PurchaseOrderService.BcPage;
import tn.hydra.purchase.PurchaseOrderService.BcResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a person may read of the orders: the list, one order, what does not agree with the goods, and who may see it.
 * What changes an order is in {@link PurchaseOrderService}, which extends this class: one door for both.
 */
abstract class PurchaseOrderReads {

    final JdbcTemplate jdbc;
    final AppUserRepository users;
    final PurchaseOrderRepository pos;
    final PurchaseOrderLineRepository lines;
    final StockItemRepository items;
    /** F7: visa of a BC above the threshold (D135). */
    final PurchaseOrderApproval approval;
    final LineStateQuery lineStates;
    private final FolderAccessService folders;

    PurchaseOrderReads(JdbcTemplate jdbc, AppUserRepository users, PurchaseOrderRepository pos, PurchaseOrderLineRepository lines,
                       StockItemRepository items, PurchaseOrderApproval approval, LineStateQuery lineStates, FolderAccessService folders) {
        this.jdbc = jdbc;
        this.users = users;
        this.pos = pos;
        this.lines = lines;
        this.items = items;
        this.approval = approval;
        this.lineStates = lineStates;
        this.folders = folders;
    }

    // ══════════════════════════════════════════════════════════════
    //  LIST — GET /api/purchase-orders?projectId=&status=&page=&size=
    // ══════════════════════════════════════════════════════════════

    public BcPage list(Authentication auth, UUID projectId, String statusStr, int page, int size) {
        AppUser me = currentUser(auth);
        String receives = PurchaseOrderAccess.receiveOnly(hasPermission(auth, "PURCHASE_READ"), me, hasPermission(auth, "STOCK_MOVE"));
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;

        // IDOR-safe project filter: owner sees all; non-owner only their projects
        if (projectId != null) {
            requireProjectVisible(me, projectId);
        }

        PurchaseOrderStatus statusFilter = parseStatus(statusStr); // null = all

        // Build the query — single SQL with subquery for lineCount (no N+1)
        StringBuilder sql = new StringBuilder("""
                select po.id, po.project_id, p.name as project_name,
                       po.supplier_party_id, party.name as supplier_name,
                       po.status::text as status, po.reference, po.ordered_at, po.expected_at,
                       po.created_by, po.created_at,
                       (select count(*) from purchase_order_line l where l.purchase_order_id = po.id) as line_count
                from purchase_order po
                join project p on p.id = po.project_id
                left join party on party.id = po.supplier_party_id
                where po.org_id = ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (projectId != null) {
            sql.append(" and po.project_id = ? ");
            args.add(projectId);
        }
        if (statusFilter != null) {
            sql.append(" and po.status = ?::text ");
            args.add(statusFilter.name());
        }
        // Non-owner: only BCs on projects they can see
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            sql.append(receives);
            args.add(me.getId());
        }
        sql.append(" order by po.ordered_at desc, po.created_at desc limit ? offset ?");
        args.add(size);
        args.add(page * size);

        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<BcListRow> items = rows.stream().map(r -> new BcListRow(
                (UUID) r.get("id"),
                (UUID) r.get("project_id"),
                (String) r.get("project_name"),
                (UUID) r.get("supplier_party_id"),
                (String) r.get("supplier_name"),
                (String) r.get("status"),
                (String) r.get("reference"),
                ((java.sql.Date) r.get("ordered_at")).toLocalDate(),
                r.get("expected_at") != null ? ((java.sql.Date) r.get("expected_at")).toLocalDate() : null,
                (UUID) r.get("created_by"),
                toInstant(r.get("created_at")),
                ((Number) r.get("line_count")).intValue()
        )).toList();

        // Total count (for pagination)
        StringBuilder countSql = new StringBuilder(
                "select count(*) from purchase_order po where po.org_id = ? ");
        List<Object> countArgs = new ArrayList<>();
        countArgs.add(me.getOrgId());
        if (projectId != null) {
            countSql.append(" and po.project_id = ? ");
            countArgs.add(projectId);
        }
        if (statusFilter != null) {
            countSql.append(" and po.status = ?::text ");
            countArgs.add(statusFilter.name());
        }
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            countSql.append(receives);
            countArgs.add(me.getId());
        }
        Long total = jdbc.queryForObject(countSql.toString(), Long.class, countArgs.toArray());
        if (total == null) total = 0L;

        return new BcPage(items, total, page, size);
    }

    // ══════════════════════════════════════════════════════════════
    //  DETAIL — GET /api/purchase-orders/{id}
    // ══════════════════════════════════════════════════════════════

    public BcResponse detail(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        boolean prices = Boolean.TRUE.equals(me.getIsOwner()) || hasPermission(auth, "PURCHASE_READ");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        return PurchaseOrderAccess.forReader(toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), 0), prices);
    }

    /** F3: same access rule as {@link #detail}; 404 for another company's BC. */
    public void requireReadable(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_READ", "bc-history");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
    }

    // ══════════════════════════════════════════════════════════════
    //  MATERIAL WARNINGS (Part 4.2 — shared by PaymentFacade + CashService)
    // ══════════════════════════════════════════════════════════════

    /**
     * Material-proof warnings of a BC: one French sentence for each line that does not agree.
     */
    public List<String> warningsToShow(Authentication auth, UUID bcId) {
        List<String> all = new ArrayList<>(computeMaterialWarnings(auth, bcId));
        all.addAll(jdbc.query("""
                select coalesce(reference, 'sans numéro'), match_reason from facture
                 where bc_id = ? and org_id = ? and status = 'VALIDATED' and match_reason is not null order by match_accepted_at
                """, (rs, i) -> "Facture " + rs.getString(1) + " validée avec un écart : « " + rs.getString(2) + " »", bcId, currentUser(auth).getOrgId()));
        return all;
    }

    /** Only the lines of the order, without the gaps accepted on its invoices. */
    public List<String> computeMaterialWarnings(Authentication auth, UUID bcId) {
        if (bcId == null) return List.of();
        AppUser me = currentUser(auth);
        if (pos.findByIdAndOrgId(bcId, me.getOrgId()).isEmpty()) return List.of();
        return lineStates.ofOrder(me.getOrgId(), bcId).stream().filter(l -> !"MATCHED".equals(l.state()))
                .map(l -> "Ligne « " + l.itemName() + " » : " + LineStateQuery.word(l.state()).toLowerCase(java.util.Locale.FRENCH) + " (commandé "
                        + l.ordered().stripTrailingZeros().toPlainString() + ", reçu " + l.received().stripTrailingZeros().toPlainString()
                        + ", facturé " + l.invoiced().stripTrailingZeros().toPlainString() + ").").toList();
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPERS 
    // ══════════════════════════════════════════════════════════════

    AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    boolean hasPermission(Authentication auth, String perm) {
        String authority = "PERM_" + perm;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    void requirePermission(Authentication auth, String perm, String action) {
        if (!hasPermission(auth, perm) && (auth.getAuthorities().isEmpty() || !Boolean.TRUE.equals(currentUser(auth).getIsOwner()))) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Permission manquante: PERM_" + perm + " — action: " + action);
        }
    }

    boolean isProjectMember(UUID userId, UUID projectId) {
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project_any(?, ?, 'PURCHASE_READ', 'STOCK_MOVE') then 1 else 0 end",
                Integer.class, projectId, userId);
        return cnt != null && cnt > 0;
    }

    void requireProjectVisible(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (!isProjectMember(me.getId(), projectId)) {
            throw new BusinessRuleException("FORBIDDEN", "Projet inaccessible");
        }
    }

    PurchaseOrder poOrNotFound(UUID orgId, UUID bcId) {
        return pos.findByIdAndOrgId(bcId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("BC_NOT_FOUND",
                        "Bon de commande introuvable"));
    }

    /** Document must exist in org and belong to a project the caller can access. */
    void assertDocumentAccessible(AppUser me, UUID documentId) {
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
        folders.assertMayTie(me.getId(), documentId);
    }

    String projectName(UUID projectId) {
        try {
            return jdbc.queryForObject(
                    "select name from project where id = ?", String.class, projectId);
        } catch (Exception e) {
            return null;
        }
    }

    String supplierName(PurchaseOrder po) {
        if (po.getSupplierPartyId() == null) return null;
        try {
            return jdbc.queryForObject(
                    "select name from party where id = ? and org_id = ?",
                    String.class, po.getSupplierPartyId(), po.getOrgId());
        } catch (Exception e) {
            return null;
        }
    }

    List<BcLineResponse> loadLines(PurchaseOrder po) {
        return lines.findByPurchaseOrderIdAndOrgIdOrderByCreatedAt(po.getId(), po.getOrgId())
                .stream().map(this::toLineResponse).toList();
    }

    BcLineResponse toLineResponse(PurchaseOrderLine l) {
        String itemName = null;
        Optional<StockItem> item = items.findByIdAndOrgId(l.getItemId(), l.getOrgId());
        if (item.isPresent()) itemName = item.get().getName();
        return new BcLineResponse(l.getId(), l.getPurchaseOrderId(), l.getItemId(), itemName,
                l.getQtyOrdered(), l.getUom(), l.getUnitPrice(), l.getNotes(),
                l.getCreatedBy(), l.getCreatedAt());
    }

    BcResponse toBcResponse(PurchaseOrder po, String projectName, String supplierName,
                                     List<BcLineResponse> lineList, int lineCountHint) {
        int lineCount = lineCountHint > 0 ? lineCountHint : lineList.size();
        UUID replacedBy = replacedBy(po);
        return new BcResponse(po.getId(), po.getOrgId(), po.getProjectId(), projectName,
                po.getSupplierPartyId(), supplierName,
                po.getStatus().name(), po.getReference(), po.getOrderedAt(),
                po.getExpectedAt(), po.getNotes(), po.getDocumentId(),
                po.getCreatedBy(), po.getCreatedAt(), po.getUpdatedAt(),
                lineCount, lineList,
                po.getNumber(), po.getReplacesId(), numberOf(po.getReplacesId(), po.getOrgId()),
                replacedBy, replacedBy == null ? null : numberOf(replacedBy, po.getOrgId()),
                po.getStatus() == PurchaseOrderStatus.PENDING_APPROVAL ? approval.cumulative(po) : null);
    }

    /** F8: the number (or, for a draft, the typed reference) of a BC, for the correction links. */
    String numberOf(UUID bcId, UUID orgId) {
        if (bcId == null) return null;
        List<String> r = jdbc.queryForList(
                "select coalesce(number, reference, 'Brouillon') from purchase_order where id = ? and org_id = ?",
                String.class, bcId, orgId);
        return r.isEmpty() ? null : r.get(0);
    }

    /** F8: the newest BC that corrects this one, or null. */
    UUID replacedBy(PurchaseOrder po) {
        if (po.getId() == null) return null;
        List<UUID> r = jdbc.queryForList(
                "select id from purchase_order where replaces_id = ? and org_id = ? order by created_at desc limit 1",
                UUID.class, po.getId(), po.getOrgId());
        return r.isEmpty() ? null : r.get(0);
    }

    PurchaseOrderStatus parseStatus(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return PurchaseOrderStatus.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("INVALID_STATUS",
                    "Statut invalide: " + s + " (valeurs: DRAFT, CONFIRMED, CANCELLED, CLOSED)");
        }
    }

    static java.time.Instant toInstant(Object o) {
        if (o == null) return null;
        if (o instanceof java.time.Instant i) return i;
        if (o instanceof java.sql.Timestamp ts) return ts.toInstant();
        if (o instanceof java.time.OffsetDateTime odt) return odt.toInstant();
        if (o instanceof java.time.LocalDateTime ldt) return ldt.toInstant(java.time.ZoneOffset.UTC);
        return java.time.Instant.parse(o.toString());
    }
}
