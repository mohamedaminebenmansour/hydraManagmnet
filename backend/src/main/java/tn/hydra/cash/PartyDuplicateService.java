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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * F4 (CEN-01, CEN-04, CEN-05): finds third parties that are probably the same company and merges them.
 * A merge moves every reference to the kept record (found in the database catalogue, so a new table that
 * points to party is covered without code), keeps the merged record as an inactive alias, never deletes.
 */
@Service
public class PartyDuplicateService {

    /** A record that probably is the company being typed, and why. */
    public record Candidate(UUID id, String name, String type, String taxId, String reason) { }

    /** One active record inside a group of likely duplicates, with what points to it. */
    public record Member(UUID id, String name, String type, String taxId, String phone,
                         Map<String, Integer> usage) { }

    public record Group(String reason, List<Member> members) { }

    public record MergeRequest(List<UUID> mergeIds, String reason) { }

    /** A column that points to party(id). */
    record Reference(String table, String column) { }

    /**
     * Append-only ledgers: a database trigger refuses any update. Their rows keep pointing to the merged
     * record, which stays as an alias of the kept one (merged_into). Decision D132.
     */
    static final Set<String> FROZEN_TABLES = Set.of("stock_move");

    private static final Map<String, String> LABELS = Map.of(
            "purchase_order", "Bons de commande",
            "bon_livraison", "Bons de livraison",
            "facture", "Factures",
            "cash_movement", "Mouvements de caisse",
            "stock_move", "Mouvements de stock",
            "ticket", "Signalements",
            "party", "Tiers déjà fusionnés");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final ChangeContext changeContext;

