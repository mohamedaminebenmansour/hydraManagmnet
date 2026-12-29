package tn.hydra.dossier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.dossier.MonthToSee.Line;
import tn.hydra.process.template.TemplateSentence;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Date;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * T350 (docs/modules/cash/dossier.md DO8): every change of a circuit in a month, for « À regarder ce mois ». One line per circuit and per save: a save that
 * writes the steps again says only what is really different. Reads the history of the company.
 */
@Component
class CircuitChanges {

    private record Row(LocalDateTime at, String table, String row, String op, Map<String, Object> before, Map<String, Object> after, String who, String circuit, String name, String site) {}

    /** What one row was before the save and what it is after; null: it did not exist, or no longer does. */
    private static final class Change {
        final String table;
        Map<String, Object> before, after;
        String site;

        Change(String table) { this.table = table; }
    }

    private static final Map<String, String> SUBJECTS = Map.of("CASH_PAYMENT", "paiements", "CASH_MOVEMENT", "paiements", "PURCHASE_ORDER", "commandes", "SITE_REQUEST", "demandes du chantier", "TICKET", "signalements");
    private static final Map<String, String> WAYS = Map.of("AUTOMATIC", "automatique", "HYBRID", "mixte", "MANUAL", "toujours une personne");

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TemplateSentence sentence;

    CircuitChanges(JdbcTemplate jdbc, ObjectMapper json, TemplateSentence sentence) {
        this.jdbc = jdbc;
        this.json = json;
        this.sentence = sentence;
    }

