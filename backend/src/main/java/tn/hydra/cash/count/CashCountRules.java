package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * V1.4 (D144): what a missing count blocks — a new holder, more money, the month close. Only boxes with a count
 * frequency are concerned by the last two. The gérant may go on, with a trace.
 */
@Component
public class CashCountRules {

    /** What stops the close of a month. */
    public record Problem(String code, String message, long count) {}

    private final JdbcTemplate jdbc;

    public CashCountRules(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * `19` EX-ST8.1: a box with money changes hands on a count made today, after its last operation.
     * @return the count the new holder signs, null when the box is empty or the gérant goes on without a count.
     */
    public UUID handoverCount(AppUser me, UUID potId, String forceReason) {
        BigDecimal balance = jdbc.queryForObject(
                "select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", BigDecimal.class, potId);
        if (balance == null || balance.signum() == 0) return null;
        List<UUID> count = jdbc.queryForList("""
                select c.id from cash_count c
                 where c.id = (select l.id from cash_count l where l.pot_id = ? and l.status = 'COUNTED'
                                order by l.counted_at desc limit 1)
                   and c.handover_to is null and c.counted_at::date = current_date
                   and not exists (
                     select 1 from cash_movement m
                      where (m.from_pot_id = c.pot_id and m.posted_at > c.counted_at
                             or m.to_pot_id = c.pot_id and m.status = 'POSTED'
                                and coalesce(m.received_at, m.posted_at) > c.counted_at)
                        and m.status in ('POSTED', 'IN_TRANSIT')
                        and not exists (select 1 from cash_gap g where m.id in (g.adjust_movement_id, g.arrival_movement_id)))
                """, UUID.class, potId);
        if (!count.isEmpty()) return count.get(0);
        if (Boolean.TRUE.equals(me.getIsOwner()) && forceReason != null && !forceReason.isBlank()) return null;
        throw new BusinessRuleException("HANDOVER_COUNT_REQUIRED",
                "Cette caisse contient de l'argent : elle doit être comptée aujourd'hui avant de changer de détenteur.");
    }

    /** `15` §6.3 BOX_NOT_COUNTED: past twice the frequency, the box receives no more money. */
    public void checkBeforeFeeding(AppUser me, String movementType, UUID toPotId) {
        if (!"TRANSFER".equals(movementType) || toPotId == null || Boolean.TRUE.equals(me.getIsOwner())) return;
        List<String> late = jdbc.queryForList("""
                select p.name from cash_pot p
                 where p.id = ? and p.count_every_days is not null
                   and greatest(p.count_since, (select max(c.counted_at) from cash_count c
                                                 where c.pot_id = p.id and c.status = 'COUNTED'))
                       < now() - (2 * p.count_every_days) * interval '1 day'
                """, String.class, toPotId);
        if (!late.isEmpty()) {
            throw new BusinessRuleException("BOX_NOT_COUNTED", "La caisse « " + late.get(0)
                    + " » n'a pas été comptée depuis trop longtemps : comptez-la avant d'y envoyer de l'argent.");
        }
    }

    /** Before closing a month: boxes to count, and gaps nobody decided. Null when all is in order. */
    public List<Problem> beforeClosing(UUID orgId, LocalDate month, UUID projectId) {
        List<Problem> out = new java.util.ArrayList<>();
        Object[] gaps = jdbc.queryForObject("""
                select count(*), coalesce(sum(abs(g.amount)), 0) from cash_gap g join cash_pot p on p.id = g.pot_id
                 where g.org_id = ? and g.status = 'OPEN' and g.created_at < (?::date + interval '1 month')
                   and (?::uuid is null or p.project_id = ?::uuid)
                """, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, orgId, month, projectId, projectId);
        if (gaps != null && (Long) gaps[0] > 0) {
            out.add(new Problem("GAP_OPEN", gaps[0] + " écart(s) de caisse attendent une décision (total "
                    + String.format(java.util.Locale.FRANCE, "%,.3f", (BigDecimal) gaps[1]) + " TND). Décidez-les avant de clôturer.", (Long) gaps[0]));
        }
        List<String> boxes = jdbc.queryForList("""
                select p.name from cash_pot p
                 where p.org_id = ? and p.active and p.count_every_days is not null
                   and p.count_since < (?::date + interval '1 month') - p.count_every_days * interval '1 day'
                   and (?::uuid is null or p.project_id = ?::uuid)
                   and not exists (select 1 from cash_count c where c.pot_id = p.id and c.status = 'COUNTED' and c.counted_at >= ?::date)
                 order by p.name
                """, String.class, orgId, month, projectId, projectId, month);
        if (!boxes.isEmpty()) out.add(new Problem("BOX_NOT_COUNTED", "Caisse(s) non comptée(s) ce mois : " + String.join(", ", boxes) + ". Comptez-les avant de clôturer.", boxes.size()));
        return out;
    }
}
