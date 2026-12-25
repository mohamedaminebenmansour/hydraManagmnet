package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T55 (docs/modules/subcontract/situation-de-depart.md): the starting position of a contract, as stored, and what came after it (SD5). */
@Component
class OpeningQuery {

    /** paid, supplied, paidFor: TTC, before HYDRA. editable: nothing else is validated, so everything may still change (SD6). */
    public record Opening(UUID id, UUID contractId, LocalDate asOf, int number, BigDecimal paid, BigDecimal supplied, BigDecimal paidFor, String note,
                          String reason, String recordedBy, OffsetDateTime recordedAt, int version, boolean editable, BigDecimal advance) {

        /** Its deductions, as the account reads them (ST1). */
        List<Account.Charge> charges() {
            return List.of(new Account.Charge("STOCK", "DEDUCT", supplied), new Account.Charge("PAYMENT", "DEDUCT", paidFor));
        }
    }

    private final JdbcTemplate jdbc;

    OpeningQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** By contract. contractId null: every contract of the company. */
    Map<UUID, Opening> all(AppUser me, UUID contractId) {
        Map<UUID, Opening> out = new HashMap<>();
        jdbc.query("""
                select a.id, a.contract_id, a.period_end, a.number, a.opening_paid, a.opening_supplied, a.opening_paid_for, a.note, a.opening_reason,
                       coalesce(u.full_name, u.email), a.validated_at, a.version,
                       not exists (select 1 from sub_attachment x where x.org_id = a.org_id and x.contract_id = a.contract_id and not x.opening and x.archived_at is null), a.opening_advance
                  from sub_attachment a left join app_user u on u.id = a.validated_by
                 where a.org_id = ? and a.opening and a.archived_at is null and (?::uuid is null or a.contract_id = ?)
                """, rs -> {
            out.put(rs.getObject(2, UUID.class), new Opening(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getDate(3).toLocalDate(), rs.getInt(4),
                    rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getString(8), rs.getString(9), rs.getString(10),
                    rs.getObject(11, OffsetDateTime.class), rs.getInt(12), rs.getBoolean(13), rs.getBigDecimal(14)));
        }, me.getOrgId(), contractId, contractId);
        return out;
    }

    Opening of(AppUser me, UUID contractId) {
        return all(me, contractId).get(contractId);
    }

    /** SD5: a payment typed later with an older date (counted), and a payment inside the position that was cancelled since. */
    List<String> notices(AppUser me, Header h, Opening o, List<Payment> payments) {
        List<String> out = new ArrayList<>();
        List<Payment> late = payments.stream().filter(p -> "PAID".equals(p.state()) && !p.date().isAfter(o.asOf())).toList();
        if (!late.isEmpty()) {
            BigDecimal sum = late.stream().map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            out.add((late.size() == 1 ? "1 paiement daté" : late.size() + " paiements datés") + " jusqu'au " + SubcontractWords.day(o.asOf())
                    + (late.size() == 1 ? " a été validé" : " ont été validés") + " après la situation de départ (" + ContractDetail.Money.text(sum)
                    + ") : " + (late.size() == 1 ? "il est compté" : "ils sont comptés") + " en plus. Déjà dans le montant de départ ? Corrigez la situation.");
        }
        BigDecimal cancelled = jdbc.queryForObject("""
                select sum(m.amount) from cash_movement m join cash_movement r on r.reverses_id = m.id and r.status = 'POSTED'
                 where m.org_id = ? and m.party_id = ? and m.project_id = ? and m.movement_type = 'OUT' and m.reverses_id is null and m.movement_date <= ?
                   and coalesce(m.posted_at, m.created_at) <= ? and coalesce(r.posted_at, r.created_at) > ?
                """, BigDecimal.class, me.getOrgId(), h.partyId(), h.projectId(), o.asOf(), o.recordedAt(), o.recordedAt());
        if (cancelled != null) {
            out.add("Un paiement compris dans la situation de départ a été annulé depuis (" + ContractDetail.Money.text(cancelled) + ") : corrigez le montant déjà payé.");
        }
        return out;
    }
}