    List<Line> of(UUID org, Date from, Date to, Map<String, String> roles) {
        List<Row> rows = jdbc.query("""
                with l as (
                  select c.id, c.occurred_at, c.table_name, c.row_id, c.op, c.before, c.after, c.user_id,
                         case c.table_name when 'process_template' then c.row_id
                              when 'project_process_template' then coalesce(c.after ->> 'template_id', c.before ->> 'template_id', (select x.template_id::text from project_process_template x where x.id::text = c.row_id))
                              else coalesce(c.after ->> 'template_id', c.before ->> 'template_id', (select s.template_id::text from process_template_step s where s.id::text = c.row_id),
                                   (select coalesce(o.after, o.before) ->> 'template_id' from change_log o where o.org_id = c.org_id and o.table_name = c.table_name and o.row_id = c.row_id and o.op <> 'UPDATE' limit 1)) end as circuit
                    from change_log c
                   where c.org_id = ? and c.table_name in ('process_template', 'process_template_step', 'project_process_template')
                     and c.occurred_at >= ?::timestamp at time zone 'Africa/Tunis' and c.occurred_at < ?::timestamp at time zone 'Africa/Tunis')
                select l.occurred_at at time zone 'Africa/Tunis', l.table_name, l.row_id, l.op, l.before::text, l.after::text, coalesce(u.full_name, u.email), l.circuit,
                       coalesce(t.name, (select coalesce(o.before, o.after) ->> 'name' from change_log o where o.org_id = ? and o.table_name = 'process_template' and o.row_id = l.circuit and o.op <> 'UPDATE' order by o.id desc limit 1)),
                       (select p.name from project p where p.id::text = coalesce(l.after ->> 'project_id', l.before ->> 'project_id', (select x.project_id::text from project_process_template x where x.id::text = l.row_id)) and l.table_name = 'project_process_template')
                  from l join app_user u on u.id = l.user_id left join process_template t on t.id::text = l.circuit
                 order by l.id
                """, (rs, i) -> new Row(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2), rs.getString(3), rs.getString(4), map(rs.getString(5)), map(rs.getString(6)),
                rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10)), org, from, to, org);

        record Save(LocalDateTime at, String circuit) {}
        Map<Save, List<Row>> saves = new LinkedHashMap<>();
        rows.forEach(r -> saves.computeIfAbsent(new Save(r.at(), r.circuit()), k -> new ArrayList<>()).add(r));
        List<Line> out = new ArrayList<>();
        saves.forEach((save, all) -> {
            List<String> said = said(org, all, roles);
            Row any = all.getFirst();
            if (!said.isEmpty()) out.add(new Line("LIMIT", save.at(), "Circuit « " + Objects.requireNonNullElse(any.name(), "supprimé") + " »", String.join(". ", said), any.who(), null, null, null, null));
        });
        return out;
    }

    private List<String> said(UUID org, List<Row> rows, Map<String, String> roles) {
        Map<String, Change> changes = new LinkedHashMap<>();
        for (Row r : rows) {
            // A step written again keeps its key: it is the same step for the person who reads.
            Object key = r.before() != null && r.before().get("step_key") != null ? r.before().get("step_key") : r.after() == null ? null : r.after().get("step_key");
            String id = r.table() + ' ' + ("process_template_step".equals(r.table()) && !"UPDATE".equals(r.op()) && key != null ? key : r.row());
            Change c = changes.computeIfAbsent(id, k -> new Change(r.table()));
            if (r.site() != null) c.site = r.site();
            if ("UPDATE".equals(r.op())) {
                c.before = c.before == null ? new HashMap<>() : c.before;
                r.before().forEach(c.before::putIfAbsent);
                c.after = c.after == null ? new HashMap<>() : c.after;
                c.after.putAll(r.after());
            } else {
                if ("DELETE".equals(r.op()) && c.before == null) c.before = r.before();
                c.after = r.after();
            }
        }
        List<String> out = new ArrayList<>();
        for (Change c : changes.values()) {
            switch (c.table) {
                case "process_template" -> template(org, c, out);
                case "project_process_template" -> {
                    Object was = c.before == null ? null : c.before.get("enabled"), is = c.after == null ? null : c.after.get("enabled");
                    if (!Objects.equals(was, is)) out.add((Boolean.FALSE.equals(is) ? "Arrêté" : "En service") + " sur le chantier « " + c.site + " »");
                }
                default -> step(c, roles, out);
            }
        }
        return out;
    }

    private void template(UUID org, Change c, List<String> out) {
        if (c.before == null) out.add("Nouveau circuit");
        if (c.after == null) { out.add("Circuit supprimé"); return; }
        Function<Object, String> none = v -> v == null ? "aucun" : v.toString();
        field(c, "name", "Nom", none, out);
        field(c, "active", null, v -> Boolean.TRUE.equals(v) ? "Remis en service" : "Arrêté", out);
        field(c, "subject_type", "Pour", v -> SUBJECTS.getOrDefault(String.valueOf(v), "tout"), out);
        field(c, "conditions", "S'applique", v -> conditions(org, v), out);
        field(c, "way", "Façon de décider", v -> WAYS.getOrDefault(String.valueOf(v), "étape par étape"), out);
        field(c, "priority", "Priorité", none, out);
    }

    private static void step(Change c, Map<String, String> roles, List<String> out) {
        BiFunction<Map<String, Object>, String, String> role = (m, k) -> "OWNER".equals(m.get(k)) ? "Gérant" : roles.getOrDefault(String.valueOf(m.get(k)), String.valueOf(m.get(k)));
        if (c.before == null || c.after == null) {
            Map<String, Object> s = c.before == null ? c.after : c.before;
            if (s != null && s.get("name") != null) {
                out.add((c.before == null ? "Étape ajoutée : " : "Étape enlevée : ") + s.get("name") + " (" + role.apply(s, "assignee_role") + (s.get("decide_upto") == null ? "" : ", jusqu'à " + amount(s.get("decide_upto"))) + ")");
            }
            return;
        }
        field(c, "name", "Étape", v -> "« " + v + " »", out);
        field(c, "assignee_role", "Qui décide", v -> role.apply(java.util.Collections.singletonMap("r", v), "r"), out);
        field(c, "decide_upto", "Décide jusqu'à", v -> v == null ? "sans limite" : amount(v), out);
        field(c, "approval_mode", "Combien de personnes", v -> "ALL".equals(v) ? "toutes" : "une", out);
        field(c, "requires_attachment", "Papier demandé", v -> Boolean.TRUE.equals(v) ? "oui" : "non", out);
        field(c, "due_days", "Délai", v -> v == null ? "aucun" : v + " jours", out);
        field(c, "step_order", "Ordre des étapes", String::valueOf, out);
    }

    /** label null: the new value says it all. A line that was just created has no « before ». */
    private static void field(Change c, String key, String label, Function<Object, String> words, List<String> out) {
        if (!c.after.containsKey(key) || c.before == null) return;
        Object was = c.before.get(key), is = c.after.get(key);
        if (Objects.equals(plain(was), plain(is))) return;
        out.add(label == null ? words.apply(is) : label + " : " + words.apply(was) + " → " + words.apply(is));
    }

    private static Object plain(Object v) { return v instanceof Number n ? new BigDecimal(n.toString()).stripTrailingZeros() : v; }

    private String conditions(UUID org, Object v) {
        String words = v instanceof Map<?, ?> m ? sentence.conditionClause(json.convertValue(m, new TypeReference<>() {}), org) : "";
        return words.isBlank() ? "toujours" : words;
    }

    private static String amount(Object v) {
        NumberFormat f = NumberFormat.getInstance(Locale.FRANCE);
        f.setMaximumFractionDigits(3);
        return f.format(new BigDecimal(v.toString())) + " TND";
    }

    private Map<String, Object> map(String s) { return s == null ? null : json.readValue(s, new TypeReference<>() {}); }
}
