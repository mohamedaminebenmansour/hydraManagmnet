package tn.hydra.need;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService;
import tn.hydra.process.ProcessSubjectHandler;
import tn.hydra.process.RuleMatcher;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * T164: the levels of a request of the chantier, in the one engine ({@code process_*}, circuits by size T163). A yes spends nothing and moves nothing:
 * it gives the request to the person who serves it. The estimated value chooses the level and is never shown to who asks.
 */
@Component
public class SiteRequestCircuit implements ProcessSubjectHandler {

    static final String SUBJECT = "SITE_REQUEST";

    private record Asked(UUID projectId, String kind, UUID itemId, BigDecimal quantity, UUID partyId, UUID askedBy) {}

    private final JdbcTemplate jdbc;
    private final ApprovalRuleService rules;
    private final ObjectProvider<ProcessService> processes;
    private final SiteRequestAnswers answers;
    private final AppUserRepository users;
    private final EventLogService audit;

    public SiteRequestCircuit(JdbcTemplate jdbc, ApprovalRuleService rules, ObjectProvider<ProcessService> processes, SiteRequestAnswers answers, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.processes = processes;
        this.answers = answers;
        this.users = users;
        this.audit = audit;
    }

    @Override
    public String subjectType() { return SUBJECT; }

    /** Decided at once, or sent to the first level. The engine writes who has it. */
    void start(Authentication auth, AppUser me, UUID id, SiteRequestAnswers.Facts facts, boolean urgent) {
        Asked a = asked(id, me.getOrgId());
        BigDecimal value = value(a, facts);
        List<UUID> found = rules.findRule(me.getOrgId(), SUBJECT, new RuleMatcher.PaymentFacts(a.projectId(), value, null, null)).stream().toList();
        // No circuit on this chantier: the person who serves it decides, with « Refuser » beside « Donner ».
        boolean stored = "MATERIAL".equals(a.kind()) && facts.coveredHere(a.quantity()) && facts.doubts().isEmpty();
        boolean decides = Boolean.TRUE.equals(me.getIsOwner()) || !found.isEmpty() && mayDecide(me, a, found.getFirst(), value);
        boolean calm = "MATERIAL".equals(a.kind()) && facts.doubts().isEmpty() && known(a, facts);
        if (found.isEmpty() || stored || decides && (calm || urgent || Boolean.TRUE.equals(me.getIsOwner()))) {
            accept(id, me.getOrgId(), null, me.getId());
            // DM5: acted first because it was urgent, and something was to look at. The reason is asked after.
            if (urgent && decides && !calm && !stored && !Boolean.TRUE.equals(me.getIsOwner())) {
                jdbc.update("update site_request set explain_before = now() + interval '2 days' where id = ?", id);
            }
            return;
        }
        processes.getObject().startByTemplateId(auth, a.projectId(), found.getFirst(), SUBJECT, id, "FIELD_CREATE", null);
    }

    /** T371: already taken, there is nothing left to decide. The store has it, whatever the stock says: only an exit makes the figure true again. */
    void taken(AppUser me, UUID id) {
        jdbc.update("update site_request set status = 'ACCEPTED', accepted_at = now(), serve = 'STORE' where id = ? and org_id = ? and status = 'PENDING'", id, me.getOrgId());
        audit.logAs(me.getOrgId(), me.getId(), "SITE_REQUEST_ACCEPTED", "site_request", id, "{\"serve\":\"STORE\",\"taken\":true}");
    }

    /** The asker holds a level of this circuit whose limit covers the value. A yes to oneself is right here: no money leaves, and the order has its own visa. */
    private boolean mayDecide(AppUser me, Asked a, UUID template, BigDecimal value) {
        return !jdbc.queryForList("""
                select 1 from process_template_step s where s.template_id = ? and s.step_key not in ('DRAFT', 'POST', 'SERVICE')
                   and hydra_holds_role(?, ?, s.assignee_role) and (s.decide_upto is null or s.decide_upto >= ?) limit 1
                """, template, a.projectId(), me.getId(), value).isEmpty();
    }

    @Override
    public void onApproved(UUID subjectId, UUID orgId, UUID approvedBy) { accept(subjectId, orgId, approvedBy, approvedBy); }

