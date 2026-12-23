package tn.hydra.field;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T116 (FJ15): the conditions of a day, said with the words of the company. They explain later why one metre cost more than another. */
@Service
public class SiteConditionService {

    static final List<String> FAMILIES = List.of("GROUND", "WATER", "DEPTH", "ACCESS", "WEATHER");

    /** The usual words, written once for a company that has none. It changes them as it wants. */
    private static final List<NewCondition> USUAL = List.of(
            new NewCondition("GROUND", "Terre"), new NewCondition("GROUND", "Sable"), new NewCondition("GROUND", "Argile"), new NewCondition("GROUND", "Roche"),
            new NewCondition("WATER", "Fouille sèche"), new NewCondition("WATER", "Eau dans la fouille"),
            new NewCondition("DEPTH", "Moins de 1,5 m"), new NewCondition("DEPTH", "De 1,5 à 3 m"), new NewCondition("DEPTH", "Plus de 3 m"),
            new NewCondition("ACCESS", "Accès libre"), new NewCondition("ACCESS", "Route ouverte aux voitures"), new NewCondition("ACCESS", "Passage étroit"),
            new NewCondition("WEATHER", "Pluie"), new NewCondition("WEATHER", "Forte chaleur"), new NewCondition("WEATHER", "Vent fort"));

    public record Condition(UUID id, String family, String label) {}

    public record NewCondition(String family, String label) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public SiteConditionService(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public List<Condition> offered(UUID org) {
        if (jdbc.queryForList("select 1 from site_condition where org_id = ? limit 1", org).isEmpty()) {
            for (int i = 0; i < USUAL.size(); i++) {
                jdbc.update("insert into site_condition (org_id, family, label, sort_order) values (?, ?, ?, ?) on conflict do nothing", org, USUAL.get(i).family(), USUAL.get(i).label(), i + 1);
            }
        }
        return jdbc.query("select id, family, label from site_condition where org_id = ? and archived_at is null order by array_position(?::text[], family), sort_order, label",
                (rs, i) -> new Condition(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org, FAMILIES.toArray(String[]::new));
    }

    @Transactional
    public Condition add(AppUser me, NewCondition c) {
        String label = c == null ? null : SiteEntryService.blank(c.label());
        if (c == null || !FAMILIES.contains(String.valueOf(c.family()))) throw new BadRequestException("CONDITION_FAMILY", "Choisissez : sol, eau, profondeur, accès ou météo.");
        if (label == null || label.length() < 2 || label.length() > 40) throw new BadRequestException("CONDITION_LABEL", "Le mot a 2 à 40 lettres.");
        try {
            UUID id = jdbc.queryForObject("""
                    insert into site_condition (org_id, family, label, sort_order, created_by)
                    values (?, ?, ?, (select coalesce(max(sort_order), 0) + 1 from site_condition where org_id = ?), ?) returning id
                    """, UUID.class, me.getOrgId(), c.family(), label, me.getOrgId(), me.getId());
            audit.log("SITE_CONDITION_ADDED", "site_condition", id, "{}");
            return new Condition(id, c.family(), label);
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("CONDITION_EXISTS", "Ce mot existe déjà dans la liste.");
        }
    }

    /** No longer proposed; the sheets that name it keep it. */
    @Transactional
    public void archive(AppUser me, UUID id) {
        int done = jdbc.update("update site_condition set archived_at = now(), updated_by = ?, updated_at = now() where id = ? and org_id = ? and archived_at is null", me.getId(), id, me.getOrgId());
        if (done == 0) throw new ResourceNotFoundException("CONDITION_NOT_FOUND", "Condition introuvable.");
        audit.log("SITE_CONDITION_ARCHIVED", "site_condition", id, "{}");
    }

    List<Condition> of(UUID org, UUID day) {
        return jdbc.query("""
                select c.id, c.family, c.label from site_day_condition x join site_condition c on c.id = x.condition_id
                 where x.org_id = ? and x.day_id = ? order by array_position(?::text[], c.family), c.sort_order, c.label
                """, (rs, i) -> new Condition(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org, day, FAMILIES.toArray(String[]::new));
    }

    /** null: the sender does not know the conditions (a sheet kept on a phone before this step), what is written stays. */
    void write(AppUser me, UUID day, List<UUID> chosen) {
        if (chosen == null) return;
        Set<UUID> ids = new HashSet<>(chosen);
        jdbc.update("delete from site_day_condition where org_id = ? and day_id = ? and condition_id <> all (?)", me.getOrgId(), day, ids.toArray(UUID[]::new));
        if (ids.isEmpty()) return;
        jdbc.update("""
                insert into site_day_condition (day_id, condition_id, org_id) select ?, c.id, c.org_id from site_condition c where c.org_id = ? and c.id = any (?) on conflict do nothing
                """, day, me.getOrgId(), ids.toArray(UUID[]::new));
        int written = jdbc.queryForObject("select count(*) from site_day_condition where org_id = ? and day_id = ?", Integer.class, me.getOrgId(), day);
        if (written != ids.size()) throw new BadRequestException("CONDITION_UNKNOWN", "Une condition choisie n'existe plus. Rouvrez la fiche, puis recommencez.");
    }
}
