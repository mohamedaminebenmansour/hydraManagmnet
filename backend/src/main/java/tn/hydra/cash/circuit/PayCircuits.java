package tn.hydra.cash.circuit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.cash.circuit.PayCircuit.Part;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T156 (docs/modules/cash/demander-un-paiement.md): « Qui valide un paiement », three ready circuits. Writes them as ordinary circuits of the company in the one
 * engine ({@code process_template}); a running request keeps its own steps (D244). No second engine, no second list of approvals.
 */
@Service
public class PayCircuits {

    /** Before 1000, the circuit of HYDRA; after what a company built itself (100 by default), which keeps passing first. */
    private static final int PRIORITY = 900;
    private static final BigDecimal MOST = new BigDecimal("999999999999");

    public record Row(BigDecimal upTo, List<PayCircuit.Step> steps) {}

    public record Model(String code, String label, String help, BigDecimal financeUpTo, BigDecimal ownerAbove, List<Row> rows) {}

    /** own: circuits the company built itself for payments, which pass first. chosen null: the circuit of before. */
    public record Page(String chosen, BigDecimal financeUpTo, BigDecimal ownerAbove, List<Model> models, List<String> own) {}

    /** The payments of the last 30 days, put in the new circuit. ownerNow: those that really asked the gérant. nobody: chantiers where no chef de projet answers. */
    public record Effect(int payments, int finance, int siteAndFinance, int owner, int ownerNow, int nobody, List<Row> rows) {}

