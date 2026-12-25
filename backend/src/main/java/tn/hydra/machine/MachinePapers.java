package tn.hydra.machine;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** T171 (docs/modules/field/engins.md EN6, EN8): an invoice or a cash payment names a machine; the hours of the renter are read against the sheets of the day. */
@Service
public class MachinePapers {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public enum Kind {
        FACTURE("INVOICE_READ", "INVOICE_WRITE", "facture_id"), MOVEMENT("CASH_READ", "COST_ASSIGN", "movement_id");
        final String read, write, column;
        Kind(String read, String write, String column) { this.read = read; this.write = write; this.column = column; }
    }

    /** amount: the part of this machine before tax, null = the whole paper. hours, from, to: what the renter counts. */
    public record Line(UUID machineId, String what, BigDecimal hours, LocalDate from, LocalDate to, BigDecimal amount) {}

    /** sheets: the hours of the sheets for the same days, less what another invoice already counts. gap: invoiced and not on the sheets, null when it is not asked. */
    public record Named(UUID machineId, String name, String what, BigDecimal hours, LocalDate from, LocalDate to, BigDecimal amount, BigDecimal sheets, BigDecimal gap) {}

    public record Choice(UUID id, String name, boolean hiredHere) {}

    /** frozen: the invoice is validated, its hours do not change. */
    public record Card(List<Named> lines, List<Choice> machines, boolean canWrite, boolean frozen) {}

    /** total: before tax, what the parts are compared with; null when it is not known yet. */
    private record Paper(UUID project, boolean everySite, UUID supplier, String status, BigDecimal total) {}

    private final JdbcTemplate jdbc;
    private final ControlRules rules;
    private final EventLogService audit;

    public MachinePapers(JdbcTemplate jdbc, ControlRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Card card(AppUser me, Kind kind, UUID id) {
        Paper p = paper(me, kind, id, kind.read);
        List<Choice> machines = jdbc.query("""
                select id, name, coalesce(supplier_id = ?::uuid, false) from site_resource
                 where org_id = ? and kind = 'MACHINE' and archived_at is null order by 3 desc, lower(name)
                """, (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)), p.supplier(), me.getOrgId());
        return new Card(named(me, kind, id, p), machines, sees(me, p.project(), kind.write) && living(kind, p), kind == Kind.FACTURE && "VALIDATED".equals(p.status()));
    }

