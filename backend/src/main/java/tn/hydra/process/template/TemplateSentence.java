package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService.TemplateDetail;
import tn.hydra.process.ProcessService.TemplateStepView;
import tn.hydra.process.ProcessService.TestRuleRequest;
import tn.hydra.process.ProcessService.TestRuleResponse;
import tn.hydra.process.RuleMatcher;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Says a model in one French sentence, and which model a payment would follow (T14). Writes nothing.
 */
@Service
public class TemplateSentence {

    // ── French formatting + role labels ───────────────────────────

    private static final DecimalFormat AMOUNT_FORMAT;
    static {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        AMOUNT_FORMAT = new DecimalFormat("#,##0.000", symbols);
        AMOUNT_FORMAT.setGroupingUsed(true);
    }

    private final JdbcTemplate jdbc;
    private final ApprovalRuleService approvalRuleService;
    private final ProcessAccess processAccess;
    private final TemplateReads templateReads;

    public TemplateSentence(JdbcTemplate jdbc, ApprovalRuleService approvalRuleService, ProcessAccess processAccess, TemplateReads templateReads) {
        this.jdbc = jdbc;
        this.approvalRuleService = approvalRuleService;
        this.processAccess = processAccess;
        this.templateReads = templateReads;
    }

    /**
     *  GET /api/processes/templates/{id}/sentence — the rule as a French sentence.
     *  Example: "Quand un paiement à partir de 5 000,000 TND est soumis,
     *  validation par : Finance, puis Gérant (2 jours chacun)."
     */
    public String getTemplateSentence(Authentication auth, UUID templateId) {
        TemplateDetail t = templateReads.getTemplate(auth, templateId);
        String cond = conditionClause(t.conditions(), t.orgId());
        StringBuilder sb = new StringBuilder("Quand un paiement ");
        if (cond.isEmpty()) {
            sb.append("sans condition de montant, de nature ou de mode ");
        } else {
            sb.append(cond).append(" ");
        }
        sb.append("est soumis, validation par : ");
        List<TemplateStepView> steps = t.steps();
        // due_days: if every step has a non-null due_days and they are all equal
        // -> suffix "(N jours chacun)"; otherwise each step carries its own delay.
        Integer common = null;
        boolean allSame = !steps.isEmpty();
        for (TemplateStepView step : steps) {
            if (step.dueDays() == null) { allSame = false; break; }
            if (common == null) common = step.dueDays();
            else if (!common.equals(step.dueDays())) { allSame = false; break; }
        }
        for (int i = 0; i < steps.size(); i++) {
            TemplateStepView step = steps.get(i);
            if (i > 0) sb.append(", puis ");
            sb.append(stepRender(step, t.orgId()));
            if (!allSame && step.dueDays() != null) {
                sb.append(" (").append(daysLabel(step.dueDays())).append(")");
            }
        }
        if (allSame && common != null) {
            sb.append(" (").append(daysLabel(common)).append(" chacun)");
        }
        sb.append(".");
        return sb.toString();
    }

    /** "1 jour" (singular) or "N jours". */
    private static String daysLabel(int n) {
        return n == 1 ? "1 jour" : n + " jours";
    }

    /** Render one step: ANY -> role label; ALL -> "tous les {plural}". */
    private String stepRender(TemplateStepView step, UUID orgId) {
        String label = roleLabel(step.assigneeRole(), orgId);
        if ("ALL".equals(step.approvalMode())) {
            return "tous les membres " + label;
        }
        return label;
    }

    /** Pluralize the first word of a French role label (Chef -> Chefs, Gérant -> Gérants). */
    private static String pluralRole(String label) {
        if (label == null || label.isBlank()) return "approbateurs";
        String[] parts = label.split(" ", 2);
        String first = parts[0];
        if (first.endsWith("s") || first.endsWith("x") || first.endsWith("z")) {
            return label; // already plural-looking
        }
        return first + "s" + (parts.length > 1 ? " " + parts[1] : "");
    }

