package tn.hydra.stock.catalogue;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.stock.catalogue.Family.Choice;
import tn.hydra.stock.catalogue.Family.Kind;
import tn.hydra.stock.catalogue.Family.Trait;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Reads the families of a company; writes the ones of the first day the first time somebody opens them, like guard/CompanyLists. */
@Component
public class Families {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public Families(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** One change of the catalogue of a company at a time: two people never get the same code, and no article is written with settings that are changing. */
    void lock(UUID org) { jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "item_catalogue:" + org); }

    /** Every family, the stopped ones too, in the order of the company. */
    @Transactional
    public List<Family> open(UUID org) {
        if (!started(org)) {
            lock(org);
            if (!started(org)) for (Family f : FirstFamilies.all()) insert(org, null, f);
        }
        Map<UUID, List<Trait>> traits = new HashMap<>();
        jdbc.query("select * from item_trait where org_id = ? order by sort_order, created_at, id", rs -> {
            traits.computeIfAbsent(rs.getObject("family_id", UUID.class), x -> new ArrayList<>()).add(new Trait(rs.getObject("id", UUID.class), rs.getString("label"), Kind.valueOf(rs.getString("kind")),
                    rs.getString("before_text"), rs.getString("after_text"), json.readValue(rs.getString("choices"), new TypeReference<List<Choice>>() {}), rs.getBoolean("required"),
                    rs.getBoolean("identity"), rs.getBoolean("main_size"), rs.getBoolean("in_name"), rs.getTimestamp("stopped_at") != null));
        }, org);
        return jdbc.query("select id, prefix, name, unit, named, sort_order, stopped_at is not null, version, to_count, tolerance_pct, fuel from item_family where org_id = ? order by sort_order, name", (rs, n) -> new Family(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), rs.getInt(6), rs.getBoolean(7), rs.getInt(8),
                traits.getOrDefault(rs.getObject(1, UUID.class), List.of()), rs.getBoolean(9), rs.getBigDecimal(10), rs.getBoolean(11)), org);
    }

    UUID insert(UUID org, UUID by, Family f) {
        UUID id = jdbc.queryForObject("insert into item_family (org_id, prefix, name, unit, named, sort_order, created_by, to_count, tolerance_pct, fuel) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id", UUID.class,
                org, f.prefix(), f.name(), f.unit(), f.named(), f.order(), by, f.toCount(), f.tolerance(), f.fuel());
        int order = 10;
        for (Trait t : f.traits()) {
            insert(org, by, id, t, order);
            order += 10;
        }
        return id;
    }

    void insert(UUID org, UUID by, UUID family, Trait t, int order) {
        jdbc.update("""
                insert into item_trait (org_id, family_id, label, kind, before_text, after_text, choices, required, identity, main_size, in_name, sort_order, created_by)
                values (?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?)
                """, org, family, t.label(), t.kind().name(), t.before(), t.after(), json.writeValueAsString(t.choices()), t.required(), t.identity(), t.mainSize(), t.inName(), order, by);
    }

    String choices(Trait t) { return json.writeValueAsString(t.choices()); }

    Map<UUID, String> values(String traits) { return json.readValue(traits, new TypeReference<Map<UUID, String>>() {}); }

    String text(Map<UUID, String> values) { return json.writeValueAsString(values); }

    private boolean started(UUID org) { return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from item_family where org_id = ?)", Boolean.class, org)); }
}
