package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.ledger.ReversedPair;
import tn.hydra.common.ExcelTable;
import tn.hydra.check.CheckMonth;
import tn.hydra.period.MonthChecks.Check;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.6 (D146, `44` §6.3, `39` §9.1-3, docs/modules/tresorerie.md T21–T22): « Valider le mois » on one page — what blocks,
 * what deserves a look, the money of each box and account, and everything done alone or against a control. The Excel
 * pack holds the same, plus the movements, for the external accountant.
 */
@Service
public class MonthReviewService {

    private static final int SHOWN = 50;

    /** closing = opening + in − out, from the same view as every balance (cash_pot_leg). */
    public record Pot(UUID id, String name, String type, BigDecimal opening, BigDecimal in, BigDecimal out, BigDecimal closing) {}

    /** One act of a person who went past a control: the gérant alone, a forced step, a re-opened month. */
    public record Override(Instant at, String person, String kind, String subject, BigDecimal amount, String reason) {}

    /** proofs (T38 S3): the picture of « Deux preuves » taken at the close; empty before it. overrides: the last 50 ({@code overrideCount} = all), for the whole company only. */
    public record MonthReview(PeriodCloseService.MonthState state, boolean canForce, List<Check> blocks, List<Check> warnings,
                              List<Pot> pots, List<Override> overrides, long overrideCount, List<CheckMonth.Row> proofs, Missing missing) {}

    /** T42 (MB9): the list of the day the month was closed, and why it was closed anyway. Null: nothing was missing, or the month is open. */
    public record Missing(List<String> lines, String reason) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PeriodCloseService periods;
    private final MonthChecks checks;
    private final CheckMonth proofs;
    private final MonthCompare compare;

    public MonthReviewService(JdbcTemplate jdbc, AppUserRepository users, PeriodCloseService periods, MonthChecks checks, CheckMonth proofs, MonthCompare compare) {
        this.compare = compare;
        this.proofs = proofs;
        this.jdbc = jdbc;
        this.users = users;
        this.periods = periods;
        this.checks = checks;
    }

    public MonthReview review(Authentication auth, String rawMonth, UUID projectId) {
        AppUser me = me(auth);
        LocalDate month = PeriodCloseService.month(rawMonth);
        PeriodCloseService.MonthState state = periods.state(auth, month, projectId);   // checks that I see the chantier
        List<Override> overrides = projectId == null ? overrides(me, month) : List.of();
        return new MonthReview(state, Boolean.TRUE.equals(me.getIsOwner()),
                checks.blocking(me, month, projectId), checks.warnings(me, month, projectId),
                pots(me, month, projectId), overrides.stream().limit(SHOWN).toList(), overrides.size(),
                projectId == null && state.closed() ? proofs.taken(me, month) : List.of(),
                state.closed() ? missing(me, month, projectId) : null);
    }

