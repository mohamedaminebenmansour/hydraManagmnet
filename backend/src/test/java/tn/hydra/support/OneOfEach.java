package tn.hydra.support;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * T188: one record in every table of a company, read from the catalogue of the database: a table made tomorrow gets its record without a line here.
 * Every foreign key goes to the record of the other table, every free text says {@link #MARK}. The records make no sense as a story: they are there to be
 * reached by the wrong person. Triggers and foreign keys are off while they are written. Invented data only.
 */
public final class OneOfEach {

    public static final String MARK = "VOISIN";

    /** Not a record of a company, or written by the test itself. */
    private static final Set<String> LEFT = Set.of("organization", "app_user", "project", "permission", "role_permission", "incompatible_role_pair", "flyway_schema_history", "spring_session", "spring_session_attributes",
            "user_role", "event_log", "change_log");

    /** What the rules of a table ask and its catalogue does not say. « null »: left empty. « @ »: the record of the other table, always. */
    private static final Map<String, String> SAID = Map.ofEntries(
            Map.entry("paper_proof.decompte_id", "null"), Map.entry("paper_proof.attachment_id", "@"), Map.entry("paper_proof.contract_line_id", "@"), Map.entry("company_profile.pay_finance_upto", "1000"), Map.entry("company_profile.pay_owner_above", "10000"), Map.entry("supplier_item_name.name_key", "'|voisin'"), Map.entry("bon_livraison.location_id", "@stock_location"), Map.entry("bon_livraison.status", "'POSTED'"),
            Map.entry("lin_check.said_from", "0"), Map.entry("lin_check.said_to", "10"), Map.entry("lin_check.from_pk", "0"), Map.entry("lin_check.to_pk", "10"), Map.entry("lin_rock_price.contract_id", "null"), Map.entry("lin_rock_price.way", "'SUPPLEMENT'"), Map.entry("lin_rock_price.dig_article_id", "null"), Map.entry("lin_rock_price.market_id", "@mkt_market"), Map.entry("lin_rock_paper.attachment_id", "null"), Map.entry("lin_rock_paper.decompte_id", "@mkt_decompte"), Map.entry("lin_trench_setting.market_id", "@mkt_market"), Map.entry("lin_trench_setting.contract_id", "null"), Map.entry("site_report_setting.columns", "'[{\"key\":\"ARTICLE\"},{\"key\":\"DONE\"}]'"), Map.entry("bordereau_line.quantity", "10"), Map.entry("bordereau_line.unit_price", "5"), Map.entry("mkt_decompte.status", "'ISSUED'"), Map.entry("mkt_decompte.issued_at", "now()"), Map.entry("mkt_decompte.issued_by", "@app_user"), Map.entry("mkt_decompte.net", "10"), Map.entry("mkt_decompte.works_ht", "1"), Map.entry("mkt_decompte.previous_ht", "1"), Map.entry("mkt_decompte.period_ht", "1"), Map.entry("mkt_decompte.vat", "1"), Map.entry("mkt_decompte.rs", "1"), Map.entry("mkt_decompte.retention", "1"), Map.entry("mkt_decompte.advance_repaid", "1"), Map.entry("mkt_decompte.vat_withheld", "1"), 
            Map.entry("support_access.ends_at", "now() + interval '1 hour'"), Map.entry("support_access.code_hash", "md5(random()::text)"),
            Map.entry("known_device.token_hash", "md5(random()::text)"), Map.entry("password_token.token_hash", "md5(random()::text)"), Map.entry("phone_code.code_hash", "md5(random()::text)"), Map.entry("sub_code.code_hash", "md5(random()::text)"), Map.entry("push_device.endpoint", "'https://voisin.invalid/' || md5(random()::text)"), Map.entry("push_device.p256dh", "repeat('a', 87)"), Map.entry("push_device.auth", "repeat('a', 22)"),
            Map.entry("ticket_comment.from_status", "'OPEN'"), Map.entry("ticket_comment.to_status", "'OPEN'"), Map.entry("money_alert_setting.code", "'NEGATIVE'"), Map.entry("money_alert_snooze.code", "'NEGATIVE'"), Map.entry("mkt_service_order.document_id", "@"), Map.entry("mkt_service_order.kind", "'START'"), Map.entry("process_instance.subject_type", "'CASH_MOVEMENT'"), Map.entry("machine_breakdown.document_id", "@"),
            Map.entry("bank_import_profile.col_amount", "1"), Map.entry("bank_statement.file_sha256", "repeat('a', 64)"), Map.entry("cash_batch_line.entry_id", "null"), Map.entry("cash_gap.source", "'TRANSIT'"), Map.entry("cash_gap.movement_id", "@"), Map.entry("cash_gap.count_id", "null"), Map.entry("cash_gap.status", "'OPEN'"), Map.entry("cash_gap.decision", "null"),
            Map.entry("cash_movement.movement_type", "'OUT'"), Map.entry("cash_movement.to_pot_id", "null"), Map.entry("cash_movement.for_party_id", "null"), Map.entry("cash_movement.payment_mode", "null"),
            Map.entry("cash_movement.nature", "null"), Map.entry("cash_movement.status", "'POSTED'"), Map.entry("cash_movement.reverses_id", "null"), Map.entry("cash_movement.money_kind", "'REAL'"),
            Map.entry("cash_pot.type", "'PROJECT'"), Map.entry("cash_pot.bank_name", "'VOISIN'"), Map.entry("cash_pot.current_of", "null"), Map.entry("cash_pot.rib", "null"),
            Map.entry("cost_key.place", "'LOT'"), Map.entry("cost_key.lot", "'VOISIN'"), Map.entry("cost_key.movement_id", "null"), Map.entry("cost_key.bc_id", "null"), Map.entry("doc_number_series.year", "2026"), Map.entry("item_family.prefix", "'VOI'"),
            Map.entry("site_day_worker.mark", "'PRESENT'"), Map.entry("site_day_worker.hours", "8"), Map.entry("crew_week_check.week", "'2026-01-05'"), Map.entry("site_week_task.week", "'2026-01-05'"), Map.entry("site_week_task.days", "1"), Map.entry("lin_seen.from_pk", "0"), Map.entry("lin_seen.to_pk", "10"), Map.entry("lin_ground.from_pk", "0"), Map.entry("lin_ground.to_pk", "10"),
            Map.entry("lin_seen.document_id", "@document"), Map.entry("lin_seen.implied_by", "null"), Map.entry("lin_special.line_id", "@lin_line"), Map.entry("lin_special.piece_id", "null"), Map.entry("plc_problem.piece_id", "null"), Map.entry("lin_special.from_pk", "0"), Map.entry("lin_special.to_pk", "10"), Map.entry("plc_problem.from_pk", "0"), Map.entry("plc_problem.to_pk", "10"), Map.entry("lin_measure.from_pk", "0"), Map.entry("lin_measure.to_pk", "10"),
            Map.entry("item_need.per_unit", "1"), Map.entry("item_need.quantity", "null"), Map.entry("sub_dispute.created_by", "@"), Map.entry("sub_dispute.said_by", "null"), Map.entry("payment_voucher.number", "md5(random()::text)"), Map.entry("payment_voucher.own_number", "null"), Map.entry("sub_contract_text.prices", "'{\"basis\":\"HT\",\"vat\":19,\"lines\":[],\"total\":{\"ht\":0,\"vat\":0,\"ttc\":0}}'"), Map.entry("let_letter.about_kind", "'SUB_CONTRACT'"), Map.entry("let_letter.about_id", "@sub_contract"), Map.entry("machine_paper.movement_id", "null"), Map.entry("mkt_claim.amount", "1"),
            Map.entry("month_compare.kind", "'SITE_OUT'"), Map.entry("month_compare.pot_id", "null"), Map.entry("number_format.pattern", "'BC-{ANNEE}-{NUMERO}'"), Map.entry("party_rib.rib", "repeat('1', 20)"),
            Map.entry("payment_withholding.settled", "2"), Map.entry("site_message.sender_id", "null"), Map.entry("site_message.sender_name", "null"), Map.entry("site_message.given_by", "null"), Map.entry("site_message.given_at", "null"), Map.entry("site_message.given_word", "null"), Map.entry("voice_phone.phone", "'21620000000'"), Map.entry("site_message.status", "'OPEN'"),
            Map.entry("site_test.conform", "true"), Map.entry("stock_location.type", "'SITE'"), Map.entry("stock_location.party_id", "null"), Map.entry("stock_move.move_type", "'IN'"),
            Map.entry("stock_move.from_location_id", "null"), Map.entry("sub_charge.source", "'STOCK'"), Map.entry("sub_charge.movement_id", "null"), Map.entry("sub_charge.unit_price", "1"),
            Map.entry("sub_charge.lent_ref", "null"), Map.entry("site_message_part.sha256", "md5(random()::text) || md5(random()::text)"), Map.entry("site_message_part.content_type", "'audio/ogg'"), Map.entry("site_message_part.content", "'OggS'::bytea"), Map.entry("answer_voice.content", "'OggS'::bytea"), Map.entry("sub_dispute.kind", "'OTHER'"), Map.entry("sub_dispute.attachment_id", "null"), Map.entry("sub_dispute.charge_id", "null"), Map.entry("sub_dispute.movement_id", "null"),
            Map.entry("final_cost_word.month", "date_trunc('month', now())::date"), Map.entry("sub_proposal.kind", "'TEAM'"), Map.entry("sub_proposal.category", "null"), Map.entry("sub_proposal.note", "null"),
            Map.entry("tax_rate_use.contract_id", "null"), Map.entry("ticket.type", "'PROBLEME'"), Map.entry("ticket.status", "'OPEN'"), Map.entry("withholding_certificate.direction", "'RECEIVED'"), Map.entry("withholding_certificate.decompte_id", "@"));

    private record Column(String name, String type, boolean needed, String to) {}

    private final Map<String, List<Column>> tables = new TreeMap<>();
    private final Map<String, String> rules = new HashMap<>();
    private final Map<String, UUID> ids = new LinkedHashMap<>();
    private final Map<String, String> refused = new TreeMap<>();

    private OneOfEach() {}

    /** The id of the record of each table; a table without `id` is not in it. */
    public Map<String, UUID> ids() { return ids; }

    /** The ids of the records that belong to the chantier itself: an answer that holds one of them shows the chantier. */
    public List<String> ofTheChantier(JdbcTemplate jdbc) {
        return jdbc.queryForList("select table_name from information_schema.columns where table_schema = 'public' and column_name = 'project_id'", String.class).stream()
                .filter(ids::containsKey).filter(t -> !t.equals("app_user")).map(t -> ids.get(t).toString()).toList();
    }

    /** The tables that got no record, with the reason of the database. */
    public Map<String, String> refused() { return refused; }

    public static OneOfEach in(JdbcTemplate jdbc, UUID org, UUID project, UUID person) {
        OneOfEach o = new OneOfEach();
        o.read(jdbc);
        o.tables.keySet().forEach(t -> o.ids.put(t, UUID.randomUUID()));
        o.ids.putAll(Map.of("organization", org, "project", project, "app_user", person));
        jdbc.execute((ConnectionCallback<Void>) c -> { o.write(c); return null; });
        o.tables.forEach((t, columns) -> { if (!t.equals("organization") && columns.stream().noneMatch(x -> x.name().equals("id"))) o.ids.remove(t); });
        return o;
    }

    private void read(JdbcTemplate jdbc) {
        jdbc.query("""
                select c.relname, a.attname, format_type(a.atttypid, a.atttypmod), a.attnotnull and not a.atthasdef and a.attidentity = '', a.attgenerated <> '' or a.attidentity <> '',
                       (select r.relname from pg_constraint k join pg_class r on r.oid = k.confrelid where k.conrelid = c.oid and k.contype = 'f' and a.attnum = any(k.conkey)
                         and k.confkey[array_position(k.conkey, a.attnum)] = (select attnum from pg_attribute where attrelid = r.oid and attname = 'id') limit 1)
                  from pg_class c join pg_namespace n on n.oid = c.relnamespace join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
                 where n.nspname = 'public' and c.relkind = 'r' order by c.relname, a.attnum
                """, rs -> { if (!rs.getBoolean(5)) tables.computeIfAbsent(rs.getString(1), x -> new ArrayList<>()).add(new Column(rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(6))); });
        jdbc.query("select c.relname, string_agg(pg_get_constraintdef(k.oid), ' ; ' order by k.conname) from pg_constraint k join pg_class c on c.oid = k.conrelid where k.contype = 'c' group by 1",
                rs -> { rules.put(rs.getString(1), rs.getString(2)); });
        tables.keySet().removeAll(ofHydra(jdbc));
    }

    /**
     * T421: the tables that HYDRA fills itself and every company reads (rights, parts of the company...): no company in them, and no link to a table that has one.
     * A record here would stay for the tests that come after, which count them.
     */
    public static Set<String> ofHydra(JdbcTemplate jdbc) {
        return new TreeSet<>(jdbc.queryForList("""
                with recursive own(t) as (
                    select c.oid from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and c.relkind = 'r'
                       and (c.relname = 'organization' or exists (select 1 from pg_attribute a where a.attrelid = c.oid and a.attname = 'org_id' and not a.attisdropped))
                    union select k.conrelid from pg_constraint k join own on own.t = k.confrelid where k.contype = 'f')
                select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace where n.nspname = 'public' and c.relkind = 'r' and c.oid not in (select t from own)
                """, String.class));
    }

    private void write(Connection c) throws SQLException {
        try (Statement s = c.createStatement()) {
            s.execute("set session_replication_role = replica");
            try {
                for (String t : tables.keySet()) if (!LEFT.contains(t)) refused.computeIfAbsent(t, x -> record(s, x));
            } finally {
                s.execute("set session_replication_role = origin");
            }
        }
    }

    /** From the fullest record to the smallest: a rule of the table often refuses two links together. Null when one was written. */
    private String record(Statement s, String table) {
        String last = null;
        for (int fill : new int[] {3, 1, 2, 0}) {
            List<String> names = new ArrayList<>(), values = new ArrayList<>();
            for (Column c : tables.get(table)) {
                String said = SAID.get(table + "." + c.name());
                if ("null".equals(said)) continue;
                if (said != null && said.startsWith("@")) said = quoted(ids.get(said.length() > 1 ? said.substring(1) : c.to()));
                if (said != null) { names.add('"' + c.name() + '"'); values.add(said); continue; }
                boolean link = c.to() != null, own = Set.of("id", "org_id", "project_id").contains(c.name());
                if (!c.needed() && !own && !(link && (fill & 1) == 1) && !(!link && c.type().equals("text") && (fill & 2) == 2)) continue;
                names.add('"' + c.name() + '"');
                values.add(value(table, c));
            }
            try {
                s.execute("insert into \"" + table + "\" (" + String.join(", ", names) + ") values (" + String.join(", ", values) + ")");
                return null;
            } catch (SQLException e) {
                last = e.getMessage().lines().findFirst().orElse("");
            }
        }
        return last;
    }

    private String value(String table, Column c) {
        if (c.name().equals("id") && c.type().equals("uuid")) return quoted(ids.get(table));
        if (c.name().equals("org_id")) return quoted(ids.get("organization"));
        if (c.to() != null) return quoted(ids.get(c.to()));
        if (c.name().equals("project_id")) return quoted(ids.get("project"));
        Matcher one = Pattern.compile("\\(?\\b" + c.name() + "\\b\\)?(?:::text)? = (?:ANY \\(\\(?ARRAY\\[)?'([^']+)'").matcher(rules.getOrDefault(table, ""));
        String type = c.type();
        if (type.startsWith("text") || type.startsWith("character")) {
            if (type.endsWith("[]")) return "array['" + MARK + "']";
            return one.find() ? "'" + one.group(1) + "'" : "'" + MARK + "'";
        }
        if (type.equals("uuid")) return c.name().endsWith("_by") ? quoted(ids.get("app_user")) : quoted(UUID.randomUUID());
        if (type.equals("uuid[]")) return "array[]::uuid[]";
        if (type.endsWith("[]")) return "array[1]::" + type;
        if (type.equals("boolean")) return "false";
        if (type.equals("date")) return c.name().equals("month") ? "date_trunc('month', current_date)::date" : "current_date";
        if (type.startsWith("timestamp")) return "now()";
        if (type.startsWith("json")) return "'{}'";
        if (type.equals("bytea")) return "'\\x00'";
        return "1";
    }

    private static String quoted(UUID id) { return "'" + id + "'"; }

    /** One line per table: the figure print of everything this company has. Compared before and after. */
    public static Map<String, String> print(JdbcTemplate jdbc, String column, UUID owner) {
        Map<String, String> out = new TreeMap<>();
        List<String> names = jdbc.queryForList("""
                select k.table_name from information_schema.columns k join information_schema.tables t on t.table_name = k.table_name and t.table_schema = 'public' and t.table_type = 'BASE TABLE'
                 where k.table_schema = 'public' and k.column_name = ? and k.table_name not in ('event_log', 'change_log')
                """, String.class, column);
        for (String t : names) {
            try {
                out.put(t, jdbc.queryForObject("select count(*) || ' ' || coalesce(md5(string_agg(x::text, '|' order by x::text)), '') from \"" + t + "\" x where " + column + " = ?", String.class, owner));
            } catch (DataAccessException e) {
                out.put(t, "unreadable");
            }
        }
        return out;
    }
}
