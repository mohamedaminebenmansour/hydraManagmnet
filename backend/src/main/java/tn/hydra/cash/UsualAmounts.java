package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T338 (docs/modules/cash/dinars-ou-millimes.md): « 20 000 » is said for 20 dinars every day in Tunisia. An amount far above what is usual here, that becomes usual again divided by 1,000,
 * is asked about. Arithmetic on the amounts of the company, nothing else: no example, no question.
 */
@Component
public class UsualAmounts {

    private static final BigDecimal THOUSAND = new BigDecimal(1000);
    /** Under this many amounts of the same kind, nothing is « usual ». */
    static final int EXAMPLES = 5;

    private final JdbcTemplate jdbc;
    private final ControlRules rules;
    private final ControlGate gate;

    public UsualAmounts(JdbcTemplate jdbc, ControlRules rules, ControlGate gate) {
        this.gate = gate;
        this.jdbc = jdbc;
        this.rules = rules;
    }

    /** What was probably meant, or null. most: the largest usual amount. Half a dinar and less is not a payment of a chantier. */
    static BigDecimal instead(BigDecimal amount, BigDecimal most, BigDecimal times) {
        if (amount == null || most == null || most.signum() <= 0 || amount.compareTo(most.multiply(times)) <= 0) return null;
        BigDecimal meant = amount.divide(THOUSAND);
        return meant.compareTo(most) > 0 || meant.compareTo(new BigDecimal("0.5")) < 0 || meant.stripTrailingZeros().scale() > 3 ? null : meant;
    }

    /** An expense of a chantier: what the office accepted in 90 days, a line cancelled or corrected apart. except: the entry that is being decided. */
    public BigDecimal ofSite(UUID org, UUID project, UUID except, BigDecimal amount) {
        return meant(org, amount, """
                select coalesce((select max(coalesce(m.amount, e.amount)) from site_entry e left join cash_movement m on m.id = e.movement_id
                                  where e.org_id = ? and e.project_id = ? and e.id is distinct from ?::uuid and e.kind = 'CASH' and e.status = 'ACCEPTED' and e.captured_at > now() - interval '90 days'
                                    and not exists (select 1 from cash_movement r where r.reverses_id = e.movement_id)
                                    and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status = 'ACCEPTED')
                                 having count(*) >= ?),
                                (select max(p.float_amount) from cash_pot p where p.org_id = ? and p.project_id = ? and p.type = 'PROJECT' and p.active))
                """, org, project, except, EXAMPLES, org, project);
    }

    /** Money asked for a box, or sent to it: what it received in six months, else the money it should hold. */
    public BigDecimal ofBox(UUID org, UUID box, BigDecimal amount) {
        return meant(org, amount, """
                select coalesce((select max(m.amount) from cash_movement m where m.org_id = ? and m.to_pot_id = ? and m.movement_type = 'TRANSFER' and m.status in ('POSTED', 'IN_TRANSIT')
                                    and m.reverses_id is null and m.movement_date > current_date - 180 and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                                 having count(*) >= 3),
                                (select p.float_amount from cash_pot p where p.org_id = ? and p.id = ?))
                """, org, box, org, box);
    }

    /** Paid from a box: what this box pays in 90 days, else the money it should hold. From a bank a large payment is normal: only what this person receives in a year says it. */
    public BigDecimal ofPayment(UUID org, UUID from, UUID party, UUID except, BigDecimal amount) {
        return meant(org, amount, """
                select case when p.type in ('PROJECT', 'COMPANY') then coalesce(
                           (select max(m.amount) from cash_movement m where m.org_id = p.org_id and m.from_pot_id = p.id and m.id is distinct from ?::uuid and m.movement_type = 'OUT' and m.status = 'POSTED'
                               and m.reverses_id is null and m.movement_date > current_date - 90 and not exists (select 1 from cash_movement r where r.reverses_id = m.id) having count(*) >= ?), p.float_amount)
                       else (select max(m.amount) from cash_movement m where m.org_id = p.org_id and m.party_id = ?::uuid and m.id is distinct from ?::uuid and m.movement_type = 'OUT' and m.status = 'POSTED'
                               and m.reverses_id is null and m.movement_date > current_date - 365 and not exists (select 1 from cash_movement r where r.reverses_id = m.id) having count(*) >= ?) end
                  from cash_pot p where p.org_id = ? and p.id = ?
                """, except, EXAMPLES, party, except, EXAMPLES, org, from);
    }

    private BigDecimal meant(UUID org, BigDecimal amount, String most, Object... args) {
        if (amount == null || amount.compareTo(THOUSAND) < 0) return null;                     // under 1,000 the question makes no sense
        BigDecimal times = rules.limit(org, Control.THOUSAND);
        return jdbc.query(most, (rs, i) -> rs.getBigDecimal(1), args).stream().filter(java.util.Objects::nonNull).findFirst().map(m -> instead(amount, m, times)).orElse(null);
    }

    /** Said before money goes to a box; nothing when the company turned the question off. */
    public List<ControlGate.Point> forBox(UUID org, UUID box, BigDecimal amount) { return gate.points(org, found(amount, ofBox(org, box, amount))); }

    /** The same sentence on every screen; the button beside it writes the other amount. */
    public static List<Found> found(BigDecimal amount, BigDecimal instead) {
        return instead == null ? List.of() : List.of(new Found(Control.THOUSAND, amount, tnd(amount) + " TND : c'est bien plus que d'habitude. Vouliez-vous dire " + tnd(instead) + " TND ?", instead));
    }

    private static String tnd(BigDecimal v) { return new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v).replace('\u202f', ' ').replace('\u00a0', ' '); }
}
