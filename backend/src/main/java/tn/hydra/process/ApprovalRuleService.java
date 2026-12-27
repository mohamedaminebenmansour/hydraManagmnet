package tn.hydra.process;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * ============================================================================
 *  ApprovalRuleService — loads rule candidates from the DB and delegates the
 *  pick to the pure-Java {@link RuleMatcher} (feature/approval-rules, Step 5).
 * ============================================================================
 *
 *  findRule(orgId, subjectType, facts):
 *   1. Load every active template whose subject_type matches and that is
 *      visible to the org: org-scoped (org_id = orgId) OR system (org_id NULL).
 *   2. Per-chantier switch (T301): on unless the chantier's own row says off.
 *      {@link #switches} gives the same answer to the pages. A row may carry
 *      amount_threshold_override, which replaces amount_min locally.
 *   3. Build a RuleCandidate per template (carrying orgScoped + createdAt for
 *      the tie-break) and call RuleMatcher.pick.
 *
 *  Money (AI-RULES 3): amount_threshold_override is read as BigDecimal
 *  (numeric(18,3)) and forwarded unchanged.
 *  Tenancy (AI-RULES 4): both queries filter by org_id / project_id; the
 *  system-template branch uses org_id IS NULL by design (shared fallback).
 * ============================================================================
 */
@Service
public class ApprovalRuleService {

    private static final Logger log = LoggerFactory.getLogger(ApprovalRuleService.class);

    private static final TypeReference<Map<String, Object>> MAP_TYPE =
            new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public ApprovalRuleService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    // ── Explanation types (used by the /test endpoint) ────────────
    public record CandidateResult(UUID templateId, String key, String name,
                                  int priority, boolean matched, String reason) {}
    public record RuleExplanation(UUID chosenId, List<CandidateResult> candidates) {}

    /** A loaded candidate + its display key/name (RuleCandidate itself has no key/name). */
    private record LoadedCandidate(RuleMatcher.RuleCandidate candidate, String key, String name) {}

    /**
     * @return the chosen template id, or empty if no rule matches.
     */
    public Optional<UUID> findRule(UUID orgId, String subjectType, RuleMatcher.PaymentFacts facts) {
        if (orgId == null || subjectType == null || facts == null) {
            return Optional.empty();
        }
        List<RuleMatcher.RuleCandidate> cands = loadedCandidates(orgId, subjectType, facts, null).stream()
                .map(LoadedCandidate::candidate).toList();
        return RuleMatcher.pick(cands, facts);
    }

    /**
     *  Runs the rule engine and returns, for every active candidate visible to
     *  the org, whether it matched the facts + a short French reason, plus the
     *  chosen template id. Used by POST /api/process/templates/{id}/test (no
     *  data written).
     */
    public RuleExplanation explainRule(UUID orgId, String subjectType, RuleMatcher.PaymentFacts facts) {
        return explainRule(orgId, subjectType, facts, null);
    }

    /**
     *  Same as {@link #explainRule} but force-includes {@code forceIncludeId} as
     *  if it were active (even when inactive/draft), so the /test endpoint can
     *  test a draft rule alongside the live active rules. No data written.
     */
    public RuleExplanation explainRule(UUID orgId, String subjectType, RuleMatcher.PaymentFacts facts,
                                       UUID forceIncludeId) {
        if (orgId == null || subjectType == null || facts == null) {
            return new RuleExplanation(null, List.of());
        }
        List<LoadedCandidate> loaded = loadedCandidates(orgId, subjectType, facts, forceIncludeId);
        List<RuleMatcher.RuleCandidate> cands = loaded.stream().map(LoadedCandidate::candidate).toList();
        UUID chosen = RuleMatcher.pick(cands, facts).orElse(null);
        List<CandidateResult> results = new ArrayList<>();
        for (LoadedCandidate lc : loaded) {
            RuleMatcher.MatchResult mr = RuleMatcher.explainMatch(lc.candidate(), facts);
            results.add(new CandidateResult(lc.candidate().templateId(), lc.key(), lc.name(),
                    lc.candidate().priority(), mr.matched(), mr.reason()));
        }
        return new RuleExplanation(chosen, results);
    }

    /** Opt-out rule: a template is enabled on a chantier unless its
     *  project_process_template row says enabled = false (null = no row = enabled).
     *  Shared by startByTemplateId (via isTemplateEnabledForProject) + findRule
     *  (via loadedCandidates). */
    static boolean enabledFromRow(Map<String, Object> row) {
        return row == null || !Boolean.FALSE.equals(row.get("enabled"));
    }

    /**
     * T163: a company that chose its circuit by size left HYDRA's own one, on every chantier where it did not stop the new one.
     * The name of the circuit that replaces « pt », or null. Two values to give: company, chantier.
     */
    private static final String REPLACED_BY = """
            (select c.name from process_template c
              where pt.org_id is null and c.org_id = ? and c.active and c.subject_type = pt.subject_type and c.key like 'SIZE\\_%'
                and not exists (select 1 from project_process_template x where x.project_id = ? and x.template_id = c.id and not x.enabled)
              limit 1)""";

    /** A circuit on a chantier. on: the engine uses it. chosenHere: somebody chose it for this chantier. replacedBy: the circuit of the company used instead, or null. */
    public record Switch(boolean on, boolean chosenHere, String replacedBy) {}

    /** T301: the switches of a chantier as the engine reads them. A page asks this, it never reads project_process_template itself. */
    public Map<UUID, Switch> switches(UUID orgId, UUID projectId) {
        Map<UUID, Switch> out = new HashMap<>();
        jdbc.queryForList("select pt.id, ppt.template_id as own, ppt.enabled, " + REPLACED_BY + """
                 as replaced_by
                  from process_template pt left join project_process_template ppt on ppt.template_id = pt.id and ppt.project_id = ?
                 where pt.active and (pt.org_id = ? or pt.org_id is null)
                """, orgId, projectId, projectId, orgId)
                .forEach(r -> out.put((UUID) r.get("id"), new Switch(enabledFromRow(r) && r.get("replaced_by") == null, r.get("own") != null, (String) r.get("replaced_by"))));
        return out;
    }

    /** The circuits in use on a chantier, as an SQL list of uuid: {@code id = any(?::uuid[])}. */
    public String usedOn(UUID orgId, UUID projectId) {
        return switches(orgId, projectId).entrySet().stream().filter(e -> e.getValue().on()).map(e -> e.getKey().toString())
                .collect(java.util.stream.Collectors.joining(",", "{", "}"));
    }

    /** Single-template check for startByTemplateId. */
    public boolean isTemplateEnabledForProject(UUID projectId, UUID templateId) {
        if (projectId == null || templateId == null) return true;
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select enabled from project_process_template where project_id = ? and template_id = ?",
                projectId, templateId);
        return enabledFromRow(rows.isEmpty() ? null : rows.get(0));
    }

    /** Load + build RuleCandidates for every active template visible to the org.
     *  forceIncludeId (nullable) is included as if active — used by /test. */
    private List<LoadedCandidate> loadedCandidates(UUID orgId, String subjectType, RuleMatcher.PaymentFacts facts,
                                                   UUID forceIncludeId) {
        // (active = true or id = ?): when forceIncludeId is null, `id = null` is
        // never true, so only active templates are loaded; when it is a UUID,
        // that template is included regardless of active (as if active).
        List<Map<String, Object>> templates = jdbc.queryForList("""
                select id, key, name, priority, conditions::text as conditions,
                       (org_id is not null) as org_scoped, created_at
                from process_template pt
                where subject_type = ? and (active = true or id = ?)
                  and (org_id = ? or org_id is null and not exists\s""" + REPLACED_BY + ")", subjectType, forceIncludeId, orgId, orgId, facts.projectId());

        if (templates.isEmpty()) {
            return List.of();
        }

        // Per-chantier enablement (opt-out): a template is enabled unless its
        // project_process_template row says enabled = false (no row = enabled).
        // Same rule as startByTemplateId (via isTemplateEnabledForProject +
        // enabledFromRow).
        Map<UUID, Map<String, Object>> perProject = new HashMap<>();
        if (facts.projectId() != null) {
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    select template_id, enabled, amount_threshold_override
                    from project_process_template
                    where project_id = ?
                    """, facts.projectId());
            for (Map<String, Object> r : rows) {
                perProject.put((UUID) r.get("template_id"), r);
            }
        }

        List<LoadedCandidate> out = new ArrayList<>();
        for (Map<String, Object> t : templates) {
            UUID templateId = (UUID) t.get("id");
            int priority = t.get("priority") == null
                    ? 100 : ((Number) t.get("priority")).intValue();
            Map<String, Object> conditions;
            try {
                conditions = parseConditions((String) t.get("conditions"));
            } catch (Exception e) {
                log.warn("Unparseable conditions on template {}; skipping candidate", templateId, e);
                continue;
            }

            Map<String, Object> row = perProject.get(templateId);
            boolean enabledForProject = enabledFromRow(row);
            BigDecimal override = row != null ? toBigDecimal(row.get("amount_threshold_override")) : null;
            boolean orgScoped = Boolean.TRUE.equals(t.get("org_scoped"));
            Instant createdAt = toInstant(t.get("created_at"));
            RuleMatcher.RuleCandidate cand = new RuleMatcher.RuleCandidate(
                    templateId, priority, conditions, override, enabledForProject, orgScoped, createdAt);
            out.add(new LoadedCandidate(cand, (String) t.get("key"), (String) t.get("name")));
        }
        return out;
    }

    private Map<String, Object> parseConditions(String json) throws Exception {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) {
            return Map.of();
        }
        return objectMapper.readValue(json, MAP_TYPE);
    }

    private static BigDecimal toBigDecimal(Object o) {
        if (o == null) return null;
        if (o instanceof BigDecimal bd) return bd;
        if (o instanceof Number n) return new BigDecimal(n.toString());
        return null;
    }

    private static Instant toInstant(Object o) {
        if (o == null) return null;
        if (o instanceof Instant i) return i;
        if (o instanceof java.sql.Timestamp ts) return ts.toInstant();
        if (o instanceof java.time.OffsetDateTime odt) return odt.toInstant();
        if (o instanceof java.util.Date d) return d.toInstant();
        return null;
    }
}
