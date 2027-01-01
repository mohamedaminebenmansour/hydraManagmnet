package tn.hydra.mobile.manage;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.answer.Refusal;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.field.SiteEntryService;
import tn.hydra.process.DecisionQuery.Decision;
import tn.hydra.process.ProcessService;
import tn.hydra.user.AppUser;

import java.util.UUID;

/**
 * T382 (gestion-telephone.md GT5, GT6): one decision, taken by the same services as the office, with the same rights and the same checks. What was read is sent back with it:
 * when it changed meanwhile, nothing is decided and the person reads again.
 */
@Service
public class ManageDecide {

    /** kind: STEP or WORK. no: code = one of RefuseReason, or words in reason. seal: of the item that was read. */
    public record Answer(String kind, UUID id, boolean yes, String code, String reason, String seal) {}

    private static final String WHO_STEP = """
            select coalesce(u.full_name, u.email) from process_step_instance s join process_instance i on i.id = s.instance_id join app_user u on u.id = coalesce(s.completed_by,
                     (select a.user_id from process_step_approval a where a.step_instance_id = s.id order by a.approved_at desc limit 1))
             where s.id = ? and i.org_id = ?
            """;
    private static final String WHO_WORK = "select coalesce(u.full_name, u.email) from site_entry e join app_user u on u.id = e.decided_by where e.id = ? and e.org_id = ? and e.status <> 'PENDING'";

    private final ManageList list;
    private final ManageWorks works;
    private final SiteEntryQuery people;
    private final SiteEntryService entries;
    private final ProcessService steps;

    public ManageDecide(ManageList list, ManageWorks works, SiteEntryQuery people, SiteEntryService entries, ProcessService steps) {
        this.list = list;
        this.works = works;
        this.people = people;
        this.entries = entries;
        this.steps = steps;
    }

    @Transactional
    public void decide(Authentication auth, Answer a) {
        if (a.id() == null || a.kind() == null || a.seal() == null) throw new BadRequestException("MANAGE_INCOMPLETE", "Ouvrez la demande avant de décider.");
        AppUser me = people.me(auth);
        switch (a.kind()) {
            case "STEP" -> step(auth, me, a);
            case "WORK" -> work(auth, me, a);
            default -> throw new BadRequestException("MANAGE_KIND", "Cette décision se prend au bureau.");
        }
    }

    private void step(Authentication auth, AppUser me, Answer a) {
        Decision d = list.now(auth, a.id());
        if (d == null) gone(list.decidedBy(WHO_STEP, a.id(), me.getOrgId()));
        same(list.step(me, d).seal(), a.seal());
        if (a.yes()) steps.completeStep(auth, d.instanceId(), d.stepInstanceId(), new ProcessService.CompleteStepRequest(null, null));
        else steps.rejectStep(auth, d.instanceId(), d.stepInstanceId(), new ProcessService.RejectStepRequest(new Refusal(a.code(), a.reason(), null).text(Refusal.To.ENTRY)));
    }

    private void work(Authentication auth, AppUser me, Answer a) {
        String by = list.decidedBy(WHO_WORK, a.id(), me.getOrgId());
        if (by != null) gone(by);
        ManageWorks.Ready r = works.of(auth, me, a.id());
        same(r.work().seal(), a.seal());
        if (!a.yes()) entries.refuse(auth, a.id(), new Refusal(a.code(), a.reason(), null));
        else if (r.work().why() != null) throw new BusinessRuleException("MANAGE_OFFICE", "Il manque quelque chose : ce travail se vérifie au bureau.");
        else works.accept(auth, me, r);
    }

    private static void gone(String by) {
        if (by == null) throw new ResourceNotFoundException("MANAGE_GONE", "Cette demande n'attend plus votre décision.");
        throw new BusinessRuleException("MANAGE_DECIDED", "Déjà décidé par " + by + ".");
    }

    private static void same(String now, String read) {
        if (!now.equals(read)) throw new BusinessRuleException("MANAGE_CHANGED", "La demande a changé : relisez avant de décider.");
    }
}
