package tn.hydra.history;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * F3 (TRA-05): reads the database history (change_log, V61) of one record and its child rows and
 * returns it ready to display for a non-developer: French field names, French status labels, names
 * instead of ids, dates as dd/MM/yyyy. Access checks are done by the caller (the record's service);
 * RLS on change_log keeps every company to its own rows.
 */
@Service
public class ChangeHistoryService {

    /** One change, ready to display. */
    public record Entry(String at, String userName, String origin, String action, String target,
                        List<Change> changes, String reason) { }

    /** One field: before → after (null when there is no value). */
    public record Change(String field, String before, String after) { }

    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** Technical columns never shown. */
    private static final Set<String> HIDDEN = Set.of(
            "id", "org_id", "created_by", "created_at", "updated_at", "version", "purchase_order_id");

    private static final Map<String, String> ORIGINS = Map.of(
            "API", "Écran", "IMPORT", "Import", "SYSTEM", "Système", "SQL", "SQL direct");

    private static final Map<String, String> ACTIONS = Map.of(
            "INSERT", "Création", "UPDATE", "Modification", "DELETE", "Suppression");

    private static final Map<String, String> BC_STATUS = Map.of(
            "DRAFT", "Brouillon", "CONFIRMED", "Confirmé", "CANCELLED", "Annulé", "CLOSED", "Clôturé");

    /** French names of the purchase-order columns (header and lines). */
    private static final Map<String, String> BC_FIELDS = Map.ofEntries(
            Map.entry("project_id", "Chantier"),
            Map.entry("supplier_party_id", "Fournisseur"),
            Map.entry("status", "Statut"),
            Map.entry("reference", "Référence"),
            Map.entry("ordered_at", "Date"),
            Map.entry("expected_at", "Livraison prévue"),
            Map.entry("notes", "Notes"),
            Map.entry("document_id", "BC numérisé"),
            Map.entry("item_id", "Article"),
            Map.entry("qty_ordered", "Quantité"),
            Map.entry("uom", "Unité"),
            Map.entry("unit_price", "Prix unitaire"));

    private final JdbcTemplate jdbc;

    public ChangeHistoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** History of one purchase order and its lines, newest first. The caller has checked access. */
    @Transactional(readOnly = true)
    public List<Entry> purchaseOrder(UUID poId) {
        String id = poId.toString();
        // One row per (change, field): the database splits before / after into text values,
        // so numbers keep their exact written form (12.500) and Java parses no JSON.
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select l.id, l.occurred_at, l.table_name, l.row_id, l.op, l.reason, l.origin, u.full_name,
                       k.key, l.before ->> k.key as before_value, l.after ->> k.key as after_value
                  from change_log l
                  left join app_user u on u.id = l.user_id
                  left join lateral jsonb_object_keys(coalesce(l.before, '{}'::jsonb)
                                                      || coalesce(l.after, '{}'::jsonb)) as k(key) on true
                 where (l.table_name = 'purchase_order' and l.row_id = ?)
                    or (l.table_name = 'purchase_order_line' and l.parent_id = ?)
                 order by l.occurred_at desc, l.id desc, k.key
                """, id, id);

        // A line update holds only the changed columns: find each line's article from its other rows.
        Map<String, String> lineItem = new HashMap<>();
        for (Map<String, Object> r : rows) {
            if ("purchase_order_line".equals(r.get("table_name")) && "item_id".equals(r.get("key"))) {
                Object item = r.get("after_value") != null ? r.get("after_value") : r.get("before_value");
                if (item != null) lineItem.putIfAbsent((String) r.get("row_id"), item.toString());
            }
        }

        Names names = new Names();
        Map<Long, Entry> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            long changeId = ((Number) r.get("id")).longValue();
            Entry e = out.computeIfAbsent(changeId, k -> {
                boolean line = "purchase_order_line".equals(r.get("table_name"));
                String target = line
                        ? "Ligne : " + orDash(names.item(lineItem.get((String) r.get("row_id"))))
                        : "Bon de commande";
                return new Entry(
                        at(r.get("occurred_at")),
                        r.get("full_name") != null ? (String) r.get("full_name") : "—",
                        ORIGINS.getOrDefault((String) r.get("origin"), (String) r.get("origin")),
                        ACTIONS.getOrDefault((String) r.get("op"), (String) r.get("op")),
                        target,
                        new ArrayList<>(),
                        (String) r.get("reason"));
            });
            String field = (String) r.get("key");
            if (field == null || HIDDEN.contains(field)) continue;
            String before = value(field, (String) r.get("before_value"), names);
            String after = value(field, (String) r.get("after_value"), names);
            if (before == null && after == null) continue;
            e.changes().add(new Change(BC_FIELDS.getOrDefault(field, field), before, after));
        }
        return new ArrayList<>(out.values());
    }

    private String value(String field, String s, Names names) {
        if (s == null) return null;
        return switch (field) {
            case "status" -> BC_STATUS.getOrDefault(s, s);
            case "supplier_party_id" -> names.party(s);
            case "project_id" -> names.project(s);
            case "item_id" -> names.item(s);
            case "document_id" -> "Joint";
            case "ordered_at", "expected_at" -> day(s);
            default -> s;
        };
    }

    private String day(String iso) {
        try {
            return LocalDate.parse(iso).format(DAY);
        } catch (RuntimeException e) {
            return iso;
        }
    }

    private static String at(Object ts) {
        if (ts instanceof java.sql.Timestamp t) return t.toInstant().atZone(TUNIS).format(AT);
        if (ts instanceof OffsetDateTime o) return o.atZoneSameInstant(TUNIS).format(AT);
        return String.valueOf(ts);
    }

    private static String orDash(String s) {
        return s == null ? "—" : s;
    }

    /** Names looked up once per id (RLS limits them to the current company). */
    private final class Names {
        private final Map<String, String> cache = new HashMap<>();

        String party(String id)   { return name("party", id); }
        String project(String id) { return name("project", id); }
        String item(String id)    { return name("stock_item", id); }

        private String name(String table, String id) {
            if (id == null) return null;
            return cache.computeIfAbsent(table + ":" + id, k -> {
                List<String> found = jdbc.queryForList(
                        "select name from " + table + " where id = ?::uuid", String.class, id);
                return found.isEmpty() ? "(supprimé)" : found.get(0);
            });
        }
    }
}