    @Override
    public void onRejected(UUID subjectId, UUID orgId, UUID rejectedBy, String reason) {
        int n = jdbc.update("update site_request set status = 'REFUSED', end_reason = left(coalesce(nullif(trim(?), ''), 'Refusée'), 500), ended_by = ?, ended_at = now() where id = ? and org_id = ? and status = 'PENDING'",
                reason, rejectedBy, subjectId, orgId);
        if (n > 0) audit.log("SITE_REQUEST_REFUSED", "site_request", subjectId, "{}");
    }

    private void accept(UUID id, UUID org, UUID decidedBy, UUID by) {
        Asked a = asked(id, org);
        String serve = serve(org, a);
        int n = jdbc.update("update site_request set status = 'ACCEPTED', accepted_at = now(), serve = ?, serve_by = ? where id = ? and org_id = ? and status = 'PENDING'",
                serve, "SITE".equals(serve) ? decidedBy : null, id, org);
        if (n > 0) audit.logAs(org, by, "SITE_REQUEST_ACCEPTED", "site_request", id, "{\"serve\":\"" + serve + "\"}");
    }

    /** Material: the store when it is somewhere in a store, or when nobody knows the item yet; else the buyer. A right nobody holds here is passed over. */
    private String serve(UUID org, Asked a) {
        if (!"MATERIAL".equals(a.kind())) return "SITE";
        boolean stock = a.itemId() == null || Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from stock_balance b join stock_location l on l.id = b.location_id and l.type <> 'HOLDER' where b.org_id = ? and b.item_id = ? and b.balance_qty > 0)", Boolean.class, org, a.itemId()));
        return stock && anyone(org, a.projectId(), "STORE") ? "STORE" : "BUY";
    }

    private boolean anyone(UUID org, UUID project, String serve) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from app_user u where u.org_id = ? and u.is_active and not u.is_owner and hydra_serves_request(?, ?, null, u.id))",
                Boolean.class, org, project, serve));
    }

    /** An unknown price is 0 with a doubt, not a guess: one more level sees it. */
    @Override
    public BigDecimal decidedAmount(UUID subjectId, UUID orgId) {
        Asked a = asked(subjectId, orgId);
        return value(a, facts(a));
    }

    /** One doubt: the first level alone does not close it. Once a higher level has seen it, the limits alone decide. */
    @Override
    public List<String> doubts(UUID subjectId, UUID orgId, OffsetDateTime since) {
        boolean seenAbove = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from process_step_instance s join process_instance i on i.id = s.instance_id
                                where i.org_id = ? and i.subject_type = ? and i.subject_id = ? and i.status = 'RUNNING' and s.status = 'DONE' and s.step_order > 1)
                """, Boolean.class, orgId, SUBJECT, subjectId));
        if (seenAbove) return List.of();
        Asked a = asked(subjectId, orgId);
        SiteRequestAnswers.Facts f = facts(a);
        return known(a, f) ? f.doubts() : Stream.concat(f.doubts().stream(), Stream.of("Aucun prix connu pour ce matériel.")).toList();
    }

    /** Only material that must be bought has a price to know. */
    private static boolean known(Asked a, SiteRequestAnswers.Facts f) {
        return !"MATERIAL".equals(a.kind()) || f.value() != null || f.coveredHere(a.quantity());
    }

    private static BigDecimal value(Asked a, SiteRequestAnswers.Facts f) {
        return f.value() == null || f.coveredHere(a.quantity()) ? BigDecimal.ZERO : f.value();
    }

    private SiteRequestAnswers.Facts facts(Asked a) {
        AppUser asker = users.findById(a.askedBy()).orElseThrow();
        return answers.facts(asker, new SiteRequestAnswers.Ask(a.projectId(), a.itemId(), a.quantity(), a.partyId(), a.kind()));
    }

    private Asked asked(UUID id, UUID org) {
        return jdbc.queryForObject("select project_id, kind, item_id, quantity, party_id, asked_by from site_request where id = ? and org_id = ?",
                (rs, i) -> new Asked(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class)), id, org);
    }
}
