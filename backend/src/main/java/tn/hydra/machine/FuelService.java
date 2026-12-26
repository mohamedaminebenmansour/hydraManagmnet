package tn.hydra.machine;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/** T41 (GL6, GL7): what a machine burns in one hour, and the answer of a person for the litres to explain. */
@Service
public class FuelService {

    /** id: made by the screen, sent ten times = one answer. machineId null: the litres of the store. after: the answer already on the page, null when there was none. litres: the gap the person saw. */
    public record Word(UUID id, UUID projectId, UUID machineId, LocalDate month, BigDecimal litres, UUID after, String reason) {}

    /** null = no more figure: its other months are used again. */
    public record Burns(BigDecimal litresPerHour) {}

    private static final BigDecimal MOST = new BigDecimal("500");

    private final JdbcTemplate jdbc;
    private final FuelQuery query;
    private final EventLogService audit;

    public FuelService(JdbcTemplate jdbc, FuelQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public void burns(AppUser me, UUID machine, Burns b) {
        BigDecimal litres = b == null ? null : b.litresPerHour();
        if (litres != null && (litres.signum() <= 0 || litres.compareTo(MOST) > 0 || litres.stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("MACHINE_BURNS", "Écrivez un nombre de litres par heure plus grand que 0, et 500 au plus. Exemple : 12,5.");
        }
        // The figure is for the whole company: the right on one chantier is enough, as for the cost of an hour.
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.org_id = ? and hydra_sees_project(p.id, ?, 'MACHINE_REPAIR'))", Boolean.class, me.getOrgId(), me.getId()))
                || jdbc.update("update site_resource set litres_per_hour = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ? and kind = 'MACHINE'", litres, me.getId(), machine, me.getOrgId()) == 0) {
            throw new ResourceNotFoundException("MACHINE_NOT_FOUND", "Engin introuvable.");
        }
        audit.log("MACHINE_BURNS", "site_resource", machine, "{\"litres\":" + litres + "}");
    }

    @Transactional
    public void explain(AppUser me, Word w) {
        if (w == null || w.id() == null || w.projectId() == null || w.month() == null) throw new BadRequestException("FUEL_INVALID", "Choisissez la ligne à expliquer.");
        String reason = w.reason() == null ? "" : w.reason().trim();
        if (reason.length() < 3 || reason.length() > 300) throw new BadRequestException("FUEL_REASON", "Écrivez l'explication : 3 à 300 lettres.");
        LocalDate month = FuelQuery.first(w.month());
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 41))", w.projectId() + "|" + w.machineId() + "|" + month);     // two people on one line, one after the other
        if (!jdbc.queryForList("select 1 from fuel_word where id = ? and org_id = ? and created_by = ?", w.id(), me.getOrgId(), me.getId()).isEmpty()) return;
        FuelQuery.Row now = query.one(me, w.projectId(), w.machineId(), month);
        if (now == null || !now.mayTell()) throw new ResourceNotFoundException("FUEL_NOT_FOUND", "Ligne de gasoil introuvable.");
        if (!Objects.equals(now.wordId(), w.after())) throw new BusinessRuleException("FUEL_ALREADY_TOLD", now.by() + " vient de l'expliquer : « " + now.reason() + " ». Rechargez la page.");
        if (!java.util.List.of("LEFT", "NO_HOURS", "TOLD").contains(now.state())) throw new BusinessRuleException("FUEL_NOTHING_LEFT", "Il n'y a plus rien à expliquer sur cette ligne. Rechargez la page.");
        if (w.litres() == null || w.litres().compareTo(now.gap()) != 0) {
            throw new BusinessRuleException("FUEL_CHANGED", "Le chiffre a changé : il y a maintenant " + now.gap().stripTrailingZeros().toPlainString().replace('.', ',') + " L à expliquer. Rechargez la page.");
        }
        jdbc.update("insert into fuel_word (id, org_id, project_id, resource_id, month, litres, reason, created_by) values (?, ?, ?, ?, ?, ?, ?, ?)",
                w.id(), me.getOrgId(), w.projectId(), w.machineId(), Date.valueOf(month), now.gap(), reason, me.getId());
        audit.log("FUEL_EXPLAINED", w.machineId() == null ? "project" : "site_resource", w.machineId() == null ? w.projectId() : w.machineId(), "{\"month\":\"" + month + "\"}");
    }
}
