package tn.hydra.stock.catalogue;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads the articles: the list, its Excel file, one sheet (docs/modules/stock/catalogue.md §7). */
@Component
public class ItemQuery {

    public record Row(UUID id, String code, String name, String unit, UUID familyId, String familyName, String size, boolean toComplete, boolean active, int names) {}

    public record Page(List<Row> items, long total, int page, int size) {}

    /** state: ACTIVE (when nothing is said), TO_COMPLETE, NO_FAMILY, STOPPED. */
    public record Filter(List<UUID> familyId, List<String> mainSize, List<String> state, String q) {}

    /** value: what is stored; shown: what is read. */
    public record Said(UUID traitId, String label, String value, String shown, boolean identity, boolean missing) {}

    public record Name(String supplier, String name, String unit, String factor) {}

    /** used: its unit does not change any more. supplierNames: null when this person may not see the purchases. */
    public record Sheet(UUID id, String code, String name, String unit, boolean active, UUID familyId, String familyName, List<Said> traits, boolean toComplete, String brand, UUID brandReasonId,
                        String brandReason, boolean used, int version, List<String> oldCodes, List<Name> supplierNames) {}

    private static final Set<String> STATES = Set.of("ACTIVE", "TO_COMPLETE", "NO_FAMILY", "STOPPED");
    private static final int EXPORT_LIMIT = 20_000;
    private static final String FROM = " from stock_item i left join item_family f on f.id = i.family_id ";
    /** Everything somebody may call this article: our name and code, the codes of before, the other names, the names of the suppliers. */
    private static final String HAYSTACK = """
            lower(translate(concat_ws(' ', i.name, i.code, (select string_agg(o.code, ' ') from item_old_code o where o.item_id = i.id), (select string_agg(a.alias, ' ') from item_alias a where a.item_id = i.id),
                  (select string_agg(n.name_key, ' ') from supplier_item_name n where n.item_id = i.id)), 'ÀÂÄÉÈÊËÎÏÔÖÙÛÜÇàâäéèêëîïôöùûüç', 'AAAEEEEIIOOUUUCaaaeeeeiioouuuc'))""";

    private final JdbcTemplate jdbc;
    private final Families families;

    public ItemQuery(JdbcTemplate jdbc, Families families) {
        this.jdbc = jdbc;
        this.families = families;
    }

    @Transactional(readOnly = true)
    public Page page(UUID org, Filter f, int page, int size) {
        int s = size <= 0 || size > 200 ? 50 : size, n = Math.max(page, 0);
        List<Object> args = new ArrayList<>();
        String where = where(org, f, args);
        long total = jdbc.queryForObject("select count(*)" + FROM + where, Long.class, args.toArray());
        return new Page(rows(where, args, s, (long) n * s), total, n, s);
    }

    /** The sizes that exist, for the filter. */
    @Transactional(readOnly = true)
    public List<String> sizes(UUID org) {
        return jdbc.queryForList("select main_size from (select distinct main_size from stock_item where org_id = ? and main_size is not null) x order by main_size::numeric", String.class, org);
    }

    @Transactional(readOnly = true)
    public byte[] export(UUID org, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(org, f, args);
        return ExcelTable.write("Articles", new String[] {"Code", "Article", "Unité", "Famille", "Taille", "À compléter", "Actif", "Noms chez les fournisseurs"},
                rows(where, args, EXPORT_LIMIT, 0).stream().map(r -> new Object[] {r.code(), r.name(), r.unit(), r.familyName(), r.size(), r.toComplete() ? "Oui" : "", r.active() ? "Oui" : "Non", r.names()}).toList());
    }

    @Transactional
    public Sheet one(UUID org, UUID id, boolean purchases) {
        List<Family> all = families.open(org);
        return jdbc.query("""
                select i.*, l.label as reason,
                       exists (select 1 from stock_move x where x.item_id = i.id) or exists (select 1 from purchase_order_line x where x.item_id = i.id)
                       or exists (select 1 from bon_livraison_line x where x.item_id = i.id) or exists (select 1 from facture_line x where x.item_id = i.id)
                       or exists (select 1 from price_request_line x where x.item_id = i.id) or exists (select 1 from supplier_quote_line x where x.item_id = i.id)
                       or exists (select 1 from supplier_item_name x where x.item_id = i.id) or exists (select 1 from item_need x where x.item_id = i.id) as used
                  from stock_item i left join company_list_item l on l.id = i.brand_reason_id where i.id = ? and i.org_id = ?
                """, (rs, n) -> sheet(rs, all, org, purchases), id, org).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ITEM_NOT_FOUND", "Article introuvable."));
    }