    /** The whole answer each time. An empty list = no machine. */
    @Transactional
    public Card name(AppUser me, Kind kind, UUID id, List<Line> asked) {
        jdbc.queryForList(kind == Kind.FACTURE ? "select id from facture where id = ? and org_id = ? for update" : "select id from cash_movement where id = ? and org_id = ? for update", id, me.getOrgId());
        Paper p = paper(me, kind, id, kind.write);
        if (!living(kind, p)) throw new BusinessRuleException("MACHINE_PAPER_CLOSED", "Ce papier est annulé, ou il paie une facture : nommez l'engin sur la facture.");
        List<Line> lines = asked == null ? List.of() : asked;
        if (lines.size() > 30) throw new BadRequestException("MACHINE_LINES", "30 engins au maximum sur un papier.");
        if (lines.stream().map(Line::machineId).distinct().count() != lines.size()) throw new BadRequestException("MACHINE_TWICE", "Le même engin est écrit deux fois.");
        BigDecimal parts = BigDecimal.ZERO;
        for (Line l : lines) {
            check(me, l, lines.size() > 1);
            if (l.amount() != null) parts = parts.add(l.amount());
        }
        if (p.total() != null && parts.compareTo(p.total()) > 0) throw new BusinessRuleException("MACHINE_PARTS", "Les parts des engins dépassent le montant hors taxe du papier.");
        List<Named> before = named(me, kind, id, p);
        if ("VALIDATED".equals(p.status()) && !hours(before.stream().map(n -> new Line(n.machineId(), null, n.hours(), n.from(), n.to(), null)).toList()).equals(hours(lines))) {
            throw new BusinessRuleException("MACHINE_HOURS_FROZEN", "Cette facture est validée : ses heures ne changent plus. Annulez-la, puis écrivez-la de nouveau.");
        }
        jdbc.update("delete from machine_paper where org_id = ? and " + kind.column + " = ?", me.getOrgId(), id);
        for (Line l : lines) {
            jdbc.update("insert into machine_paper (org_id, resource_id, " + kind.column + ", what, hours, from_day, to_day, amount, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), l.machineId(), id, l.what(), l.hours(), date(l.from()), date(l.to()), l.amount(), me.getId());
        }
        audit.log("MACHINE_NAMED", kind == Kind.FACTURE ? "facture" : "cash_movement", id, "{\"machines\":" + lines.size() + "}");
        return card(me, kind, id);
    }

    /** Before the validation of an invoice, and inside it (InvoiceMonth). */
    @Transactional(readOnly = true)
    public List<Found> found(AppUser me, UUID factureId) {
        Paper p = read(me, Kind.FACTURE, factureId);
        if (p == null) return List.of();
        List<Found> out = new ArrayList<>();
        List<Named> lines = named(me, Kind.FACTURE, factureId, p);
        BigDecimal limit = rules.limit(me.getOrgId(), Control.MACHINE_HOURS);
        for (Named n : lines) {
            if (n.gap() == null || n.gap().compareTo(limit) <= 0) continue;
            int down = jdbc.queryForObject("""
                    select coalesce(sum(greatest(0, least(coalesce(repaired_on, ?::date + 1), ?::date + 1) - greatest(started_on, ?::date))), 0)
                      from machine_breakdown where org_id = ? and resource_id = ?
                    """, Integer.class, date(n.to()), date(n.to()), date(n.from()), me.getOrgId(), n.machineId());
            out.add(new Found(Control.MACHINE_HOURS, null, n.name() + " : " + number(n.hours()) + " h facturées, " + number(n.sheets()) + " h sur les fiches du " + n.from().format(DAY) + " au "
                    + n.to().format(DAY) + ". " + number(n.gap()) + " h à expliquer." + (down > 0 ? " L'engin a été en panne " + down + (down > 1 ? " jours" : " jour") + " sur cette période." : "")));
        }
        if (lines.isEmpty() && p.supplier() != null) {
            List<String> hired = jdbc.queryForList("select name from site_resource where org_id = ? and supplier_id = ? and origin = 'HIRED' and archived_at is null order by name limit 4", String.class,
                    me.getOrgId(), p.supplier());
            if (!hired.isEmpty()) out.add(new Found(Control.MACHINE_NOT_NAMED, null, "Ce fournisseur vous loue " + String.join(", ", hired) + ". Dites quel engin est sur la facture et combien d'heures."));
        }
        return out;
    }

    private List<Named> named(AppUser me, Kind kind, UUID id, Paper p) {
        List<Named> lines = jdbc.query("select m.resource_id, r.name, m.what, m.hours, m.from_day, m.to_day, m.amount from machine_paper m join site_resource r on r.id = m.resource_id where m.org_id = ? and m."
                        + kind.column + " = ? order by lower(r.name)",
                (rs, i) -> new Named(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getObject(5, LocalDate.class), rs.getObject(6, LocalDate.class), rs.getBigDecimal(7), null, null),
                me.getOrgId(), id);
        return lines.stream().map(n -> {
            if (n.hours() == null || kind != Kind.FACTURE) return n;
            BigDecimal sheets = jdbc.queryForObject("""
                    select coalesce((select sum(l.quantity * l.hours) from site_day_line l join site_day d on d.id = l.day_id
                                      where l.org_id = ? and l.resource_id = ? and d.day between ? and ? and (? or d.project_id = ?)), 0)
                         - coalesce((select sum(m.hours) from machine_paper m join facture f on f.id = m.facture_id
                                      where m.org_id = ? and m.resource_id = ? and f.id <> ? and f.status <> 'CANCELLED' and m.from_day <= ? and m.to_day >= ? and (? or f.project_id = ?)), 0)
                    """, BigDecimal.class, me.getOrgId(), n.machineId(), date(n.from()), date(n.to()), p.everySite(), p.project(),
                    me.getOrgId(), n.machineId(), id, date(n.to()), date(n.from()), p.everySite(), p.project()).max(BigDecimal.ZERO);
            return new Named(n.machineId(), n.name(), n.what(), n.hours(), n.from(), n.to(), n.amount(), sheets, n.hours().subtract(sheets).max(BigDecimal.ZERO));
        }).toList();
    }

    private void check(AppUser me, Line l, boolean several) {
        if (l.machineId() == null || jdbc.queryForList("select 1 from site_resource where id = ? and org_id = ? and kind = 'MACHINE'", l.machineId(), me.getOrgId()).isEmpty()) {
            throw new BadRequestException("MACHINE_REQUIRED", "Choisissez l'engin dans la liste.");
        }
        if (l.what() == null || !List.of("RENT", "REPAIR", "FUEL", "OTHER").contains(l.what())) throw new BadRequestException("MACHINE_WHAT", "Dites pour quoi : location, réparation, carburant ou autre.");
        if (l.hours() != null && (l.hours().signum() <= 0 || l.hours().compareTo(BigDecimal.valueOf(100_000)) > 0 || l.hours().stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("MACHINE_HOURS", "Les heures sont un nombre plus grand que zéro.");
        }
        if ((l.hours() == null) != (l.from() == null) || (l.hours() == null) != (l.to() == null)) throw new BadRequestException("MACHINE_PERIOD", "Avec des heures, dites du quel jour au quel jour.");
        if (l.from() != null && (l.to().isBefore(l.from()) || l.from().plusDays(366).isBefore(l.to()))) throw new BadRequestException("MACHINE_PERIOD", "Le dernier jour est après le premier, un an au plus.");
        if (several && l.amount() == null) throw new BadRequestException("MACHINE_PART", "Avec plusieurs engins, dites la part de chacun, hors taxe.");
        if (l.amount() != null && (l.amount().signum() <= 0 || l.amount().stripTrailingZeros().scale() > 3)) throw new BadRequestException("MACHINE_PART", "La part est un montant en TND plus grand que zéro.");
    }

    private Paper paper(AppUser me, Kind kind, UUID id, String right) {
        Paper p = read(me, kind, id);
        if (p == null || !sees(me, p.project(), right)) throw new ResourceNotFoundException("PAPER_NOT_FOUND", "Papier introuvable.");
        return p;
    }

    private Paper read(AppUser me, Kind kind, UUID id) {
        String sql = kind == Kind.FACTURE ? """
                select f.project_id, p.kind = 'SIEGE', f.supplier_party_id, f.status, coalesce(f.amount_ht, f.amount_ttc - f.amount_tva, f.amount_ttc)
                  from facture f join project p on p.id = f.project_id where f.id = ? and f.org_id = ?
                """ : """
                select p.id, p.kind = 'SIEGE', m.party_id, m.status, hydra_movement_own_cost(m.id, m.amount)
                  from cash_movement m join project p on p.id = coalesce(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), (select s.id from project s where s.org_id = m.org_id and s.kind = 'SIEGE' limit 1))
                 where m.id = ? and m.org_id = ? and m.movement_type = 'OUT' and m.reverses_id is null
                """;
        return jdbc.query(sql, (rs, i) -> new Paper(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5)), id, me.getOrgId()).stream().findFirst().orElse(null);
    }

    /** A payment of an invoice has no cost of its own: the invoice carries the machine. */
    private static boolean living(Kind kind, Paper p) {
        return kind == Kind.FACTURE ? !"CANCELLED".equals(p.status()) : !"VOID".equals(p.status()) && p.total() != null && p.total().signum() > 0;
    }

    private boolean sees(AppUser me, UUID project, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, project, me.getId(), right));
    }

    private record Hours(UUID machine, BigDecimal hours, LocalDate from, LocalDate to) {}

    private static java.util.Set<Hours> hours(List<Line> lines) {
        return lines.stream().filter(l -> l.hours() != null).map(l -> new Hours(l.machineId(), l.hours().setScale(2, RoundingMode.HALF_UP), l.from(), l.to())).filter(Objects::nonNull)
                .collect(java.util.stream.Collectors.toSet());
    }

    private static Date date(LocalDate d) { return d == null ? null : Date.valueOf(d); }

    private static String number(BigDecimal n) { return n.stripTrailingZeros().toPlainString().replace('.', ','); }
}