    private Missing missing(AppUser me, LocalDate month, UUID projectId) {
        return jdbc.queryForList("""
                select e.details::text from period_close c join event_log e on e.org_id = c.org_id and e.entity_type = 'period_close' and e.entity_id = c.id and e.action = 'PERIOD_CLOSED'
                 where c.org_id = ? and c.month = ? and c.reopened_at is null and (c.project_id is null or c.project_id = ?::uuid) order by c.project_id nulls first limit 1
                """, String.class, me.getOrgId(), month, projectId).stream().map(d -> {
            var node = new tools.jackson.databind.ObjectMapper().readTree(d);
            List<String> lines = new ArrayList<>();
            node.path("missing").forEach(x -> lines.add(x.asString()));
            return lines.isEmpty() ? null : new Missing(lines, reason(d));
        }).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    public byte[] export(Authentication auth, String rawMonth, UUID projectId) {
        AppUser me = me(auth);
        LocalDate month = PeriodCloseService.month(rawMonth);
        PeriodCloseService.MonthState state = periods.state(auth, month, projectId);
        Map<String, ExcelTable.Table> sheets = new LinkedHashMap<>();
        List<Object[]> controls = new ArrayList<>();
        controls.add(new Object[] {"Mois", state.label(), ""});
        controls.add(new Object[] {"État", state.closed() ? "Clôturé par " + state.closedBy() : "Ouvert", ""});
        for (Check c : checks.blocking(me, month, projectId)) {
            controls.add(new Object[] {"Bloquant", c.message(), BigDecimal.valueOf(c.count())});
        }
        for (Check c : checks.warnings(me, month, projectId)) {
            controls.add(new Object[] {"À regarder", c.message(), BigDecimal.valueOf(c.count())});
        }
        Missing at = state.closed() ? missing(me, month, projectId) : null;
        if (at != null) for (String line : at.lines()) controls.add(new Object[] {"Manquait à la clôture", line, ""});
        if (at != null && at.reason() != null) controls.add(new Object[] {"Motif de la clôture", at.reason(), ""});
        sheets.put("Contrôles", new ExcelTable.Table(new String[] {"Type", "Détail", "Nombre"}, controls));
        sheets.put("Caisses et banques", new ExcelTable.Table(new String[] {"Caisse ou compte", "Solde début", "Entrées", "Sorties", "Solde fin"},
                pots(me, month, projectId).stream().map(p -> new Object[] {p.name(), p.opening(), p.in(), p.out(), p.closing()}).toList()));
        MonthCompare.Page typed = projectId == null && compare.seesAll(me) ? compare.page(me, month) : null;
        if (typed != null && typed.typed() > 0) {
            sheets.put("HYDRA et Excel", new ExcelTable.Table(new String[] {"Ligne", "Total", "HYDRA", "Votre Excel", "Écart", "Nom de l'écart"},
                    typed.lines().stream().filter(l -> l.excel() != null).map(l -> new Object[] {l.name(), MonthCompare.kind(l.kind()), l.hydra(), l.excel(), l.gap(), l.cause()}).toList()));
        }
        if (projectId == null && state.closed()) {
            sheets.put("Deux preuves", new ExcelTable.Table(new String[] {"Contrôle", "Lignes regardées", "Écarts ouverts", "Écarts acceptés", "Total des écarts ouverts"},
                    proofs.taken(me, month).stream().map(r -> new Object[] {r.question(), BigDecimal.valueOf(r.lines()), BigDecimal.valueOf(r.open()),
                            BigDecimal.valueOf(r.accepted()), r.gap()}).toList()));
        }
        if (projectId == null) {
            sheets.put("Dérogations", new ExcelTable.Table(new String[] {"Date", "Personne", "Acte", "Objet", "Montant", "Motif"},
                    overrides(me, month).stream().map(o -> new Object[] {o.at().atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
                            o.person(), o.kind(), o.subject(), o.amount(), o.reason()}).toList()));
        }
        sheets.put("Opérations", new ExcelTable.Table(new String[] {"Date", "N°", "Libellé", "De", "Vers", "Chantier", "Tiers",
                "Type d'argent", "Montant", "État"}, movements(me, month, projectId)));
        return ExcelTable.write(sheets);
    }

    private List<Pot> pots(AppUser me, LocalDate month, UUID projectId) {
        LocalDate next = month.plusMonths(1);
        return jdbc.query("with undone as " + ReversedPair.OF_ONE_MONTH + """
                select p.id, p.name, p.type,
                       coalesce(sum(l.signed_amount) filter (where l.movement_date < ?), 0) as opening,
                       coalesce(sum(l.signed_amount) filter (where l.movement_date >= ? and l.signed_amount > 0 and l.movement_id not in (select * from undone)), 0) as money_in,
                       coalesce(-sum(l.signed_amount) filter (where l.movement_date >= ? and l.signed_amount < 0 and l.movement_id not in (select * from undone)), 0) as money_out,
                       coalesce(sum(l.signed_amount), 0) as closing
                  from cash_pot p left join cash_pot_leg l on l.pot_id = p.id and l.movement_date < ?
                 where p.org_id = ? and (?::uuid is null or p.project_id = ?::uuid)
                 group by p.id, p.name, p.type
                having p.active or coalesce(sum(l.signed_amount), 0) <> 0 or count(l.*) filter (where l.movement_date >= ?) > 0
                 order by p.type, p.name
                """, (rs, i) -> new Pot(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("type"),
                rs.getBigDecimal("opening"), rs.getBigDecimal("money_in"), rs.getBigDecimal("money_out"), rs.getBigDecimal("closing")),
                me.getOrgId(), month, month, month, next, me.getOrgId(), projectId, projectId, month);
    }

    private List<Object[]> movements(AppUser me, LocalDate month, UUID projectId) {
        return jdbc.query("""
                select m.movement_date, m.number, m.label, f.name as from_name, t.name as to_name, p.name as project_name,
                       y.name as party_name, m.money_kind, m.amount, m.status
                  from cash_movement m
                  left join cash_pot f on f.id = m.from_pot_id left join cash_pot t on t.id = m.to_pot_id
                  left join project p on p.id = m.project_id left join party y on y.id = m.party_id
                 where m.org_id = ? and m.movement_date >= ? and m.movement_date < ? and m.status <> 'DRAFT'
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                 order by m.movement_date, m.number limit 50000
                """, (rs, i) -> new Object[] {rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getString(6), rs.getString(7), kind(rs.getString(8)), rs.getBigDecimal(9), status(rs.getString(10))},
                me.getOrgId(), month, month.plusMonths(1), projectId, projectId);
    }

    /** From the log, which nobody can edit: what was done in the month, whatever the date of the document. */
    private List<Override> overrides(AppUser me, LocalDate month) {
        return jdbc.query("""
                select e.created_at, u.full_name, e.action, e.details,
                       coalesce(m.number || coalesce(' — ' || m.label, ''), m.label, po.reference, y.name, bp.name, gp.name,
                                to_char(pc.month, 'MM/YYYY'), au.full_name, '') as subject,
                       coalesce(m.amount, g.amount) as amount
                  from event_log e
                  left join app_user u on u.id = e.user_id
                  left join process_step_instance si on e.entity_type = 'process_step_instance' and si.id = e.entity_id
                  left join process_instance pi on pi.id = si.instance_id
                  left join cash_movement m on m.org_id = e.org_id
                        and m.id = case when e.entity_type = 'cash_movement' then e.entity_id
                                        when pi.subject_type = 'CASH_MOVEMENT' then pi.subject_id end
                  left join purchase_order po on pi.subject_type = 'PURCHASE_ORDER' and po.id = pi.subject_id
                  left join party y on e.entity_type = 'party' and y.id = e.entity_id
                  left join bank_statement bs on e.entity_type = 'bank_statement' and bs.id = e.entity_id
                  left join cash_pot bp on bp.id = case when e.entity_type = 'cash_pot' then e.entity_id else bs.pot_id end
                  left join cash_gap g on e.entity_type = 'cash_gap' and g.id = e.entity_id
                  left join cash_pot gp on gp.id = g.pot_id
                  left join period_close pc on e.entity_type = 'period_close' and pc.id = e.entity_id
                  left join app_user au on e.entity_type = 'app_user' and au.id = e.entity_id
                 where e.org_id = ? and e.created_at >= ?::date and e.created_at < ?::date
                   and (e.action in ('STEP_OWNER_OVERRIDE', 'PERIOD_REOPENED', 'TOXIC_PAIR_OVERRIDDEN')
                     or e.action = 'CASH_MOVEMENT_POSTED' and (jsonb_exists(e.details, 'ownPost') or jsonb_exists(e.details, 'force'))
                     or e.action = 'CASH_POT_HOLDER_SET' and jsonb_exists(e.details, 'withoutCount')
                     or e.action = 'BANK_STATEMENT_IMPORTED' and jsonb_exists(e.details, 'forced')
                     or e.action = 'CASH_GAP_DECIDED' and jsonb_exists(e.details, 'ownBox')
                     or e.action = 'PARTY_RIB_APPROVED' and e.details ->> 'ownRequest' = 'true'
                     or e.action = 'PERIOD_CLOSED' and jsonb_exists(e.details, 'reason'))
                 order by e.created_at desc, e.id desc limit 5000
                """, (rs, i) -> {
            Timestamp at = rs.getTimestamp("created_at");
            String details = rs.getString("details");
            return new Override(at.toInstant(), rs.getString("full_name"), label(rs.getString("action"), details),
                    rs.getString("subject"), rs.getBigDecimal("amount"), reason(details));
        }, me.getOrgId(), month, month.plusMonths(1));
    }

    private static String label(String action, String details) {
        return switch (action) {
            case "STEP_OWNER_OVERRIDE" -> details != null && details.contains("\"ownRequest\"")
                    ? "A validé sa propre demande" : "A validé seul à la place des valideurs";
            case "CASH_MOVEMENT_POSTED" -> "A validé sa propre opération";
            case "CASH_POT_HOLDER_SET" -> "Caisse remise sans comptage";
            case "BANK_STATEMENT_IMPORTED" -> "Relevé bancaire importé malgré un écart de solde";
            case "CASH_GAP_DECIDED" -> "A décidé de l'écart de sa propre caisse";
            case "PARTY_RIB_APPROVED" -> "A validé le RIB qu'il avait proposé";
            case "PERIOD_CLOSED" -> "Mois clôturé malgré un contrôle";
            case "PERIOD_REOPENED" -> "Mois rouvert";
            case "TOXIC_PAIR_OVERRIDDEN" -> "Rôles incompatibles donnés à une personne";
            default -> action;
        };
    }

    private static String reason(String details) {
        if (details == null) return null;
        try {
            var node = new tools.jackson.databind.ObjectMapper().readTree(details);
            for (String key : List.of("reason", "note")) {
                if (node.hasNonNull(key)) return node.get(key).asString();
            }
            return null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String kind(String code) {
        try {
            return code == null ? "" : tn.hydra.cash.MoneyKind.valueOf(code).label();
        } catch (IllegalArgumentException e) {
            return code;
        }
    }

    private static String status(String s) {
        return switch (s) {
            case "POSTED" -> "Validé";
            case "IN_TRANSIT" -> "En transit";
            case "VOID" -> "Annulé";
            default -> s;
        };
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