    private Sheet sheet(ResultSet rs, List<Family> all, UUID org, boolean purchases) throws SQLException {
        UUID id = rs.getObject("id", UUID.class), familyId = rs.getObject("family_id", UUID.class);
        Family family = all.stream().filter(f -> f.id().equals(familyId)).findFirst().orElse(null);
        Map<UUID, String> values = families.values(rs.getString("traits"));
        List<Said> said = family == null ? List.of() : family.active().stream().map(t -> {
            String v = values.get(t.id());
            return new Said(t.id(), t.label(), v, v == null ? null : (t.before() + " " + (t.kind() == Family.Kind.NUMBER ? v.replace('.', ',') : t.shown(v)) + t.after()).trim(), t.identity(), t.required() && v == null);
        }).toList();
        List<Name> names = !purchases ? null : jdbc.query("""
                select p.name, n.name_key, n.unit_key, trim_scale(n.factor) from supplier_item_name n join party p on p.id = n.supplier_id where n.org_id = ? and n.item_id = ? order by p.name, n.name_key
                """, (r, i) -> new Name(r.getString(1), String.join(" · ", java.util.Arrays.stream(r.getString(2).split("\\|", 2)).filter(x -> !x.isBlank()).toList()), r.getString(3), r.getBigDecimal(4).toPlainString()), org, id);
        return new Sheet(id, rs.getString("code"), rs.getString("name"), rs.getString("uom"), rs.getBoolean("active"), familyId, family == null ? null : family.name(), said, rs.getBoolean("to_complete"),
                rs.getString("brand"), rs.getObject("brand_reason_id", UUID.class), rs.getString("reason"), rs.getBoolean("used"), rs.getInt("version"),
                jdbc.queryForList("select o.code from item_old_code o join stock_item i on i.id = o.item_id where o.org_id = ? and o.item_id = ? and lower(o.code) is distinct from lower(i.code) order by o.created_at desc", String.class, org, id),
                names);
    }

    private List<Row> rows(String where, List<Object> before, int limit, long offset) {
        List<Object> args = new ArrayList<>(before);
        args.add(limit);
        args.add(offset);
        return jdbc.query("select i.id, i.code, i.name, i.uom, i.family_id, f.name, i.main_size, i.to_complete, i.active, (select count(*) from supplier_item_name n where n.item_id = i.id)" + FROM + where
                        + " order by f.sort_order nulls last, i.main_size::numeric nulls last, lower(i.name), i.id limit ? offset ?",
                (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getBoolean(8),
                        rs.getBoolean(9), rs.getInt(10)), args.toArray());
    }

    private static String where(UUID org, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where i.org_id = ?");
        args.add(org);
        in(w, args, "i.family_id", f.familyId());
        in(w, args, "i.main_size", f.mainSize());
        List<String> states = f.state() == null || f.state().isEmpty() ? List.of("ACTIVE") : f.state();
        if (!STATES.containsAll(states)) throw new BadRequestException("INVALID_STATUS", "Statut inconnu.");
        w.append(" and (").append(String.join(" or ", states.stream().map(s -> switch (s) {
            case "ACTIVE" -> "i.active";
            case "TO_COMPLETE" -> "(i.active and i.to_complete)";
            case "NO_FAMILY" -> "(i.active and i.family_id is null)";
            default -> "not i.active";
        }).toList())).append(")");
        if (f.q() != null) {
            for (String word : tn.hydra.common.WordMatch.plain(f.q()).trim().split("\\s+")) {
                if (word.isEmpty()) continue;
                w.append(" and ").append(HAYSTACK).append(" like ?");
                args.add("%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
            }
        }
        return w.toString();
    }

    private static void in(StringBuilder w, List<Object> args, String column, List<?> values) {
        if (values == null || values.isEmpty()) return;
        w.append(" and ").append(column).append(" in (").append(String.join(",", values.stream().map(v -> "?").toList())).append(")");
        args.addAll(values);
    }
}
