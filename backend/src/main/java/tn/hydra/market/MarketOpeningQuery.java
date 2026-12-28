package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.Receipt;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T55 (docs/modules/subcontract/situation-de-depart.md): the starting position of a market, as stored, and what came after it (SD5). */
@Component
class MarketOpeningQuery {

    /** received: advance included. editable: no other décompte, so everything may still change (SD6). Its lines A–J are those of the décompte. */
    public record Opening(UUID id, LocalDate asOf, int number, BigDecimal worksHt, BigDecimal received, String note, String reason, String recordedBy,
                          OffsetDateTime recordedAt, int version, boolean editable) {}

    private final JdbcTemplate jdbc;

    MarketOpeningQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** null when the market has none. */
    Opening of(AppUser me, UUID marketId) {
        return jdbc.query("""
                select d.id, d.period_end, d.number, d.works_ht, d.opening_received, d.note, d.opening_reason, coalesce(u.full_name, u.email), d.issued_at, d.version,
                       not exists (select 1 from mkt_decompte x where x.org_id = d.org_id and x.market_id = d.market_id and not x.opening and x.archived_at is null)
                  from mkt_decompte d left join app_user u on u.id = d.issued_by
                 where d.org_id = ? and d.market_id = ? and d.opening and d.archived_at is null
                """, (rs, n) -> new Opening(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getInt(3), rs.getBigDecimal(4), rs.getBigDecimal(5),
                rs.getString(6), rs.getString(7), rs.getString(8), rs.getObject(9, OffsetDateTime.class), rs.getInt(10), rs.getBoolean(11)),
                me.getOrgId(), marketId).stream().findFirst().orElse(null);
    }

    /** SD5: a receipt typed later with an older date (counted), and one inside the position that was cancelled since. */
    List<String> notices(AppUser me, Header h, Opening o, List<Receipt> receipts) {
        List<String> out = new ArrayList<>();
        List<Receipt> late = receipts.stream().filter(r -> ("COUNTED".equals(r.state()) || "GIVEN_BACK".equals(r.state())) && !r.date().isAfter(o.asOf())).toList();
        if (!late.isEmpty()) {
            BigDecimal sum = late.stream().map(Receipt::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add((late.size() == 1 ? "1 encaissement daté" : late.size() + " encaissements datés") + " jusqu'au " + MarketWords.day(o.asOf())
                    + (late.size() == 1 ? " a été validé" : " ont été validés") + " après la situation de départ (" + MarketWords.tnd(sum) + ") : "
                    + (late.size() == 1 ? "il est compté" : "ils sont comptés") + " en plus. Déjà dans le montant de départ ? Corrigez la situation.");
        }
        BigDecimal cancelled = jdbc.queryForObject("""
                select sum(m.amount) from cash_movement m join cash_movement r on r.reverses_id = m.id and r.status = 'POSTED'
                 where m.org_id = ? and m.party_id = ? and m.project_id = ? and m.movement_type = 'IN' and m.reverses_id is null and m.movement_date <= ?
                   and coalesce(m.posted_at, m.created_at) <= ? and coalesce(r.posted_at, r.created_at) > ?
                """, BigDecimal.class, me.getOrgId(), h.partyId(), h.projectId(), o.asOf(), o.recordedAt(), o.recordedAt());
        if (cancelled != null) {
            out.add("Un encaissement compris dans la situation de départ a été annulé depuis (" + MarketWords.tnd(cancelled) + ") : corrigez le montant déjà encaissé.");
        }
        return out;
    }
}