    public PartyDuplicateService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                                 ChangeContext changeContext) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.changeContext = changeContext;
    }

    // ── Candidates while creating ────────────────────────────────────────────

    /** Records of my company that look like (name, taxId); a merged record proposes the one it was merged into. */
    public List<Candidate> candidates(Authentication auth, String name, String taxId) {
        return candidates(me(auth).getOrgId(), name, taxId, null);
    }

    List<Candidate> candidates(UUID orgId, String name, String taxId, UUID excludeId) {
        String key = PartyIdentity.nameKey(name);
        String tax = taxId == null || taxId.isBlank() ? null : TunisianIds.normalizeMf(taxId);
        Map<UUID, Map<String, Object>> byId = new HashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, name, type, tax_id, name_key, merged_into from party where org_id = ?
                """, orgId);
        rows.forEach(r -> byId.put((UUID) r.get("id"), r));

        Map<UUID, Candidate> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String reason = tax != null && tax.equals(r.get("tax_id")) ? "Même matricule fiscal"
                    : PartyIdentity.similarity(key, (String) r.get("name_key"));
            if (reason == null) continue;
            Map<String, Object> target = r.get("merged_into") != null ? byId.get((UUID) r.get("merged_into")) : r;
            if (target == null) continue;
            UUID id = (UUID) target.get("id");
            if (id.equals(excludeId)) continue;
            Candidate c = new Candidate(id, (String) target.get("name"), (String) target.get("type"),
                    formatTax((String) target.get("tax_id")), reason);
            Candidate old = out.get(id);
            if (old == null || rank(reason) < rank(old.reason())) out.put(id, c);
        }
        return out.values().stream().sorted((a, b) -> rank(a.reason()) - rank(b.reason())).toList();
    }

    private static int rank(String reason) {
        return switch (reason) {
            case "Même matricule fiscal" -> 0;
            case "Même nom" -> 1;
            default -> 2;
        };
    }

    // ── Report of existing duplicates (owner) ────────────────────────────────

    public List<Group> report(Authentication auth) {
        AppUser me = requireOwner(auth);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, name, type, tax_id, phone, name_key from party
                 where org_id = ? and merged_into is null and active = true
                 order by name
                """, me.getOrgId());
        int n = rows.size();
        int[] parent = new int[n];
        String[] why = new String[n];
        for (int i = 0; i < n; i++) parent[i] = i;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                String reason = PartyIdentity.similarity((String) rows.get(i).get("name_key"),
                        (String) rows.get(j).get("name_key"));
                if (reason == null) continue;
                int ri = root(parent, i), rj = root(parent, j);
                if (ri != rj) parent[rj] = ri;
                int r = root(parent, i);
                if (why[r] == null || rank(reason) < rank(why[r])) why[r] = reason;
            }
        }
        Map<Integer, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) groups.computeIfAbsent(root(parent, i), k -> new ArrayList<>()).add(i);

        List<Reference> refs = references();
        Map<UUID, Map<String, Integer>> used = usage(refs, groups.values().stream().filter(g -> g.size() > 1).flatMap(List::stream).map(i -> (UUID) rows.get(i).get("id")).toList());
        List<Group> out = new ArrayList<>();
        for (Map.Entry<Integer, List<Integer>> g : groups.entrySet()) {
            if (g.getValue().size() < 2) continue;
            List<Member> members = new ArrayList<>();
            for (int i : g.getValue()) {
                Map<String, Object> r = rows.get(i);
                UUID id = (UUID) r.get("id");
                members.add(new Member(id, (String) r.get("name"), (String) r.get("type"),
                        formatTax((String) r.get("tax_id")), (String) r.get("phone"), used.getOrDefault(id, Map.of())));
            }
            String reason = why[g.getKey()] != null ? why[g.getKey()] : "Nom proche";
            out.add(new Group(reason, members));
        }
        return out;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) i = parent[i] = parent[parent[i]];
        return i;
    }

    /** What points to each of these records, by French label (only non-zero counts). One question per table, for all the records (VI-9). */
    private Map<UUID, Map<String, Integer>> usage(List<Reference> refs, List<UUID> ids) {
        Map<UUID, Map<String, Integer>> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (Reference ref : refs) {
            String column = quote(ref.column());
            jdbc.query("select " + column + ", count(*) from " + quote(ref.table()) + " where " + column + " = any (?) group by 1", rs -> {
                out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new LinkedHashMap<>()).merge(LABELS.getOrDefault(ref.table(), ref.table()), rs.getInt(2), Integer::sum);
            }, (Object) ids.toArray(UUID[]::new));
        }
        return out;
    }

    /** Total number of rows that point to this record (any table). */
    int usageCount(UUID id) {
        return usage(references(), List.of(id)).getOrDefault(id, Map.of()).values().stream().mapToInt(Integer::intValue).sum();
    }

    // ── Merge (owner) ───────────────────────────────────────────────────────

    @Transactional
    public void merge(Authentication auth, UUID keepId, MergeRequest req) {
        AppUser me = requireOwner(auth);
        if (req == null || req.mergeIds() == null || req.mergeIds().isEmpty()) {
            throw new BadRequestException("MERGE_EMPTY", "Choisissez au moins un tiers à fusionner.");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw new BadRequestException("MERGE_REASON_REQUIRED", "Le motif de la fusion est obligatoire.");
        }
        Set<UUID> merged = new LinkedHashSet<>(req.mergeIds());
        if (merged.contains(keepId)) {
            throw new BusinessRuleException("MERGE_SELF", "Un tiers ne peut pas être fusionné avec lui-même.");
        }
        Map<String, Object> keep = row(me.getOrgId(), keepId);
        if (keep.get("merged_into") != null) {
            throw new BusinessRuleException("MERGE_INTO_MERGED", "Ce tiers a déjà été fusionné dans un autre.");
        }
        String taxId = (String) keep.get("tax_id");
        String phone = (String) keep.get("phone");
        List<String> names = new ArrayList<>();
        for (UUID id : merged) {
            Map<String, Object> r = row(me.getOrgId(), id);
            if (r.get("merged_into") != null) {
                throw new BusinessRuleException("MERGE_ALREADY_MERGED", "« " + r.get("name") + " » est déjà fusionné.");
            }
            String otherTax = (String) r.get("tax_id");
            if (otherTax != null && taxId != null && !otherTax.equals(taxId)) {
                throw new BusinessRuleException("MERGE_TAX_ID_DIFFERENT",
                        "« " + r.get("name") + " » a un autre matricule fiscal : ce n'est pas la même société.");
            }
            if (taxId == null) taxId = otherTax;
            if (phone == null) phone = (String) r.get("phone");
            names.add((String) r.get("name"));
        }

        changeContext.reason("Fusion de tiers : " + req.reason().trim());
        // V66: locked BCs and movements accept a new party id during this merge only (same company).
        jdbc.queryForObject("select set_config('hydra.party_merge', 'on', true)", String.class);
        List<Reference> refs = references();
        for (UUID id : merged) {
            // V1.5 (D145): one approved and one waiting RIB per third party; those of the kept record win.
            jdbc.update("""
                    update party_rib r set status = case r.status when 'ACTIVE' then 'REPLACED' else 'CANCELLED' end,
                           replaced_at = case r.status when 'ACTIVE' then now() end
                     where r.party_id = ? and r.status in ('ACTIVE', 'PROPOSED')
                       and exists (select 1 from party_rib k where k.party_id = ? and k.status = r.status)
                    """, id, keepId);
            for (Reference ref : refs) {
                if (FROZEN_TABLES.contains(ref.table())) continue;
                jdbc.update("update " + quote(ref.table()) + " set " + quote(ref.column()) + " = ? where "
                        + quote(ref.column()) + " = ?", keepId, id);
            }
            jdbc.update("""
                    update party set active = false, merged_into = ?, merge_reason = ?, updated_at = now()
                     where id = ? and org_id = ?
                    """, keepId, req.reason().trim(), id, me.getOrgId());
        }
        jdbc.update("update party set tax_id = ?, phone = ?, updated_at = now() where id = ? and org_id = ?",
                taxId, phone, keepId, me.getOrgId());
        // T92: the kept record has the roles of all of them; its own terms win, a missing one is taken.
        for (UUID id : merged) {
            jdbc.update("""
                    update party k set is_supplier = k.is_supplier or m.is_supplier, is_sub = k.is_sub or m.is_sub, sells = coalesce(k.sells, m.sells),
                           contact_name = coalesce(k.contact_name, m.contact_name), email = coalesce(k.email, m.email), usual_tva = coalesce(k.usual_tva, m.usual_tva),
                           payment_end_of_month = case when k.payment_days is null then m.payment_end_of_month else k.payment_end_of_month end,
                           payment_days = coalesce(k.payment_days, m.payment_days),
                           blocked_at = coalesce(k.blocked_at, m.blocked_at), blocked_by = coalesce(k.blocked_by, m.blocked_by), blocked_reason = coalesce(k.blocked_reason, m.blocked_reason)
                      from party m where k.id = ? and m.id = ? and m.org_id = k.org_id
                    """, keepId, id);
        }
        // T35 S1: a kept record without any address takes the one of a merged record, whole: never a street of one and a city of the other.
        for (UUID id : merged) {
            jdbc.update("""
                    update party k set address = m.address, city = m.city from party m
                     where k.id = ? and m.id = ? and m.org_id = k.org_id and k.address is null and k.city is null
                    """, keepId, id);
            jdbc.update("update party k set rne = m.rne from party m where k.id = ? and m.id = ? and m.org_id = k.org_id and k.rne is null", keepId, id);
        }

        audit.log("PARTY_MERGED", "party", keepId, "{\"merged\":" + merged.stream()
                .map(u -> "\"" + u + "\"").toList() + ",\"count\":" + names.size() + "}");
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    /** Every column that references party(id), read from the database catalogue. */
    List<Reference> references() {
        return jdbc.query("""
                select cl.relname as tbl, a.attname as col
                  from pg_constraint c
                  join pg_class cl on cl.oid = c.conrelid
                  join pg_namespace n on n.oid = cl.relnamespace and n.nspname = 'public'
                  join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                 where c.contype = 'f' and c.confrelid = 'public.party'::regclass
                   and array_length(c.conkey, 1) = 1
                 order by 1, 2
                """, (rs, i) -> new Reference(rs.getString("tbl"), rs.getString("col")));
    }

    private Map<String, Object> row(UUID orgId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, tax_id, phone, merged_into from party where id = ? and org_id = ?", id, orgId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        return rows.get(0);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    /** F5: permission PARTY_ADMIN (BE-12, no check by role name); the company owner holds every permission. */
    private AppUser requireOwner(Authentication auth) {
        AppUser me = me(auth);
        boolean allowed = Boolean.TRUE.equals(me.getIsOwner()) || auth.getAuthorities().stream()
                .anyMatch(a -> "PERM_PARTY_ADMIN".equals(a.getAuthority()));
        if (!allowed) {
            throw new BusinessRuleException("FORBIDDEN", "Permission manquante : fusion des tiers (PARTY_ADMIN).");
        }
        return me;
    }

    private static String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    static String formatTax(String normalized) {
        return normalized == null ? null : TunisianIds.formatMf(normalized);
    }
}
