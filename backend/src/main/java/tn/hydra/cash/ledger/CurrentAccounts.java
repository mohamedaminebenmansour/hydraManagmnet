package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T37 A12 (docs/modules/cash/compte-courant.md, D180): « Payé par l'associé ». A pocket of type CURRENT whose balance is a debt:
 * negative = the company owes, positive = the company is owed. A payment from it is a normal payment (approval, bon, cost);
 * giving the money back is a transfer from the bank to it, never a second cost.
 */
@Service
public class CurrentAccounts {

    /** of: ASSOCIATE or COMPANY (a sister company). */
    public record CreateRequest(String name, String of) {}
    public record Created(UUID id, String name, String of) {}

    private static final Set<String> KINDS = Set.of("ASSOCIATE", "COMPANY");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public CurrentAccounts(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional
    public Created create(Authentication auth, CreateRequest req) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        String name = req == null || req.name() == null ? "" : req.name().trim();
        if (name.isEmpty() || name.length() > 60) throw new BadRequestException("CURRENT_NAME_REQUIRED", "Écrivez le nom de l'associé ou de la société (60 lettres au plus).");
        if (req.of() == null || !KINDS.contains(req.of())) throw new BadRequestException("CURRENT_KIND_INVALID", "Choisissez « Associé » ou « Société liée ».");
        UUID id = UUID.randomUUID();
        int added = jdbc.update("""
                insert into cash_pot (id, org_id, type, name, current_of, currency, active, created_at)
                select ?, ?, 'CURRENT', ?, ?, 'TND', true, now()
                 where not exists (select 1 from cash_pot where org_id = ? and type = 'CURRENT' and active and lower(name) = lower(?))
                """, id, me.getOrgId(), name, req.of(), me.getOrgId(), name);
        if (added == 0) throw new BusinessRuleException("CURRENT_EXISTS", "Un compte courant porte déjà ce nom.");
        audit.log("CASH_CURRENT_CREATED", "cash_pot", id, "{\"of\":\"" + req.of() + "\"}");
        return new Created(id, name, req.of());
    }

    /** What the company owes on all the current accounts this person may read; negative when it is owed. */
    @Transactional(readOnly = true)
    public BigDecimal owed(AppUser me) {
        return jdbc.queryForObject("""
                select coalesce(-sum(l.signed_amount), 0) from cash_pot p join cash_pot_leg l on l.pot_id = p.id
                 where p.org_id = ? and p.type = 'CURRENT' and hydra_sees_pot(p.id, ?)
                """, BigDecimal.class, me.getOrgId(), me.getId());
    }

    /** « MO-A : la société lui doit 500,000 TND ». after: the balance once the operation is done. */
    public static String words(String name, BigDecimal after) {
        String who = name + "\u00a0: après cette opération, ";
        if (after.signum() == 0) return who + "plus rien n'est dû.";
        return who + (after.signum() < 0 ? "la société lui doit " : "il doit à la société ") + tnd(after.abs()) + " TND.";
    }

    /** The account of one pot when it is a current account: ASSOCIATE or COMPANY; null for a bank or a box. */
    public String kind(AppUser me, UUID pot) {
        List<String> k = jdbc.queryForList("select current_of from cash_pot where id = ? and org_id = ? and type = 'CURRENT'", String.class, pot, me.getOrgId());
        return k.isEmpty() ? null : k.get(0);
    }

    private static String tnd(BigDecimal amount) {
        java.text.DecimalFormatSymbols symbols = new java.text.DecimalFormatSymbols(java.util.Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new java.text.DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
