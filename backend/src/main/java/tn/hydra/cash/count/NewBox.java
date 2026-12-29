package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.util.Optional;
import java.util.UUID;

/**
 * T325 (docs/modules/cash/caisse-vide.md): what a box without enough money asks. A box never counted, where no money ever moved, does not
 * know what it held before HYDRA: its first count says it. Any other box misses an entry. The refusal itself stays in CashAccounts.
 */
@Component
public class NewBox {

    /** start: this box never held money in HYDRA. mayCount: this person may count it. */
    public record Short(UUID potId, String name, boolean start, boolean mayCount) {}

    private final JdbcTemplate jdbc;

    public NewBox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean untouched(UUID pot) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select not exists (select 1 from cash_pot_leg l where l.pot_id = ?)
                   and not exists (select 1 from cash_count c where c.pot_id = ? and c.status = 'COUNTED')
                """, Boolean.class, pot, pot));
    }

    /** Boxes only: a bank account says its own balance with its statement. */
    public Optional<Short> of(Authentication auth, AppUser me, UUID pot) {
        return jdbc.query("select name, holder_id from cash_pot where id = ? and org_id = ? and type not in ('BANK', 'CURRENT')",
                (rs, i) -> new Short(pot, rs.getString(1), untouched(pot), CashCountService.mayCount(auth, me, rs.getObject(2, UUID.class))),
                pot, me.getOrgId()).stream().findFirst();
    }
}