    /** Build the condition clause (e.g. "à partir de 5 000,000 TND"), empty if none. */
    private String conditionClause(Map<String, Object> conditions, UUID orgId) {
        if (conditions == null || conditions.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        BigDecimal min = TemplateConditions.toBdQuiet(conditions.get("amount_min"));
        BigDecimal max = TemplateConditions.toBdQuiet(conditions.get("amount_max"));
        if (min != null && max != null) {
            sb.append("de ").append(formatAmount(min)).append(" à ").append(formatAmount(max)).append(" TND");
        } else if (min != null) {
            sb.append("à partir de ").append(formatAmount(min)).append(" TND");
        } else if (max != null) {
            sb.append("jusqu'à ").append(formatAmount(max)).append(" TND");
        }
        List<String> natures = TemplateConditions.toStringListQuiet(conditions.get("natures"));
        if (!natures.isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("de nature ").append(String.join(" ou ", natures));
        }
        List<String> modes = TemplateConditions.toStringListQuiet(conditions.get("payment_modes"));
        if (!modes.isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append("réglé par ").append(String.join(" ou ", modes));
        }
        List<String> pids = TemplateConditions.toStringListQuiet(conditions.get("project_ids"));
        if (!pids.isEmpty()) {
            if (sb.length() > 0) sb.append(", ");
            List<String> names = new ArrayList<>();
            for (String pid : pids) {
                String name = pid;
                try {
                    UUID u = UUID.fromString(pid);
                    List<String> rows = jdbc.query("select name from project where id = ?",
                            (rs, rn) -> rs.getString(1), u);
                    if (!rows.isEmpty()) name = rows.get(0);
                } catch (Exception ignored) { }
                names.add(name);
            }
            sb.append("sur le chantier ").append(String.join(" ou ", names));
        }
        return sb.toString();
    }

    /**
     *  POST /api/processes/templates/{id}/test — given a payment description,
     *  returns which rule would be chosen today and why. The template {id} is
     *  tested AS IF it were active (even when inactive/draft), alongside the
     *  other active rules. No data is written.
     */
    public TestRuleResponse testRule(Authentication auth, UUID templateId, TestRuleRequest req) {
        AppUser me = processAccess.currentUser(auth);
        processAccess.requireOwner(me);
        UUID orgId = me.getOrgId();
        templateReads.requireTemplateVisible(templateId, orgId);

        if (req.amount() == null || req.amount().signum() < 0)
            throw new BadRequestException("INVALID_TEST_INPUT", "Un montant positif est obligatoire");

        RuleMatcher.PaymentFacts facts = new RuleMatcher.PaymentFacts(
                req.projectId(), req.amount(), req.nature(), req.paymentMode());
        // Force-include {id} as if active so a draft rule can be tested.
        ApprovalRuleService.RuleExplanation ex = approvalRuleService.explainRule(
                orgId, "CASH_PAYMENT", facts, templateId);

        String chosenKey = null, chosenName = null;
        Integer chosenPriority = null;
        boolean testedMatched = false;
        for (ApprovalRuleService.CandidateResult c : ex.candidates()) {
            if (c.templateId() != null && c.templateId().equals(ex.chosenId())) {
                chosenKey = c.key();
                chosenName = c.name();
                chosenPriority = c.priority();
            }
            if (c.templateId() != null && c.templateId().equals(templateId)) {
                testedMatched = c.matched();
            }
        }
        return new TestRuleResponse(ex.chosenId(), chosenKey, chosenName, chosenPriority,
                templateId, testedMatched, buildTestReason(ex), ex.candidates());
    }

    private String buildTestReason(ApprovalRuleService.RuleExplanation ex) {
        StringBuilder sb = new StringBuilder();
        for (ApprovalRuleService.CandidateResult c : ex.candidates()) {
            if (sb.length() > 0) sb.append(" ");
            sb.append(c.key()).append(" : ")
              .append(c.matched() ? "correspond" : c.reason())
              .append(" (priorité ").append(c.priority()).append(").");
        }
        if (ex.chosenId() == null) {
            sb.append(" Aucune règle ne correspond à ce paiement.");
        } else {
            for (ApprovalRuleService.CandidateResult c : ex.candidates()) {
                if (c.templateId() != null && c.templateId().equals(ex.chosenId())) {
                    sb.append(" Règle choisie : ").append(c.key()).append(".");
                    break;
                }
            }
        }
        return sb.toString();
    }

    private static String formatAmount(BigDecimal amount) {
        return amount == null ? "" : AMOUNT_FORMAT.format(amount);
    }

    /** Role label from the role table (org-scoped preferred over system); OWNER -> "Gérant"; unknown -> the code. */
    private String roleLabel(String roleCode, UUID orgId) {
        if (roleCode == null || roleCode.isBlank()) return "approbateur";
        String code = roleCode.trim();
        if ("OWNER".equalsIgnoreCase(code)) return "Gérant";
        List<String> rows = jdbc.query(
                "select label from role where code = ? and (org_id = ? or org_id is null) " +
                        "order by (org_id = ?) desc nulls last limit 1",
                (rs, rn) -> rs.getString(1), code, orgId, orgId);
        return rows.isEmpty() ? code : rows.get(0);
    }
}
