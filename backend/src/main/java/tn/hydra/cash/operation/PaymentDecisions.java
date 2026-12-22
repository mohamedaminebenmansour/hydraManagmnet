package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.process.MyActionsService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * The payments waiting for my visa, with what is needed to decide without opening each one: who receives, for what, the paper, and
 * the warnings the sender saw ({@link OperationPreview}). The list is the one of « Mes actions »; this class only adds the facts.
 * Read only: the visa itself is given by the process module, with all its rules, one payment at a time.
 */
@Service
public class PaymentDecisions {

    private static final int MAX = 20;
    private static final int WAITING = 200;

    /** mine: the step of my job. The gérant also sees the steps of the others and may do them, but it is said.
     *  warnings: WARN (look first) or BLOCK (the payment cannot leave as it is). clear: my step, a document explains it, nothing is to be looked at,
     *  and it is not « paiement fait », which is said payment by payment. */
    public record Decision(UUID stepInstanceId, UUID instanceId, UUID movementId, String payee, BigDecimal amount, String label, String invoice,
                           String projectName, String accountName, String stepKey, String stepName, boolean mine, String askedBy, Instant since, boolean late, UUID documentId,
                           String source, String reason, List<OperationPreview.Line> warnings, boolean canApprove, boolean lastStep, boolean clear) {}

    public record Page(List<Decision> items, long total) {}

    private final MyActionsService actions;
    private final OperationPreview preview;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public PaymentDecisions(MyActionsService actions, OperationPreview preview, JdbcTemplate jdbc, AppUserRepository users) {
        this.actions = actions;
        this.preview = preview;
        this.jdbc = jdbc;
        this.users = users;
    }

    public Page list(Authentication auth, int page, int size) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        int shown = Math.clamp(size, 1, MAX);
        MyActionsService.ActionPage waiting = actions.list(auth, "TODO", null, "CASH_MOVEMENT", 0, WAITING);
        List<Decision> out = new ArrayList<>();
        waiting.items().stream().sorted(Comparator.comparing(a -> !mine(me, a))).skip((long) Math.max(page, 0) * shown).limit(shown)
                .forEach(a -> out.addAll(facts(auth, me, a)));
        return new Page(out, waiting.total());
    }

    private static boolean mine(AppUser me, MyActionsService.Action a) {
        return !Boolean.TRUE.equals(me.getIsOwner()) || "OWNER".equalsIgnoreCase(a.assigneeRole());
    }

    private List<Decision> facts(Authentication auth, AppUser me, MyActionsService.Action a) {
        return jdbc.query("""
                select m.amount, m.label, m.nature, m.payment_mode, m.movement_date, m.from_pot_id, m.project_id, m.party_id, m.for_party_id, m.money_kind,
                       m.bc_id, array_to_string(m.delivery_refs, ', ') as deliveries, p.name as payee, fp.name as account, i.created_by, st.step_key,
                       coalesce(u.full_name, u.email) as asked_by, st.requires_attachment,
                       not exists (select 1 from process_template_step nx where nx.template_id = i.template_id and nx.step_order > st.step_order) as last_step, inv.id as invoice_id, inv.reference as invoice, s.source, s.reason,
                       coalesce(m.document_id, (select d.document_id from cash_movement_document d where d.movement_id = m.id order by d.document_id limit 1)) as paper,
                       inv.document_id as invoice_paper,
                       exists (select 1 from process_step_document sd where sd.step_instance_id = st.id) as step_paper
                  from cash_movement m
                  join process_step_instance st on st.id = ?
                  join process_instance i on i.id = st.instance_id
                  left join app_user u on u.id = i.created_by
                  left join party p on p.id = m.party_id
                  left join cash_pot fp on fp.id = m.from_pot_id
                  left join payment_source s on s.movement_id = m.id
                  left join lateral (select f.id, f.reference, f.document_id from payment_allocation x join facture f on f.id = x.facture_id
                                      where x.movement_id = m.id order by x.amount desc, f.id limit 1) inv on true
                 where m.id = ? and m.org_id = ?
                """, (rs, n) -> {
            UUID paper = rs.getObject("paper", UUID.class);
            UUID invoice = rs.getObject("invoice_id", UUID.class);
            String source = rs.getString("source");
            boolean own = me.getId().equals(rs.getObject("created_by", UUID.class));
            boolean missing = rs.getBoolean("requires_attachment") && paper == null && !rs.getBoolean("step_paper");
            List<OperationPreview.Line> warnings = new ArrayList<>(preview.check(auth, new OperationPreview.Ask("OUT", rs.getBigDecimal("amount"),
                    rs.getObject("from_pot_id", UUID.class), null, rs.getObject("project_id", UUID.class), rs.getObject("party_id", UUID.class), invoice,
                    rs.getString("nature"), rs.getString("payment_mode"), a.subjectId(), rs.getDate("movement_date").toLocalDate(),
                    rs.getObject("for_party_id", UUID.class), rs.getString("deliveries"), rs.getString("money_kind"), rs.getObject("bc_id") != null,
                    paper != null, rs.getString("reason") != null)).lines().stream().filter(l -> !"INFO".equals(l.level())).toList());
            if (missing) warnings.addFirst(new OperationPreview.Line("BLOCK", "document", "Justificatif obligatoire : il manque sur ce paiement."));
            String key = rs.getString("step_key");
            if (own && !"DRAFT".equals(key) && !"POST".equals(key)) warnings.add(new OperationPreview.Line("WARN", "person", "C'est votre propre demande : votre visa sera noté dans l'historique."));
            boolean documented = source != null && !"NONE".equals(source) && !"REASON".equals(source);
            // Before the last visa the money does not move yet: what blocks today may be solved by then.
            boolean stopped = missing || rs.getBoolean("last_step") && warnings.stream().anyMatch(l -> "BLOCK".equals(l.level()));
            return new Decision(a.stepInstanceId(), a.instanceId(), a.subjectId(), rs.getString("payee"), rs.getBigDecimal("amount"), rs.getString("label"),
                    rs.getString("invoice"), a.projectName(), rs.getString("account"), key, a.stepName(), mine(me, a), rs.getString("asked_by"), a.startedAt(), a.late(),
                    paper != null ? paper : rs.getObject("invoice_paper", UUID.class), source, rs.getString("reason"), warnings, !stopped, rs.getBoolean("last_step"),
                    documented && warnings.isEmpty() && mine(me, a) && !"POST".equals(key));
        }, a.stepInstanceId(), a.subjectId(), me.getOrgId());
    }
}
