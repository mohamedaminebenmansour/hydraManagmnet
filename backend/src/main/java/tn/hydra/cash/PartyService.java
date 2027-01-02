package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.history.ChangeContext;
import tn.hydra.organization.TunisianIds;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tn.hydra.common.PressOnce;

/**
 * PartyService — directory of sous-traitants / fournisseurs per org.
 *
 * Phase 1: minimal CRUD. Party is referenced by cash_movement.party_id.
 * Soft-deactivate (active=false) is preferred over hard-delete once a party
 * is referenced by movements — see {@link #deleteOrDeactivate}.
 */
@Service
public class PartyService {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PartyDuplicateService duplicates;
    private final ChangeContext changeContext;
    private final PartyCreationRight creation;

    public PartyService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                        PartyDuplicateService duplicates, ChangeContext changeContext, PartyCreationRight creation) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.duplicates = duplicates;
        this.changeContext = changeContext;
        this.creation = creation;
    }

    /** Columns read for a party; merged_into_name = the record it was merged into (F4). */
    private static final String PARTY_COLUMNS = """
            p.id, p.org_id, p.name, p.type, p.phone, p.active, p.created_at, p.updated_at,
            p.tax_id, p.merged_into, (select m.name from party m where m.id = p.merged_into) as merged_into_name,
            p.is_supplier, p.is_sub, p.blocked_reason, p.payment_days, p.payment_end_of_month, p.usual_tva
            """;

    // ══════════════════════════════════════════════════════════════
    //  RESPONSE / REQUEST RECORDS
    // ══════════════════════════════════════════════════════════════

    /** type: the main role; supplier and sub: every role (T92, D219). blockedReason: not null = no new order. */
    public record PartyResponse(UUID id, UUID orgId, String name, String type,
                                  String phone, boolean active,
                                  Instant createdAt, Instant updatedAt,
                                  String taxId, UUID mergedInto, String mergedIntoName,
                                  boolean supplier, boolean sub, String blockedReason,
                                  Integer paymentDays, boolean paymentEndOfMonth, BigDecimal usualTva) {}

    /** forceReason: « créer quand même » despite a possible duplicate (CEN-05), kept in the history. */
    public record CreatePartyRequest(String name, String type, String phone, String taxId, String forceReason) {}
    public record UpdatePartyRequest(String name, String type, String phone, Boolean active, String taxId) {}

    // ══════════════════════════════════════════════════════════════
    //  AUTH HELPERS — uses PERM_PARTY_MANAGE for writes.
    //  Reads are gated by PERM_CASH_READ at the controller level (@PreAuthorize).
    // ══════════════════════════════════════════════════════════════

    private AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    /** True if the caller holds the given PERM_ authority (or is_owner). */
    private boolean hasPermission(Authentication auth, String perm) {
        String authority = "PERM_" + perm;
        return auth.getAuthorities().stream()
                .map(org.springframework.security.core.GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    /**
     * Anyone with PERM_PARTY_MANAGE can write parties. The controller
     * @PreAuthorize already enforces this; we double-check here as
     * defence-in-depth (and to give a clearer BusinessRuleException vs
     * Spring's default 403 AccessDenied body).
     */
    private void requireCanManage(Authentication auth, AppUser me) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (!hasPermission(auth, "PARTY_MANAGE")) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Permission manquante: PERM_PARTY_MANAGE — gestion des tiers");
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  LIST
    // ══════════════════════════════════════════════════════════════

    /** List parties in caller's org. Optional type filter ('SUB'|'SUPPLIER'|'OTHER').
     *  By default returns only active parties; pass includeInactive=true to see all. */
    public List<PartyResponse> list(Authentication auth, String type, boolean includeInactive) {
        AppUser me = currentUser(auth);
        StringBuilder sql = new StringBuilder("select " + PARTY_COLUMNS
                + " from party p where p.org_id = ? and p.merged_into is null");
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (type != null && !type.isBlank()) {
            sql.append(switch (type.trim()) {
                case "SUPPLIER" -> " and p.is_supplier";
                case "SUB" -> " and p.is_sub";
                default -> " and not p.is_supplier and not p.is_sub";
            });
        }
        if (!includeInactive) {
            sql.append(" and p.active = true");
        }
        sql.append(" order by p.active desc, p.name asc");

        return jdbc.queryForList(sql.toString(), args.toArray())
                .stream().map(PartyService::toResponse).toList();
    }

    /** Single party by id — must belong to caller's org. */
    public PartyResponse get(Authentication auth, UUID id) {
        AppUser me = currentUser(auth);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select " + PARTY_COLUMNS + " from party p where p.id = ? and p.org_id = ?", id, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        }
        return toResponse(rows.get(0));
    }

    // ══════════════════════════════════════════════════════════════
    //  CREATE / UPDATE
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public PartyResponse create(Authentication auth, CreatePartyRequest req) {
        AppUser me = currentUser(auth);
        boolean manages = Boolean.TRUE.equals(me.getIsOwner()) || hasPermission(auth, "PARTY_MANAGE");
        if (!manages) creation.require(auth, me);
        PressOnce.check(jdbc, me.getOrgId(), me.getId());

        if (req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("NAME_REQUIRED", "Le nom du tiers est obligatoire");
        }
        String type = manages ? normalizeType(req.type()) : "SUPPLIER";       // T92: an order or an invoice names a supplier, nothing else
        String taxId = taxIdOrNull(req.taxId());

        // F4 (CEN-05): look for the same company first. Same tax id = refused; similar name = needs a reason.
        List<PartyDuplicateService.Candidate> found = duplicates.candidates(me.getOrgId(), req.name(), taxId, null);
        refuseSameTaxId(found);
        if (!found.isEmpty()) {
            if (req.forceReason() == null || req.forceReason().isBlank()) {
                throw new BusinessRuleException("PARTY_DUPLICATE", "Ce tiers existe peut-être déjà : "
                        + String.join(", ", found.stream().map(PartyDuplicateService.Candidate::name).toList())
                        + ". Donnez un motif pour le créer quand même.");
            }
            changeContext.reason("Créé malgré un doublon possible : " + req.forceReason().trim());
        }

        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into party (id, org_id, name, type, phone, active, created_at, updated_at, tax_id)
                values (?, ?, ?, ?, ?, true, now(), now(), ?)
                """, id, me.getOrgId(), req.name().trim(), type,
                blankToNull(req.phone()), taxId);   // name_key: set by the database (V62 trigger)

        audit.log("PARTY_CREATED", "party", id,
                "{\"name\":\"" + jsonEscape(req.name().trim()) +
                "\",\"type\":\"" + type + "\"}");

        return get(auth, id);
    }

    @Transactional
    public PartyResponse update(Authentication auth, UUID id, UpdatePartyRequest req) {
        AppUser me = currentUser(auth);
        requireCanManage(auth, me);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id from party where id = ? and org_id = ?", id, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        }

        // Build SET clause dynamically — only update provided fields
        List<String> sets = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        if (req.name() != null && !req.name().isBlank()) {
            sets.add("name = ?"); args.add(req.name().trim());
        }
        if (req.taxId() != null) {
            String taxId = taxIdOrNull(req.taxId());
            if (taxId != null) refuseSameTaxId(duplicates.candidates(me.getOrgId(), "", taxId, id));
            sets.add("tax_id = ?"); args.add(taxId);
        }
        if (req.type() != null && !req.type().isBlank()) {
            // One word replaces every role; several roles are given with PartyTermsService.
            String type = normalizeType(req.type());
            sets.add("type = ?"); args.add(type);
            sets.add("is_supplier = ?"); args.add("SUPPLIER".equals(type));
            sets.add("is_sub = ?"); args.add("SUB".equals(type));
        }
        if (req.phone() != null) {
            sets.add("phone = ?"); args.add(blankToNull(req.phone()));
        }
        if (req.active() != null) {
            sets.add("active = ?"); args.add(req.active());
        }
        if (sets.isEmpty()) {
            return get(auth, id); // nothing to update
        }
        sets.add("updated_at = now()");
        args.add(id);
        args.add(me.getOrgId());

        jdbc.update("update party set " + String.join(", ", sets) +
                " where id = ? and org_id = ?", args.toArray());

        return get(auth, id);
    }

    /**
     * Soft-deactivate a party (preferred). Hard-delete only if no movement references it.
     * Either way, the caller must be FINANCE/OWNER.
     */
    @Transactional
    public void deleteOrDeactivate(Authentication auth, UUID id) {
        AppUser me = currentUser(auth);
        requireCanManage(auth, me);

        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id from party where id = ? and org_id = ?", id, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        }

        // F4 (CEN-04): never delete a party something points to (any table, read from the catalogue).
        int refCount = duplicates.usageCount(id);
        if (refCount > 0) {
            // Soft-deactivate to preserve movement history
            jdbc.update("update party set active = false, updated_at = now() where id = ?", id);
        } else {
            jdbc.update("delete from party where id = ?", id);
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPERS
    // ══════════════════════════════════════════════════════════════

    private static String normalizeType(String type) {
        if (type == null) return "OTHER";
        String t = type.trim().toUpperCase();
        return switch (t) {
            case "SUB", "SOUS_TRAITANT", "SOUS-TRAITANT" -> "SUB";
            case "SUPPLIER", "FOURNISSEUR", "SUP" -> "SUPPLIER";
            default -> "OTHER";
        };
    }

    /** Normalised matricule fiscal, or null when empty; refuses a malformed one. */
    static String taxIdOrNull(String raw) {
        if (raw == null || raw.isBlank()) return null;
        TunisianIds.validateMf(raw).ifPresent(msg -> {
            throw new BadRequestException("PARTY_TAX_ID_INVALID", "Matricule fiscal invalide. " + msg);
        });
        return TunisianIds.normalizeMf(raw);
    }

    static void refuseSameTaxId(List<PartyDuplicateService.Candidate> found) {
        found.stream().filter(c -> "Même matricule fiscal".equals(c.reason())).findFirst().ifPresent(c -> {
            throw new BusinessRuleException("PARTY_TAX_ID_USED",
                    "Ce matricule fiscal est déjà celui de « " + c.name() + " ».");
        });
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static PartyResponse toResponse(Map<String, Object> row) {
        return new PartyResponse(
                (UUID) row.get("id"),
                (UUID) row.get("org_id"),
                (String) row.get("name"),
                (String) row.get("type"),
                (String) row.get("phone"),
                Boolean.TRUE.equals(row.get("active")),
                toInstant(row.get("created_at")),
                toInstant(row.get("updated_at")),
                PartyDuplicateService.formatTax((String) row.get("tax_id")),
                (UUID) row.get("merged_into"),
                (String) row.get("merged_into_name"),
                Boolean.TRUE.equals(row.get("is_supplier")), Boolean.TRUE.equals(row.get("is_sub")), (String) row.get("blocked_reason"),
                (Integer) row.get("payment_days"), Boolean.TRUE.equals(row.get("payment_end_of_month")), (BigDecimal) row.get("usual_tva")
        );
    }

    private static Instant toInstant(Object value) {
        if (value == null) return null;
        if (value instanceof Instant i) return i;
        if (value instanceof java.sql.Timestamp ts) return ts.toInstant();
        return java.time.Instant.parse(value.toString());
    }
}
