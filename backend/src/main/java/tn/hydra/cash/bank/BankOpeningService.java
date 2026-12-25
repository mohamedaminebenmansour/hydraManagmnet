package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T157 (docs/modules/platform/mise-en-route.md ME-4): the money a bank account held before its first statement. Without it HYDRA starts at zero and « Écart de banque » says so
 * for ever. A person takes it over once: one posted movement, INTERNAL (neither income nor cost), dated the day before the statement. It is taken back like any movement.
 */
@Service
public class BankOpeningService {

    /** amount: what is missing in HYDRA the day before the first statement. balance: what the bank says that day. */
    public record Opening(UUID potId, String potName, LocalDate day, BigDecimal balance, BigDecimal amount) {}

    private static final String SQL = """
            select p.id, p.name, s.first_date - 1, s.opening_balance, s.opening_balance - coalesce((select sum(l.signed_amount) from cash_pot_leg l
                                                                                                    where l.org_id = p.org_id and l.pot_id = p.id and l.movement_date < s.first_date), 0) as missing
              from cash_pot p
              join lateral (select b.first_date, b.opening_balance from bank_statement b where b.org_id = p.org_id and b.pot_id = p.id and b.first_date is not null
                             order by b.first_date, b.imported_at limit 1) s on s.opening_balance is not null
             where p.org_id = ? and p.type = 'BANK' and p.active
            """;

    private final JdbcTemplate jdbc;
    private final LedgerRules rules;
    private final EventLogService audit;

    public BankOpeningService(JdbcTemplate jdbc, LedgerRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.audit = audit;
    }

    /** The accounts whose balance before the first statement is not in HYDRA. */
    public List<Opening> missing(UUID org) { return read(" order by p.name", org).stream().filter(o -> o.amount().signum() != 0).toList(); }

    @Transactional
    public Opening take(AppUser me, UUID potId) {
        // The row of the account is the lock: pressed twice, the second one finds nothing missing.
        if (jdbc.queryForList("select id from cash_pot where id = ? and org_id = ? and type = 'BANK' for update", potId, me.getOrgId()).isEmpty()) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte introuvable.");
        }
        Opening o = read(" and p.id = '" + potId + "'", me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleException("BANK_NO_STATEMENT", "Importez d'abord un relevé : il donne le solde de départ."));
        if (o.amount().signum() == 0) throw new BusinessRuleException("BANK_OPENING_DONE", "Le solde de départ de ce compte est déjà dans HYDRA.");
        boolean in = o.amount().signum() > 0;
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_movement (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, label, note, money_kind, number, status, created_by, created_at, posted_by, posted_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, (select s.id from project s where s.org_id = ? and s.kind = 'SIEGE' limit 1), ?, ?, 'INTERNAL', ?, 'POSTED', ?, now(), ?, now())
                """, id, me.getOrgId(), in ? "IN" : "OUT", o.amount().abs(), Date.valueOf(o.day()), in ? null : potId, in ? potId : null, me.getOrgId(),
                "Solde de départ " + o.potName(), "Solde de la banque avant le premier relevé", rules.nextNumber(me.getOrgId(), o.day()), me.getId(), me.getId());
        audit.log("BANK_OPENING_TAKEN", "cash_movement", id, "{\"pot\":\"" + potId + "\",\"amount\":" + o.amount().toPlainString() + "}");
        return o;
    }

    private List<Opening> read(String tail, UUID org) {
        return jdbc.query(SQL + tail, (rs, i) -> new Opening(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getBigDecimal(4), rs.getBigDecimal(5)), org);
    }
}
