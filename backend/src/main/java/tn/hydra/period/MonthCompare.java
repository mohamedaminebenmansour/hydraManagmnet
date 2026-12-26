package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.ledger.ReversedPair;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T160 (docs/modules/period/vrai-mois.md): the totals of the office's Excel beside those of HYDRA, and the name of each difference. It moves no money and closes nothing;
 * it works on a closed month too. The figure of HYDRA is never stored as the truth: it is read again each time.
 */
@Service
public class MonthCompare {

    /** state: EMPTY (nothing typed), SAME, NAMED, OPEN. gap = Excel − HYDRA. */
    public record Line(String kind, UUID refId, String name, BigDecimal hydra, BigDecimal excel, BigDecimal gap, String cause, String state) {}

    public record Cause(String cause, long times) {}

    /** causes: the most frequent first, all months together: what to correct first. */
    public record Page(List<Line> lines, int typed, int open, List<Cause> causes) {}

    /** excel null: the line is taken away. */
    public record Typed(String kind, UUID refId, BigDecimal excel, String cause) {}

    public record SaveRequest(String month, List<Typed> lines) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000000");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public MonthCompare(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, String rawMonth) {
        AppUser me = me(auth);
        return seesAll(me) ? page(me, PeriodCloseService.month(rawMonth)) : new Page(List.of(), 0, 0, List.of());
    }

    Page page(AppUser me, LocalDate month) {
        List<Line> lines = lines(me.getOrgId(), month);
        List<Cause> causes = jdbc.query("""
                select min(cause), count(*) from month_compare where org_id = ? and cause is not null and excel_amount <> hydra_amount
                 group by lower(trim(cause)) order by count(*) desc, 1 limit 12
                """, (rs, i) -> new Cause(rs.getString(1), rs.getLong(2)), me.getOrgId());
        return new Page(lines, (int) lines.stream().filter(l -> l.excel() != null).count(), open(lines), causes);
    }

    /** T189: how many payments make the SITE_OUT of this chantier for this month. The same rule as `lines`. */
    @Transactional(readOnly = true)
    public long payments(Authentication auth, UUID project, LocalDate month) {
        AppUser me = me(auth);
        return seesAll(me) ? jdbc.queryForObject("""
                select count(*) from cash_movement m
                 where m.org_id = ? and m.movement_type = 'OUT' and m.status = 'POSTED' and m.movement_date >= ? and m.movement_date < ? and m.reverses_id is null
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED') and hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?
                """, Long.class, me.getOrgId(), month, month.plusMonths(1), project) : 0;
    }

    /** Differences without a name: « Valider le mois » says it, and never blocks. */
    int open(UUID org, LocalDate month) {
        Boolean used = jdbc.queryForObject("select exists (select 1 from month_compare where org_id = ? and month = ?)", Boolean.class, org, month);
        return Boolean.TRUE.equals(used) ? open(lines(org, month)) : 0;
    }

    private static int open(List<Line> lines) { return (int) lines.stream().filter(l -> "OPEN".equals(l.state())).count(); }

    /** Boxes and accounts read the view of every balance; a chantier counts what was paid for it. An operation and its cancellation are both left out, everywhere (F1). */
    private List<Line> lines(UUID org, LocalDate month) {
        LocalDate next = month.plusMonths(1);
        return jdbc.query("with undone as " + ReversedPair.OF_ONE_MONTH + """
                , pot as (
                  select p.id, p.name, p.type,
                         coalesce(sum(l.signed_amount) filter (where l.movement_date >= ? and l.signed_amount > 0 and l.movement_id not in (select * from undone)), 0) as money_in,
                         coalesce(-sum(l.signed_amount) filter (where l.movement_date >= ? and l.signed_amount < 0 and l.movement_id not in (select * from undone)), 0) as money_out,
                         coalesce(sum(l.signed_amount), 0) as money_end
                    from cash_pot p left join cash_pot_leg l on l.pot_id = p.id and l.movement_date < ?
                   where p.org_id = ? group by p.id, p.name, p.type, p.active
                  having p.active or coalesce(sum(l.signed_amount), 0) <> 0 or count(l.*) filter (where l.movement_date >= ?) > 0
                      or exists (select 1 from month_compare c where c.pot_id = p.id and c.month = ?)),
                site as (
                  select p.id, p.name, coalesce(sum(m.amount), 0) as paid
                    from project p left join lateral (
                         select m.amount from cash_movement m
                          where m.org_id = p.org_id and m.movement_type = 'OUT' and m.status = 'POSTED' and m.movement_date >= ? and m.movement_date < ? and m.reverses_id is null
                            and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                            and hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = p.id) m on true
                   where p.org_id = ? group by p.id, p.name
                  having count(m.amount) > 0 or exists (select 1 from month_compare c where c.project_id = p.id and c.month = ?)),
                line as (
                  select 1 as part, type, 'POT_IN' as kind, id, name, 1 as pos, money_in as hydra from pot
                  union all select 1, type, 'POT_OUT', id, name, 2, money_out from pot
                  union all select 1, type, 'POT_END', id, name, 3, money_end from pot
                  union all select 2, '', 'SITE_OUT', id, name, 1, paid from site)
                select l.kind, l.id, l.name, l.hydra, c.excel_amount, c.cause, c.hydra_amount
                  from line l left join month_compare c on c.org_id = ? and c.month = ? and c.kind = l.kind and coalesce(c.pot_id, c.project_id) = l.id
                 order by l.part, l.type, l.name, l.id, l.pos
                """, (rs, i) -> {
            BigDecimal hydra = rs.getBigDecimal(4), excel = rs.getBigDecimal(5), then = rs.getBigDecimal(7);
            String cause = rs.getString(6);
            BigDecimal gap = excel == null ? null : excel.subtract(hydra);
            // VM3: the name was given to another difference: it must be read again.
            String state = excel == null ? "EMPTY" : gap.signum() == 0 ? "SAME" : cause != null && then.compareTo(hydra) == 0 ? "NAMED" : "OPEN";
            return new Line(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), hydra, excel, gap, cause, state);
        }, org, month, month, next, org, month, month, month, next, org, month, org, month);
    }

    @Transactional
    public Page save(Authentication auth, SaveRequest r) {
        AppUser me = me(auth);
        if (!seesAll(me)) throw new AccessDeniedException("Only who sees every chantier compares the whole month");
        if (r == null || r.lines() == null || r.lines().isEmpty() || r.lines().size() > 500) throw new BadRequestException("COMPARE_EMPTY", "Tapez au moins un total de votre Excel.");
        LocalDate month = PeriodCloseService.month(r.month());
        List<Line> now = lines(me.getOrgId(), month);
        for (Typed t : r.lines()) {
            Line line = now.stream().filter(l -> l.kind().equals(t.kind()) && l.refId().equals(t.refId())).findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("COMPARE_LINE", "Une ligne n'existe plus. Rechargez la page."));
            boolean site = "SITE_OUT".equals(line.kind());
            if (t.excel() == null) {
                jdbc.update("delete from month_compare where org_id = ? and month = ? and kind = ? and coalesce(pot_id, project_id) = ?", me.getOrgId(), month, line.kind(), line.refId());
                continue;
            }
            if (t.excel().scale() > 3 || t.excel().abs().compareTo(MAX) >= 0) throw new BadRequestException("COMPARE_AMOUNT", "Montant invalide : trois chiffres après la virgule au plus.");
            String cause = t.cause() == null || t.cause().isBlank() ? null : t.cause().trim();
            if (cause != null && (cause.length() < 3 || cause.length() > 120)) throw new BadRequestException("COMPARE_CAUSE", "Nom de l'écart : 3 à 120 lettres.");
            jdbc.update("""
                    insert into month_compare (org_id, month, kind, pot_id, project_id, excel_amount, hydra_amount, cause, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (org_id, month, kind, (coalesce(pot_id, project_id)))
                    do update set excel_amount = excluded.excel_amount, hydra_amount = excluded.hydra_amount, cause = excluded.cause, updated_by = excluded.created_by, updated_at = now()
                    """, me.getOrgId(), month, line.kind(), site ? null : line.refId(), site ? line.refId() : null, t.excel(), line.hydra(), cause, me.getId());
        }
        audit.log("MONTH_COMPARED", "organization", me.getOrgId(), "{\"month\":\"" + month + "\",\"lines\":" + r.lines().size() + "}");
        return page(me, month);
    }

    static String kind(String code) {
        return switch (code) {
            case "POT_IN" -> "Entrées";
            case "POT_OUT" -> "Sorties";
            case "POT_END" -> "Solde fin";
            default -> "Payé pour le chantier";
        };
    }

    /** The totals are those of the whole company: who sees only some chantiers does not read them here. */
    boolean seesAll(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject(
                "select not exists (select 1 from project p where p.org_id = ? and not hydra_sees_project(p.id, ?, 'CASH_READ'))", Boolean.class, me.getOrgId(), me.getId()));
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
