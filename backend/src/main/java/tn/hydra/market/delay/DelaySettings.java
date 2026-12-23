package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T94 (DA10): the rules a company changes itself: how many days before an alert, warn or block, the usual penalty, the causes of a stop. */
@Service
public class DelaySettings {

    /** penaltyRate: per thousand and per day. proofMode: WARN or BLOCK. The last four are only the first values of a new contract card. */
    public record Settings(int requestDays, int answerDays, int reserveDays, int warnDays, int urgentDays, String proofMode, BigDecimal penaltyRate, BigDecimal penaltyCap, String startRule, int version) {}

    /** claimable: more days can be asked. weather: the proof needs a figure. byClient: an indemnity can also be asked. */
    public record Cause(UUID id, String label, boolean claimable, boolean weather, boolean byClient, boolean active) {}

    public record CauseRequest(String label, boolean claimable, boolean weather, boolean byClient, boolean active) {}

    private static final Settings FIRST = new Settings(15, 10, 15, 30, 15, "WARN", new BigDecimal("1.000"), new BigDecimal("5.00"), "DAY_AFTER", 0);

    private static final List<CauseRequest> CAUSES = List.of(
            new CauseRequest("Pluie", true, true, false, true), new CauseRequest("Vent fort", true, true, false, true),
            new CauseRequest("Ordre du client", true, false, true, true), new CauseRequest("Terrain ou autorisation non libéré", true, false, true, true),
            new CauseRequest("Plan ou décision du client attendu", true, false, true, true), new CauseRequest("Conduite ou câble non prévu", true, false, true, true),
            new CauseRequest("Force majeure", true, false, false, true), new CauseRequest("Panne, matériel ou personnel de l'entreprise", false, false, false, true));

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public DelaySettings(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public Settings of(UUID org) {
        return jdbc.query("""
                select request_days, answer_days, reserve_days, warn_days, urgent_days, proof_mode, penalty_rate, penalty_cap, start_rule, version from mkt_delay_setting where org_id = ?
                """, (rs, n) -> new Settings(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9),
                rs.getInt(10)), org).stream().findFirst().orElse(FIRST);
    }

    @Transactional
    public void change(AppUser me, Settings s) {
        for (int d : new int[] {s.requestDays(), s.answerDays(), s.reserveDays(), s.warnDays(), s.urgentDays()}) {
            if (d < 0 || d > 365) throw new BadRequestException("DELAY_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
        }
        if (s.urgentDays() > s.warnDays()) throw new BadRequestException("DELAY_ALERTS", "L'alerte urgente vient après la première : son nombre de jours est plus petit.");
        if (!List.of("WARN", "BLOCK").contains(String.valueOf(s.proofMode()))) throw new BadRequestException("DELAY_PROOF_MODE", "Choisissez : avertir ou bloquer.");
        rates(s.penaltyRate(), s.penaltyCap(), s.startRule());
        jdbc.update("insert into mkt_delay_setting (org_id) values (?) on conflict (org_id) do nothing", me.getOrgId());
        int done = jdbc.update("""
                update mkt_delay_setting set request_days = ?, answer_days = ?, reserve_days = ?, warn_days = ?, urgent_days = ?, proof_mode = ?, penalty_rate = ?, penalty_cap = ?, start_rule = ?,
                       version = version + 1, updated_by = ?, updated_at = now() where org_id = ? and version = ?
                """, s.requestDays(), s.answerDays(), s.reserveDays(), s.warnDays(), s.urgentDays(), s.proofMode(), s.penaltyRate(), s.penaltyCap(), s.startRule(), me.getId(), me.getOrgId(), s.version());
        if (done == 0) throw new BusinessRuleException("DELAY_SETTINGS_CHANGED", "Une autre personne vient de changer ces règles. Rechargez la page, puis recommencez.");
        audit.log("DELAY_SETTINGS_CHANGED", "mkt_delay_setting", me.getOrgId(), "{}");
    }

    /** The same bounds for a contract card. */
    static void rates(BigDecimal rate, BigDecimal cap, String startRule) {
        if (rate == null || rate.signum() < 0 || rate.compareTo(new BigDecimal("100")) > 0 || rate.stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("DELAY_PENALTY_RATE", "La pénalité par jour est entre 0 et 100 pour mille.");
        }
        if (cap == null || cap.signum() < 0 || cap.compareTo(new BigDecimal("100")) > 0 || cap.stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("DELAY_PENALTY_CAP", "Le plafond des pénalités est un pourcentage entre 0 et 100.");
        }
        if (!List.of("SAME_DAY", "DAY_AFTER").contains(String.valueOf(startRule))) throw new BadRequestException("DELAY_START_RULE", "Choisissez quand le délai commence.");
    }

    /** The list of the company. The first reading writes the usual causes, once. */
    @Transactional
    public List<Cause> causes(UUID org) {
        List<Cause> found = read(org);
        if (!found.isEmpty()) return found;
        for (int i = 0; i < CAUSES.size(); i++) {
            CauseRequest c = CAUSES.get(i);
            jdbc.update("insert into mkt_stop_cause (org_id, label, claimable, weather, by_client, sort_order) values (?, ?, ?, ?, ?, ?) on conflict do nothing",
                    org, c.label(), c.claimable(), c.weather(), c.byClient(), i + 1);
        }
        return read(org);
    }

    private List<Cause> read(UUID org) {
        return jdbc.query("select id, label, claimable, weather, by_client, active from mkt_stop_cause where org_id = ? order by sort_order, label",
                (rs, n) -> new Cause(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6)), org);
    }

    /** id null: a new cause. A cause is never deleted: it is no longer proposed, and the old stops keep it. */
    @Transactional
    public UUID saveCause(AppUser me, UUID id, CauseRequest r) {
        String label = r.label() == null ? "" : r.label().trim().replaceAll("\\s+", " ");
        if (label.length() < 2 || label.length() > 80) throw new BadRequestException("STOP_CAUSE_LABEL", "Le nom de la cause a de 2 à 80 caractères.");
        if (r.weather() && !r.claimable()) throw new BadRequestException("STOP_CAUSE_WEATHER", "Une cause météo donne droit à des jours : cochez les deux.");
        if (!jdbc.queryForList("select 1 from mkt_stop_cause where org_id = ? and lower(trim(label)) = lower(?) and id is distinct from ?", me.getOrgId(), label, id).isEmpty()) {
            throw new BusinessRuleException("STOP_CAUSE_EXISTS", "Cette cause existe déjà.");
        }
        UUID saved = id;
        if (id == null) {
            saved = jdbc.queryForObject("""
                    insert into mkt_stop_cause (org_id, label, claimable, weather, by_client, active, sort_order, created_by)
                    values (?, ?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 1 from mkt_stop_cause where org_id = ?), ?) returning id
                    """, UUID.class, me.getOrgId(), label, r.claimable(), r.weather(), r.byClient(), r.active(), me.getOrgId(), me.getId());
        } else if (jdbc.update("update mkt_stop_cause set label = ?, claimable = ?, weather = ?, by_client = ?, active = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                label, r.claimable(), r.weather(), r.byClient(), r.active(), me.getId(), id, me.getOrgId()) == 0) {
            throw new ResourceNotFoundException("STOP_CAUSE_NOT_FOUND", "Cause introuvable.");
        }
        audit.log("STOP_CAUSE_SAVED", "mkt_stop_cause", saved, "{}");
        return saved;
    }
}
