package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T157 (docs/modules/platform/mise-en-route.md ME-4): the money a bank account held before its first statement. Without it HYDRA starts at zero and « Écart de banque » says so
 * for ever. A person takes it over once: one posted movement, INTERNAL (neither income nor cost), dated the day before the statement. It is taken back like any movement.
 * T454 (ME-11): on the first day there is no statement yet. A person writes the balance the bank shows; the first statement that covers this day replaces it, so nothing is counted twice.
 */
@Service
public class BankOpeningService {

    /** amount: what is missing in HYDRA the day before the first statement. balance: what the bank says that day. */
    public record Opening(UUID potId, String potName, LocalDate day, BigDecimal balance, BigDecimal amount) {}

    /** The balance written by hand of account p, still standing. */
    private static final String TYPED = """
            select m.id, m.movement_date, m.movement_type, m.amount, m.number, m.project_id from cash_movement m
             where m.org_id = p.org_id and p.id in (m.from_pot_id, m.to_pot_id) and m.status = 'POSTED' and m.money_kind = 'INTERNAL' and m.reverses_id is null and m.note like 'Solde écrit à la main%'
               and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')""";

    private static final String SQL = """
            select p.id, p.name, s.first_date - 1, s.opening_balance, s.opening_balance - coalesce((select sum(l.signed_amount) from cash_pot_leg l
                                                                                                    where l.org_id = p.org_id and l.pot_id = p.id and l.movement_date < s.first_date), 0) as missing
              from cash_pot p
              join lateral (select b.first_date, b.opening_balance from bank_statement b where b.org_id = p.org_id and b.pot_id = p.id and b.first_date is not null
                             order by b.first_date, b.imported_at limit 1) s on s.opening_balance is not null
             where p.org_id = ? and p.type = 'BANK' and p.active and not exists (select 1 from (""" + TYPED + ") h where h.movement_date < s.first_date)";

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
        replaceTyped(me, potId);
        UUID id = write(me, o, "Solde de la banque avant le premier relevé");
        audit.log("BANK_OPENING_TAKEN", "cash_movement", id, "{\"pot\":\"" + potId + "\",\"amount\":" + o.amount().toPlainString() + "}");
        return o;
    }

    /** ME-11: the balance the bank shows today. What HYDRA already holds on this account is not counted twice. */
    @Transactional
    public Opening type(AppUser me, UUID potId, BigDecimal balance) {
        if (balance == null || balance.signum() == 0 || balance.scale() > 3 || balance.abs().compareTo(new BigDecimal("999999999999")) > 0) {
            throw new BadRequestException("BANK_BALANCE", "Écrivez le solde comme 12500,500 : trois décimales au plus, et pas zéro.");
        }
        List<String> name = jdbc.queryForList("select name from cash_pot where id = ? and org_id = ? and type = 'BANK' and active for update", String.class, potId, me.getOrgId());
        if (name.isEmpty()) throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte introuvable.");
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from bank_statement where pot_id = ?)", Boolean.class, potId))) {
            throw new BusinessRuleException("BANK_HAS_STATEMENT", "Ce compte a déjà un relevé : c'est lui qui donne le solde.");
        }
        if (!typed(me.getOrgId(), potId).isEmpty()) throw new BusinessRuleException("BANK_OPENING_DONE", "Le solde de départ de ce compte est déjà écrit. Pour le changer, annulez d'abord l'opération « Solde de départ ».");
        LocalDate day = LocalDate.now(ZoneId.of("Africa/Tunis")).minusDays(1);
        BigDecimal held = jdbc.queryForObject("select coalesce(sum(signed_amount), 0) from cash_pot_leg where org_id = ? and pot_id = ?", BigDecimal.class, me.getOrgId(), potId);
        Opening o = new Opening(potId, name.getFirst(), day, balance, balance.subtract(held));
        if (o.amount().signum() == 0) throw new BusinessRuleException("BANK_OPENING_DONE", "HYDRA a déjà ce solde.");
        UUID id = write(me, o, "Solde écrit à la main selon la banque, avant le premier relevé");
        audit.log("BANK_OPENING_TYPED", "cash_movement", id, "{\"pot\":\"" + potId + "\",\"balance\":" + balance.toPlainString() + ",\"amount\":" + o.amount().toPlainString() + "}");
        return o;
    }

    /** IX14: the cash of a box on the day a company comes to HYDRA, when nobody counted it and nothing moved there yet. Afterwards the count says it. */
    @Transactional
    public Opening typeBox(AppUser me, UUID potId, BigDecimal cash) {
        if (cash == null || cash.signum() <= 0 || cash.scale() > 3) throw new BadRequestException("BOX_BALANCE", "Il y a de l'argent dans une caisse, ou rien : jamais moins de zéro.");
        List<String> name = jdbc.queryForList("select name from cash_pot where id = ? and org_id = ? and type in ('COMPANY', 'PROJECT') and active for update", String.class, potId, me.getOrgId());
        if (name.isEmpty()) throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable.");
        if (started(potId)) throw new BusinessRuleException("BOX_STARTED", "Cette caisse a déjà une opération ou un comptage : comptez-la.");
        Opening o = new Opening(potId, name.getFirst(), LocalDate.now(ZoneId.of("Africa/Tunis")).minusDays(1), cash, cash);
        UUID id = write(me, o, "Solde écrit à la main le premier jour, avant le premier comptage");
        audit.log("BANK_OPENING_TYPED", "cash_movement", id, "{\"pot\":\"" + potId + "\",\"balance\":" + cash.toPlainString() + "}");
        return o;
    }

    /** Something besides the balance written by hand: an operation that still stands, a count, a statement. */
    public boolean started(UUID potId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from cash_movement m where ? in (m.from_pot_id, m.to_pot_id) and m.status <> 'VOID' and m.reverses_id is null and coalesce(m.note, '') not like 'Solde écrit à la main%'
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED'))
                    or exists (select 1 from cash_count c where c.pot_id = ?) or exists (select 1 from bank_statement s where s.pot_id = ?)
                """, Boolean.class, potId, potId, potId));
    }

    /** IX11: since the balance was written by hand, an operation, a count or a statement came on this account. */
    public boolean usedSinceTyped(UUID org, UUID potId) {
        for (Map<String, Object> h : typed(org, potId)) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    select exists (select 1 from cash_movement m where ? in (m.from_pot_id, m.to_pot_id) and m.status <> 'VOID' and m.id <> ? and m.created_at >= (select t.created_at from cash_movement t where t.id = ?))
                        or exists (select 1 from cash_count c where c.pot_id = ?) or exists (select 1 from bank_statement s where s.pot_id = ?)
                    """, Boolean.class, potId, h.get("id"), h.get("id"), potId, potId))) return true;
        }
        return false;
    }

    /** IX10: the balance written by hand goes, and both lines stay readable. */
    @Transactional
    public void untype(AppUser me, UUID potId, String why) { reverseTyped(me, potId, why); }

    /** A person wrote the balance of this account, and no statement replaced it. */
    public boolean isTyped(UUID org, UUID potId) { return !typed(org, potId).isEmpty(); }

    private List<Map<String, Object>> typed(UUID org, UUID potId) {
        return jdbc.queryForList("select h.* from cash_pot p cross join lateral (" + TYPED + ") h where p.org_id = ? and p.id = ?", org, potId);
    }

    /** The statement speaks for these days: what a person wrote is undone on its own day, and both lines stay readable. */
    private void replaceTyped(AppUser me, UUID potId) { reverseTyped(me, potId, "Remplacé par le premier relevé"); }

    private void reverseTyped(AppUser me, UUID potId, String why) {
        for (Map<String, Object> h : typed(me.getOrgId(), potId)) {
            boolean in = "IN".equals(h.get("movement_type"));
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    insert into cash_movement (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, label, note, money_kind, reverses_id, number, status, created_by, created_at, posted_by, posted_at)
                    values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, 'INTERNAL', ?, ?, 'POSTED', ?, now(), ?, now())
                    """, id, me.getOrgId(), in ? "OUT" : "IN", h.get("amount"), h.get("movement_date"), in ? potId : null, in ? null : potId, h.get("project_id"),
                    "Contre-passation de " + h.get("number"), why, h.get("id"), rules.nextNumber(me.getOrgId(), ((Date) h.get("movement_date")).toLocalDate()), me.getId(), me.getId());
            audit.log("CASH_MOVEMENT_REVERSED", "cash_movement", (UUID) h.get("id"), "{\"reversalId\":\"" + id + "\",\"amount\":" + h.get("amount") + ",\"reason\":\"" + why + "\"}");
        }
    }

    private UUID write(AppUser me, Opening o, String note) {
        boolean in = o.amount().signum() > 0;
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_movement (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id, label, note, money_kind, number, status, created_by, created_at, posted_by, posted_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, (select s.id from project s where s.org_id = ? and s.kind = 'SIEGE' limit 1), ?, ?, 'INTERNAL', ?, 'POSTED', ?, now(), ?, now())
                """, id, me.getOrgId(), in ? "IN" : "OUT", o.amount().abs(), Date.valueOf(o.day()), in ? null : o.potId(), in ? o.potId() : null, me.getOrgId(),
                "Solde de départ " + o.potName(), note, rules.nextNumber(me.getOrgId(), o.day()), me.getId(), me.getId());
        return id;
    }

    private List<Opening> read(String tail, UUID org) {
        return jdbc.query(SQL + tail, (rs, i) -> new Opening(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getBigDecimal(4), rs.getBigDecimal(5)), org);
    }
}
