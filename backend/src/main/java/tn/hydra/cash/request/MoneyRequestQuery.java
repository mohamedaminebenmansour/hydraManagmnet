package tn.hydra.cash.request;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.UsualAmounts;
import tn.hydra.guard.ControlGate;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** T130: the requests of money of the boxes this person sees. */
@Service
public class MoneyRequestQuery {

    /** canAnswer: waiting, and not my own. movementStatus: where the money is. */
    public record Row(UUID id, UUID potId, String potName, BigDecimal amount, String reason, String askedBy, Instant askedAt, String status, String decidedBy,
                      Instant decidedAt, String refuseReason, UUID movementId, String movementStatus, UUID usualSource, boolean canAnswer, List<ControlGate.Point> points) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final UsualAmounts usual;

    public MoneyRequestQuery(JdbcTemplate jdbc, AppUserRepository users, UsualAmounts usual) {
        this.usual = usual;
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<Row> list(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        return jdbc.query("""
                select r.*, p.name as pot_name, a.full_name as asked_name, d.full_name as decided_name, m.status as movement_status,
                       (select t.from_pot_id from cash_movement t where t.org_id = r.org_id and t.to_pot_id = r.pot_id and t.movement_type = 'TRANSFER'
                           and t.status in ('POSTED', 'IN_TRANSIT') order by t.movement_date desc, t.created_at desc limit 1) as usual_source
                  from money_request r join cash_pot p on p.id = r.pot_id join app_user a on a.id = r.asked_by
                  left join app_user d on d.id = r.decided_by left join cash_movement m on m.id = r.movement_id
                 where r.org_id = ? and hydra_sees_pot(r.pot_id, ?) and (r.status = 'PENDING' or r.decided_at > now() - interval '30 days')
                 order by r.status = 'PENDING' desc, coalesce(r.decided_at, r.created_at) desc, r.id limit 200
                """, (rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getObject("pot_id", UUID.class), rs.getString("pot_name"), rs.getBigDecimal("amount"),
                rs.getString("reason"), rs.getString("asked_name"), rs.getTimestamp("captured_at").toInstant(), rs.getString("status"), rs.getString("decided_name"),
                rs.getTimestamp("decided_at") == null ? null : rs.getTimestamp("decided_at").toInstant(), rs.getString("refuse_reason"),
                rs.getObject("movement_id", UUID.class), rs.getString("movement_status"), rs.getObject("usual_source", UUID.class),
                "PENDING".equals(rs.getString("status")) && (Boolean.TRUE.equals(me.getIsOwner()) || !me.getId().equals(rs.getObject("asked_by", UUID.class))),
                "PENDING".equals(rs.getString("status")) ? usual.forBox(me.getOrgId(), rs.getObject("pot_id", UUID.class), rs.getBigDecimal("amount")) : List.of()), me.getOrgId(), me.getId());
    }
}