    public record Choice(String model, BigDecimal financeUpTo, BigDecimal ownerAbove) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public PayCircuits(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth) {
        UUID org = me(auth).getOrgId();
        List<Model> models = Arrays.stream(PayCircuit.values()).map(m -> new Model(m.name(), m.label, m.help, m.financeUpTo, m.ownerAbove, rows(m, m.financeUpTo, m.ownerAbove))).toList();
        List<String> own = jdbc.queryForList("select name from process_template where org_id = ? and subject_type = 'CASH_PAYMENT' and active and key not like 'PAY\\_%' order by priority",
                String.class, org);
        return jdbc.query("select pay_circuit, pay_finance_upto, pay_owner_above from company_profile where org_id = ?",
                (rs, i) -> new Page(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), models, own), org).stream().findFirst().orElse(new Page(null, null, null, models, own));
    }

    /** DP-D: said before saving, writes nothing. */
    @Transactional(readOnly = true)
    public Effect effect(Authentication auth, Choice c) {
        UUID org = me(auth).getOrgId();
        PayCircuit model = model(c);
        Choice k = checked(model, c);
        int[] n = new int[4];
        jdbc.query("select m.id, case when m.party_id is null then m.amount else (select sum(o.amount) from cash_movement o where o.org_id = m.org_id and o.project_id = m.project_id"
                + " and o.party_id = m.party_id and o.movement_type = 'OUT' and o.status in ('POSTED', 'DRAFT') and o.reverses_id is null and o.created_at <= m.created_at"
                + " and o.movement_date between m.movement_date - " + PayTotal.DAYS + " and m.movement_date + " + PayTotal.DAYS + ") end as total,"
                + " exists (select 1 from process_instance i join process_version_step s on s.version_id = i.version_id where i.id = m.process_instance_id and s.assignee_role = 'OWNER') as asked"
                + " from cash_movement m where m.org_id = ? and m.process_instance_id is not null and m.movement_date > current_date - 30 and " + PayTotal.COUNTS, rs -> {
            n[PayCircuit.part(rs.getBigDecimal(2), k.financeUpTo(), k.ownerAbove()).ordinal()]++;
            if (rs.getBoolean(3)) n[3]++;
        }, org);
        int nobody = model == PayCircuit.SOUPLE ? 0 : jdbc.queryForObject("""
                select count(*) from project p where p.org_id = ? and p.status = 'ACTIF'
                   and not exists (select 1 from app_user u where u.org_id = p.org_id and u.is_active and not u.is_owner and hydra_holds_role(p.id, u.id, 'CHEF_PROJET'))
                """, Integer.class, org);
        return new Effect(n[0] + n[1] + n[2], n[0], n[1], n[2], n[3], nobody, rows(model, k.financeUpTo(), k.ownerAbove()));
    }

    /** model null: back to the circuit of before. */
    @Transactional
    public Page choose(Authentication auth, Choice c) {
        AppUser me = me(auth);
        PayCircuit model = c.model() == null ? null : model(c);
        Choice k = model == null ? new Choice(null, null, null) : checked(model, c);
        // The row of the company is the lock: two people who save at the same moment write one after the other.
        if (jdbc.update("update company_profile set pay_circuit = ?, pay_finance_upto = ?, pay_owner_above = ?, updated_at = now() where org_id = ?",
                k.model(), k.financeUpTo(), k.ownerAbove(), me.getOrgId()) == 0) {
            throw new BusinessRuleException("COMPANY_PROFILE_MISSING", "Complétez d'abord la fiche Entreprise, puis choisissez qui valide les paiements.");
        }
        jdbc.update("update process_template set active = false, updated_at = now() where org_id = ? and key like 'PAY\\_%' and active", me.getOrgId());
        if (model != null) for (Part part : PayCircuit.parts(k.financeUpTo(), k.ownerAbove())) write(me.getOrgId(), model, part, k);
        audit.log("PAY_CIRCUIT_CHOSEN", "company_profile", me.getOrgId(),
                "{\"model\":" + (model == null ? "null" : "\"" + model + "\"") + ",\"financeUpTo\":" + k.financeUpTo() + ",\"ownerAbove\":" + k.ownerAbove() + "}");
        return page(auth);
    }

    /** The smallest part is asked first (priority), so an amount always falls in exactly one circuit. */
    private void write(UUID org, PayCircuit model, Part part, Choice k) {
        BigDecimal max = part == Part.SMALL ? k.financeUpTo() : part == Part.MIDDLE ? k.ownerAbove() : null;
        String name = "Paiement, " + model.label.toLowerCase(java.util.Locale.FRANCE) + (part == Part.SMALL ? ", petit" : part == Part.MIDDLE ? ", moyen" : ", grand");
        UUID id = jdbc.queryForObject("""
                insert into process_template (key, name, org_id, active, subject_type, conditions, priority, way) values (?, ?, ?, true, 'CASH_PAYMENT', ?::jsonb, ?, 'MANUAL')
                on conflict (key, org_id) where org_id is not null
                do update set name = excluded.name, active = true, conditions = excluded.conditions, priority = excluded.priority, way = excluded.way, updated_at = now() returning id
                """, UUID.class, "PAY_" + part, name, org, max == null ? "{}" : "{\"amount_max\": " + max.toPlainString() + "}", PRIORITY + part.ordinal());
        List<PayCircuit.Step> steps = model.steps(part);
        List<Map<String, Object>> old = jdbc.queryForList("select step_key, name, assignee_role from process_template_step where template_id = ? order by step_order", id);
        if (old.equals(steps.stream().map(s -> Map.<String, Object>of("step_key", s.key(), "name", s.name(), "assignee_role", s.role())).toList())) return;
        jdbc.update("delete from process_template_step where template_id = ?", id);
        for (int i = 0; i < steps.size(); i++) {
            jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role, due_days) values (?, ?, ?, ?, ?, 2)",
                    id, i + 1, steps.get(i).key(), steps.get(i).name(), steps.get(i).role());
        }
    }

    private static List<Row> rows(PayCircuit m, BigDecimal financeUpTo, BigDecimal ownerAbove) {
        return PayCircuit.parts(financeUpTo, ownerAbove).stream()
                .map(p -> new Row(p == Part.SMALL ? financeUpTo : p == Part.MIDDLE ? ownerAbove : null, m.steps(p))).toList();
    }

    private static PayCircuit model(Choice c) {
        return Arrays.stream(PayCircuit.values()).filter(m -> m.name().equals(c.model())).findFirst()
                .orElseThrow(() -> new BadRequestException("PAY_CIRCUIT_UNKNOWN", "Choisissez Souple, Équilibrée ou Stricte."));
    }

    /** « Souple » has one limit, « Stricte » never lets finance pay alone: what the screen does not ask is not guessed from it. */
    private static Choice checked(PayCircuit m, Choice c) {
        BigDecimal owner = c.ownerAbove() == null ? m.ownerAbove : c.ownerAbove();
        BigDecimal finance = m == PayCircuit.SOUPLE ? owner : m == PayCircuit.STRICTE ? BigDecimal.ZERO : c.financeUpTo() == null ? m.financeUpTo : c.financeUpTo();
        if (finance.signum() < 0 || owner.signum() <= 0 || owner.compareTo(finance) < 0 || owner.compareTo(MOST) > 0 || owner.scale() > 3 || finance.scale() > 3) {
            throw new BadRequestException("PAY_CIRCUIT_LIMITS", "Les montants doivent être positifs, et celui du gérant plus grand que celui de la finance.");
        }
        return new Choice(m.name(), finance, owner);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
