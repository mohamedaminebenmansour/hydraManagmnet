package tn.hydra.dossier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.check.Check;
import tn.hydra.common.ExcelTable;
import tn.hydra.dossier.DossierLinks.Kind;
import tn.hydra.guard.Control;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T159 (docs/modules/cash/dossier.md DO8, DO9) « À regarder ce mois »: four questions on one month. Reads only; it accuses nobody. */
@Service
public class MonthToSee {

    /** group: ALONE, NO_PAPER, LIMIT or CORRECTED. kind and id: the dossier to open, null for a rule. */
    public record Line(String group, LocalDateTime at, String title, String detail, String who, String project, BigDecimal amount, Kind kind, UUID id) {}

    /** paid: every payment of the month this person sees, to weigh the lines. */
    public record Page(String month, List<Line> lines, int payments, BigDecimal paid) {}

    private static final String PAID = """
             from cash_movement m left join party t on t.id = m.party_id left join project p on p.id = m.project_id left join app_user u on u.id = coalesce(m.posted_by, m.created_by)
            where m.org_id = ? and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null and m.movement_date >= ? and m.movement_date < ?
              and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
              and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
            """;

    private static final Map<String, String> MODES = Map.of("OFF", "rien", "WARN", "prévient", "REASON", "demande un motif", "BLOCK", "bloque");

    private final JdbcTemplate jdbc;
    private final DossierQuery people;
    private final CircuitChanges circuits;
    private final Map<String, String> questions;

    public MonthToSee(JdbcTemplate jdbc, DossierQuery people, CircuitChanges circuits, List<Check> checks) {
        this.circuits = circuits;
        this.jdbc = jdbc;
        this.people = people;
        this.questions = checks.stream().collect(Collectors.toMap(Check::code, Check::question));
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, LocalDate first) {
        AppUser me = people.me(auth);
        Date from = Date.valueOf(first), to = Date.valueOf(first.plusMonths(1));
        List<Line> out = new ArrayList<>();
        alone(me, from, to, out);
        noPaper(me, from, to, out);
        limits(me, from, to, out);
        corrected(me, from, to, out);
        return jdbc.queryForObject("select count(*), coalesce(sum(m.amount), 0)" + PAID, (rs, i) -> new Page(first.toString().substring(0, 7), out, rs.getInt(1), rs.getBigDecimal(2)),
                me.getOrgId(), from, to, me.getId());
    }

    /** Typed and validated by the same person, and nobody else in between. */
    private void alone(AppUser me, Date from, Date to, List<Line> out) {
        jdbc.query("select m.id, coalesce(m.posted_at, m.created_at) at time zone 'Africa/Tunis', concat_ws(' ', 'Paiement', m.number), concat_ws(' — ', t.name, m.label), coalesce(u.full_name, u.email), p.name, m.amount" + PAID + """
                 and m.posted_by = m.created_by
                 and not exists (select 1 from process_step_instance s where s.instance_id = m.process_instance_id and s.completed_by is not null and s.completed_by <> m.created_by)
                 and not exists (select 1 from process_step_approval a join process_step_instance s on s.id = a.step_instance_id where s.instance_id = m.process_instance_id and a.user_id <> m.created_by)
               order by m.amount desc
                """, rs -> { out.add(line("ALONE", rs, "Saisi et validé par la même personne", Kind.PAYMENT)); }, me.getOrgId(), from, to, me.getId());
        jdbc.query("""
                select f.id, l.at at time zone 'Africa/Tunis', concat_ws(' ', 'Facture', f.reference), t.name, coalesce(u.full_name, u.email), p.name, f.amount_ttc
                  from facture f join lateral (select max(c.occurred_at) as at, (array_agg(c.user_id order by c.id desc))[1] as who from change_log c
                                                where c.org_id = f.org_id and c.table_name = 'facture' and c.row_id = f.id::text and c.op = 'UPDATE' and c.after ->> 'status' = 'VALIDATED') l on l.who = f.created_by
                  left join party t on t.id = f.supplier_party_id left join project p on p.id = f.project_id left join app_user u on u.id = l.who
                 where f.org_id = ? and f.status = 'VALIDATED' and l.at >= ?::timestamp at time zone 'Africa/Tunis' and l.at < ?::timestamp at time zone 'Africa/Tunis' and hydra_sees_project(f.project_id, ?, 'INVOICE_READ')
                 order by f.amount_ttc desc
                """, rs -> { out.add(line("ALONE", rs, "Saisie et validée par la même personne", Kind.INVOICE)); }, me.getOrgId(), from, to, me.getId());
        jdbc.query("""
                select a.id, a.validated_at at time zone 'Africa/Tunis', 'Attachement n° ' || a.number || ', ' || c.reference, t.name, coalesce(u.full_name, u.email), p.name, null::numeric
                  from sub_attachment a join sub_contract c on c.id = a.contract_id join party t on t.id = c.party_id join project p on p.id = c.project_id join app_user u on u.id = a.validated_by
                 where a.org_id = ? and a.status = 'VALIDATED' and a.archived_at is null and not a.opening and a.validated_by = a.created_by
                   and a.validated_at >= ?::timestamp at time zone 'Africa/Tunis' and a.validated_at < ?::timestamp at time zone 'Africa/Tunis' and hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_READ')
                 order by a.validated_at desc
                """, rs -> { out.add(line("ALONE", rs, "Préparé et validé par la même personne", Kind.ATTACHMENT)); }, me.getOrgId(), from, to, me.getId());
    }

