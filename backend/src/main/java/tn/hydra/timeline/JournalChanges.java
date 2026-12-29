package tn.hydra.timeline;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUserRepository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T345 (HI9, docs/modules/platform/historique.md): what changed, in words, behind the lines of the journal. The act and its changes are written in the
 * same save, so they have the same hour. The words, the rights and the hidden columns are those of « Historique », and so is the right to open the record.
 */
@Service
public class JournalChanges {

    /** One line of the journal. */
    public record Act(long id, Instant at, String table, UUID record) { }

    /** closed: something changed, and this person may not open the record. */
    public record Seen(List<String> changes, boolean closed) { }

    private static final Seen CLOSED = new Seen(List.of(), true);
    private static final int ITEMS = 10;
    /** How many different records one answer asks about: an Excel of a year must end. Past it, a line says that it is closed. */
    private static final int GATES = 2_000;

    private static final String ROWS = """
            select l.id, l.occurred_at, l.table_name, l.row_id, l.parent_id, l.op, k.key, l.before ->> k.key as before_value, l.after ->> k.key as after_value
              from change_log l
              left join lateral jsonb_object_keys(coalesce(l.before, '{}'::jsonb) || coalesce(l.after, '{}'::jsonb)) as k(key) on true
             where l.org_id = :org and l.occurred_at in (:moments) and (l.row_id in (:records) or l.parent_id in (:records) or l.table_name in (:company))
             order by l.id, k.key
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final AppUserRepository users;
    private final HistoryWords words;
    private final RecordNames names;
    private final RecordGate gate;
    private final ChangeHistoryService history;

    JournalChanges(JdbcTemplate jdbc, AppUserRepository users, HistoryWords words, RecordNames names, RecordGate gate, ChangeHistoryService history) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
        this.users = users;
        this.words = words;
        this.names = names;
        this.gate = gate;
        this.history = history;
    }

    /** By id of the line. A line that is not in the answer has nothing recorded. No transaction here: a refusal of one record must not spoil the others. */
    public Map<Long, Seen> of(Authentication auth, List<Act> acts) {
        Map<Long, Seen> out = new HashMap<>();
        var me = auth == null || acts.isEmpty() ? null : users.findByEmail(auth.getName()).orElse(null);
        if (me == null) return out;
        RecordReader reader = RecordReader.of(me.getOrgId(), auth);
        Map<String, String> found = new HashMap<>();
        Map<String, Boolean> open = new HashMap<>();
        var writer = new ValueWriter((table, ref) -> found.computeIfAbsent(table + ":" + ref, k -> names.name(reader.org(), table, ref)), reader);
        for (int from = 0; from < acts.size(); from += 500) {
            List<Act> some = acts.subList(from, Math.min(acts.size(), from + 500));
            Map<Instant, Map<Long, List<Map<String, Object>>>> saves = read(reader, some);
            for (Act a : some) {
                List<List<Map<String, Object>>> rows = saves.getOrDefault(a.at(), Map.of()).values().stream().filter(r -> about(a, r.getFirst())).toList();
                if (rows.isEmpty()) continue;
                boolean allowed = open.size() >= GATES && !open.containsKey(key(a)) ? false : open.computeIfAbsent(key(a), k -> opens(auth, Boolean.TRUE.equals(me.getIsOwner()), a));
                out.put(a.id(), allowed ? new Seen(lines(a, rows, reader, writer), false) : CLOSED);
            }
        }
        return out;
    }

    private Map<Instant, Map<Long, List<Map<String, Object>>>> read(RecordReader reader, List<Act> acts) {
        var args = new MapSqlParameterSource("org", reader.org()).addValue("moments", acts.stream().map(a -> Timestamp.from(a.at())).distinct().toList())
                .addValue("records", acts.stream().map(a -> String.valueOf(a.record())).distinct().toList()).addValue("company", RecordKind.COMPANY.tables());
        Map<Instant, Map<Long, List<Map<String, Object>>>> saves = new HashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(ROWS, args)) {
            if (!words.knows((String) r.get("table_name"))) continue;
            saves.computeIfAbsent(((Timestamp) r.get("occurred_at")).toInstant(), k -> new LinkedHashMap<>()).computeIfAbsent((Long) r.get("id"), k -> new ArrayList<>()).add(r);
        }
        return saves;
    }

    /** A row of the record, of its lines, or, for an act on the company, a row of its settings. */
    private static boolean about(Act a, Map<String, Object> row) {
        String record = String.valueOf(a.record());
        return record.equals(row.get("row_id")) || record.equals(row.get("parent_id")) || company(a) && RecordKind.COMPANY.tables().contains((String) row.get("table_name"));
    }

    private static boolean company(Act a) { return "organization".equals(a.table()) || a.table() != null && RecordKind.COMPANY.tables().contains(a.table()) && !"site_resource".equals(a.table()); }

    private static String key(Act a) { return company(a) ? "company" : a.table() + ":" + a.record(); }

    /** The same answer as the page of the record. A record that has no « Historique » is for the gérant only. */
    private boolean opens(Authentication auth, boolean owner, Act a) {
        RecordKind kind = company(a) ? RecordKind.COMPANY : Arrays.stream(RecordKind.values()).filter(k -> k.table().equals(a.table())).findFirst().orElse(null);
        if (kind == null) return owner;
        if (!gate.mayOpen(auth, kind)) return false;
        try {
            gate.open(auth, kind, a.record());
            return true;
        } catch (ResourceNotFoundException gone) {
            return owner && !exists(a);        // deleted since: only the gérant still reads what it was
        } catch (AccessDeniedException refused) {
            return false;
        }
    }

    private boolean exists(Act a) {
        return !jdbc.queryForList("select 1 from " + a.table() + " where id::text = :id", new MapSqlParameterSource("id", String.valueOf(a.record())), Integer.class).isEmpty();
    }

    private List<String> lines(Act a, List<List<Map<String, Object>>> rows, RecordReader reader, ValueWriter writer) {
        List<String> out = new ArrayList<>();
        int shown = 0;
        for (List<Map<String, Object>> r : rows) {
            ChangeHistoryService.Item i = history.item(r, reader, writer);
            if (i == null || shown++ >= ITEMS) continue;
            boolean itself = String.valueOf(a.record()).equals(r.getFirst().get("row_id")), changed = "Modification".equals(i.action());
            String about = itself ? "" : i.target() + ", ";
            if (changed) i.changes().forEach(c -> out.add(about + c.field() + " : " + said(c.before()) + " → " + said(c.after())));
            else if (!itself) out.add(i.target() + " : " + ("Suppression".equals(i.action()) ? "retiré" : "ajouté"));
            else i.changes().stream().limit(6).forEach(c -> out.add(c.field() + " : " + (c.after() == null ? c.before() : c.after())));
        }
        if (shown > ITEMS) out.add("et " + (shown - ITEMS) + " autres lignes");
        return out;
    }

    private static String said(String value) { return value == null ? "vide" : value; }
}