    private void noPaper(AppUser me, Date from, Date to, List<Line> out) {
        jdbc.query("select m.id, coalesce(m.posted_at, m.created_at) at time zone 'Africa/Tunis', concat_ws(' ', 'Paiement', m.number), concat_ws(' — ', t.name, m.label), coalesce(u.full_name, u.email), p.name, m.amount,"
                + " (select s.reason from payment_source s where s.movement_id = m.id)" + PAID
                + " and m.document_id is null and exists (select 1 from payment_source s where s.movement_id = m.id and s.source in ('NONE', 'REASON')) order by m.amount desc", rs -> {
            String reason = rs.getString(8);
            out.add(line("NO_PAPER", rs, reason == null ? "Aucun papier, aucune raison" : "Sans papier : « " + reason + " »", Kind.PAYMENT));
        }, me.getOrgId(), from, to, me.getId());
    }

    /** The rules that decide who may pay how much, and what HYDRA asks. The history of the company keeps all the others. */
    private void limits(AppUser me, Date from, Date to, List<Line> out) {
        record Change(LocalDateTime at, String table, String op, String name, String who, String key, String before, String after) {}
        List<Change> all = jdbc.query("""
                select l.occurred_at at time zone 'Africa/Tunis', l.table_name, l.op,
                       case l.table_name when 'control_rule' then coalesce(l.after ->> 'code', (select c.code from control_rule c where c.id::text = l.row_id))
                                         when 'check_setting' then coalesce(l.after ->> 'code', (select c.code from check_setting c where c.id::text = l.row_id)) end,
                       coalesce(u.full_name, u.email), k.key, l.before ->> k.key, l.after ->> k.key
                  from change_log l join app_user u on u.id = l.user_id
                  cross join lateral jsonb_object_keys(coalesce(l.after, '{}'::jsonb)) k(key)
                 where l.org_id = ? and l.occurred_at >= ?::timestamp at time zone 'Africa/Tunis' and l.occurred_at < ?::timestamp at time zone 'Africa/Tunis'
                   and ((l.table_name = 'control_rule' and k.key in ('mode', 'limit_value', 'from_amount')) or (l.table_name = 'check_setting' and k.key in ('limit_tnd', 'active'))
                     or (l.op = 'UPDATE' and l.table_name = 'company_profile' and k.key in ('cash_self_post_limit', 'partner_transfer_limit', 'cash_gap_tolerance', 'cash_small_gap_total', 'bank_create_control')))
                 order by l.id desc
                """, (rs, i) -> new Change(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8)),
                me.getOrgId(), from, to);
        Map<String, String> roles = new java.util.HashMap<>();
        jdbc.query("select code, label from role where org_id is null or org_id = ? order by org_id nulls first", rs -> { roles.put(rs.getString(1), rs.getString(2)); }, me.getOrgId());
        List<Line> said = new ArrayList<>(circuits.of(me.getOrgId(), from, to, roles));
        for (Change c : all) {
            if (c.before() == null && c.after() == null) continue;                            // an empty field of a new line says nothing
            String title = switch (c.table()) {
                case "control_rule" -> "Contrôle « " + control(c.name()) + " »";
                case "check_setting" -> "Deux preuves : " + questions.getOrDefault(c.name(), c.name());
                default -> switch (c.key()) {
                    case "partner_transfer_limit" -> "Virement à un associé sans le gérant";
                    case "cash_gap_tolerance" -> "Écart de caisse accepté sans décision";
                    case "cash_small_gap_total" -> "Total des petits manques acceptés en 30 jours";
                    case "bank_create_control" -> "Opération créée depuis la banque";
                    default -> "Montant qu'on peut comptabiliser seul";
                };
            };
            String what = switch (c.key()) {
                case "mode" -> "Ce que fait HYDRA";
                case "from_amount" -> "À partir de";
                case "active" -> "Actif";
                case "bank_create_control" -> "Contrôle";
                default -> "Limite";
            };
            String before = c.before() == null ? "INSERT".equals(c.op()) ? "" : "aucune → " : value(c.key(), c.before()) + " → ";
            said.add(new Line("LIMIT", c.at(), title, what + " : " + before + value(c.key(), c.after()), c.who(), null, null, null, null));
        }
        said.stream().sorted(java.util.Comparator.comparing(Line::at).reversed()).forEach(out::add);
    }

    private void corrected(AppUser me, Date from, Date to, List<Line> out) {
        jdbc.query("""
                select m.id, r.created_at at time zone 'Africa/Tunis', concat_ws(' ', case m.movement_type when 'OUT' then 'Paiement' when 'IN' then 'Entrée' else 'Transfert' end, m.number),
                       concat_ws(' — ', t.name, coalesce(nullif(trim(r.note), ''), r.label)), coalesce(u.full_name, u.email), p.name, m.amount
                  from cash_movement r join cash_movement m on m.id = r.reverses_id left join party t on t.id = m.party_id left join project p on p.id = m.project_id left join app_user u on u.id = r.created_by
                 where r.org_id = ? and r.status = 'POSTED' and r.created_at >= ?::timestamp at time zone 'Africa/Tunis' and r.created_at < ?::timestamp at time zone 'Africa/Tunis'
                   and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) order by r.created_at desc
                """, rs -> { out.add(line("CORRECTED", rs, "Annulé par une écriture inverse", Kind.PAYMENT)); }, me.getOrgId(), from, to, me.getId());
        jdbc.query("""
                select b.id, b.cancelled_at at time zone 'Africa/Tunis', concat_ws(' ', 'Livraison', b.reference), concat_ws(' — ', t.name, b.cancel_reason), coalesce(u.full_name, u.email), p.name, null::numeric
                  from bon_livraison b left join party t on t.id = b.supplier_party_id left join project p on p.id = b.project_id left join app_user u on u.id = b.cancelled_by
                 where b.org_id = ? and b.cancelled_at >= ?::timestamp at time zone 'Africa/Tunis' and b.cancelled_at < ?::timestamp at time zone 'Africa/Tunis' and hydra_sees_project(b.project_id, ?, 'STOCK_VIEW')
                 order by b.cancelled_at desc
                """, rs -> { out.add(line("CORRECTED", rs, "Annulée", Kind.DELIVERY)); }, me.getOrgId(), from, to, me.getId());
        jdbc.query("""
                select f.id, l.at at time zone 'Africa/Tunis', concat_ws(' ', 'Facture', f.reference), t.name, coalesce(u.full_name, u.email), p.name, f.amount_ttc
                  from facture f join lateral (select c.occurred_at as at, c.user_id as who from change_log c where c.org_id = f.org_id and c.table_name = 'facture' and c.row_id = f.id::text and c.op = 'UPDATE'
                                                  and c.after ->> 'status' = 'CANCELLED' order by c.id desc limit 1) l on true
                  left join party t on t.id = f.supplier_party_id left join project p on p.id = f.project_id left join app_user u on u.id = l.who
                 where f.org_id = ? and f.status = 'CANCELLED' and l.at >= ?::timestamp at time zone 'Africa/Tunis' and l.at < ?::timestamp at time zone 'Africa/Tunis' and hydra_sees_project(f.project_id, ?, 'INVOICE_READ')
                 order by l.at desc
                """, rs -> { out.add(line("CORRECTED", rs, "Annulée", Kind.INVOICE)); }, me.getOrgId(), from, to, me.getId());
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, LocalDate first) {
        Map<String, String> groups = Map.of("ALONE", "Une seule personne", "NO_PAPER", "Sans papier", "LIMIT", "Limite ou règle changée", "CORRECTED", "Corrigé ou annulé");
        return ExcelTable.write("À regarder", new String[] {"Question", "Le", "Quoi", "Détail", "Qui", "Chantier", "Montant TND"}, page(auth, first).lines().stream()
                .map(l -> new Object[] {groups.get(l.group()), l.at().toLocalDate(), l.title(), l.detail(), l.who(), l.project(), l.amount()}).toList());
    }

    private static Line line(String group, java.sql.ResultSet rs, String said, Kind kind) throws java.sql.SQLException {
        String more = rs.getString(4);
        return new Line(group, rs.getTimestamp(2).toLocalDateTime(), rs.getString(3), said + (more == null || more.isBlank() ? "" : ". " + more), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), kind, rs.getObject(1, UUID.class));
    }

    private static String control(String code) {
        try { return Control.valueOf(code).words(); } catch (IllegalArgumentException | NullPointerException e) { return "ancien contrôle"; }
    }

    private static String value(String key, String v) {
        if (v == null) return "aucune";
        if ("mode".equals(key)) return MODES.getOrDefault(v, v);
        if ("active".equals(key)) return "true".equals(v) ? "oui" : "non";
        if ("bank_create_control".equals(key)) return Map.of("NONE", "aucun", "REVIEW", "une autre personne regarde après", "APPROVAL", "une autre personne valide avant").getOrDefault(v, v);
        java.text.NumberFormat f = java.text.NumberFormat.getInstance(java.util.Locale.FRANCE);
        f.setMaximumFractionDigits(3);
        return f.format(new BigDecimal(v));
    }
}
