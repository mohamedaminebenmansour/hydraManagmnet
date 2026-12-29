package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.decision.PaymentLooks;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.run.StepRights;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * T69 (docs/modules/process/decider-dans-la-ligne.md DL1 to DL6): the payments, orders and requests of the chantier that wait for this person, each with what is needed to
 * decide without opening it. Same items as « Mes actions » ({@link MyActionsSql}). Reads only: the approval itself stays in {@link ProcessService},
 * which checks everything again.
 */
@Service
public class DecisionQuery {

    /** What can be decided in the line. */
    static final List<String> TYPES = List.of("CASH_MOVEMENT", "PURCHASE_ORDER", "SITE_REQUEST");

    /** Read at once. Beyond, the oldest ones are shown first and the others follow as the work is done. */
    static final int MOST = 200;

    /** image: the paper can be shown as a small picture. Absent when the person may not open the folder. */
    public record Paper(UUID documentId, UUID revisionId, String fileName, boolean image) {}

    /**
     * act: APPROVE a visa, SEND a request that is prepared, or EXECUTE a payment already approved. looks: what to check first (codes of
     * {@link PaymentLooks}, and OWN, VISAS, LIMIT). canApprove: false when the step wants a paper that is not there. bulk: may be approved with others.
     * note: why it reached this person (T163). work: the metres that a payment to a subcontractor pays (T366). insteadOf: the gérant sees every step; this one belongs to somebody else (their name, else the code of the role). Null: mine.
     */
    public record Decision(UUID stepInstanceId, UUID instanceId, String subjectType, UUID subjectId, String who, BigDecimal amount, String what,
                           String invoice, String source, String projectName, String askedBy, Instant since, boolean late, String stepName, String act,
                           Paper paper, boolean hasPaper, List<String> looks, boolean canApprove, boolean bulk, String insteadOf, String note, String work) {}

    /** Mine first, then the steps of others; others: how many of the total are not mine. */
    public record DecisionPage(List<Decision> items, long total, long late, long others, int page, int size) {}

    private record Row(UUID step, UUID instance, String type, UUID subject, String who, BigDecimal amount, String what, String projectName, String askedBy,
                       UUID askedById, Instant since, boolean late, String stepName, String stepKey, boolean paperWanted, boolean paperOnStep, int visas, String insteadOf, String note) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PaymentLooks looks;
    private final LedgerRules ledger;
    private final StepRights rights;
    private final FolderAccessService folders;

    public DecisionQuery(JdbcTemplate jdbc, AppUserRepository users, PaymentLooks looks, LedgerRules ledger, StepRights rights, FolderAccessService folders) {
        this.jdbc = jdbc;
        this.users = users;
        this.looks = looks;
        this.ledger = ledger;
        this.rights = rights;
        this.folders = folders;
    }

    public DecisionPage page(Authentication auth, String type, int page, int size) {
        if (type != null && !type.isBlank() && !TYPES.contains(type)) throw new BadRequestException("TYPE_UNKNOWN", "Type inconnu : " + type);
        int p = Math.max(page, 0);
        int s = size <= 0 || size > 50 ? 20 : size;
        List<Decision> all = all(auth, r -> type == null || type.isBlank() || type.equals(r.type()));
        return new DecisionPage(all.stream().skip((long) p * s).limit(s).toList(), all.size(), all.stream().filter(Decision::late).count(),
                all.stream().filter(d -> d.insteadOf() != null).count(), p, s);
    }

    /** These steps as they are now, among those that wait for this person. */
    List<Decision> of(Authentication auth, Collection<UUID> steps) {
        return all(auth, r -> steps.contains(r.step()));
    }

    private List<Decision> all(Authentication auth, Predicate<Row> kept) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        List<Object> args = new ArrayList<>();
        String base = MyActionsSql.mine(me, args);
        args.addAll(List.of(me.getId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getId()));
        args.add(TYPES.toArray(String[]::new));
        List<Row> rows = jdbc.query(base + """
                select * from (
                select w.step_instance_id, w.instance_id, w.subject_type, w.subject_id, coalesce(y.name, sp.name) as who, w.subject_amount,
                       case w.subject_type when 'CASH_MOVEMENT' then cm.label when 'SITE_REQUEST' then w.subject_label else coalesce(po.reference, 'Bon de commande') || coalesce(', ' || hydra_order_price_word(w.instance_id), '') end as what,
                       w.project_name, coalesce(u.full_name, u.email) as asked_by, case when po.created_by = ? then po.created_by else i.created_by end as created_by, w.started_at, w.late, w.step_name, s.step_key,
                       s.requires_attachment, cm.document_id is not null or exists (select 1 from process_step_document d where d.step_instance_id = s.id) as on_step,
                       (select count(*) from process_version_step t where t.version_id = i.version_id and t.step_key not in ('DRAFT', 'POST', 'SERVICE')) as visas,
                       case when not ? or s.assignee_user_id = ? or s.assignee_user_id is null
                                 and (s.assignee_role = 'OWNER' or hydra_holds_role(w.project_id, ?, s.assignee_role)) then null
                            else coalesce(au.full_name, au.email, s.assignee_role) end as instead_of, s.note
                  from mine w
                  join process_step_instance s on s.id = w.step_instance_id
                  join process_instance i on i.id = w.instance_id
                  left join app_user u on u.id = i.created_by
                  left join app_user au on au.id = s.assignee_user_id
                  left join cash_movement cm on w.subject_type = 'CASH_MOVEMENT' and cm.id = w.subject_id
                  left join party y on y.id = cm.party_id
                  left join purchase_order po on w.subject_type = 'PURCHASE_ORDER' and po.id = w.subject_id
                  left join party sp on sp.id = po.supplier_party_id
                 where w.bucket = 'TODO' and w.subject_type = any (?)) d
                 order by d.instead_of is not null, d.late desc, d.started_at nulls last, d.step_instance_id limit\s""" + MOST, (rs, n) -> {
            Timestamp since = rs.getTimestamp("started_at");
            return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString("who"),
                    rs.getBigDecimal("subject_amount"), rs.getString("what"), rs.getString("project_name"), rs.getString("asked_by"),
                    rs.getObject("created_by", UUID.class), since == null ? null : since.toInstant(), rs.getBoolean("late"), rs.getString("step_name"),
                    rs.getString("step_key"), rs.getBoolean("requires_attachment"), rs.getBoolean("on_step"), rs.getInt("visas"), rs.getString("instead_of"), rs.getString("note"));
        }, args.toArray()).stream().filter(kept).toList();

        Map<UUID, PaymentLooks.Look> payments = looks.of(me, rows.stream().filter(r -> "CASH_MOVEMENT".equals(r.type())).map(Row::subject).toList());
        Map<UUID, Paper> papers = papers(me, payments.values().stream().map(PaymentLooks.Look::proof).filter(Objects::nonNull).toList());
        BigDecimal limit = ledger.selfPostLimit(me.getOrgId());
        return rows.stream().map(r -> decision(me, r, payments.get(r.subject()), papers, limit)).toList();
    }

    private Decision decision(AppUser me, Row r, PaymentLooks.Look look, Map<UUID, Paper> papers, BigDecimal limit) {
        String act = switch (r.stepKey()) {
            case "DRAFT" -> "SEND";
            case "POST" -> "EXECUTE";
            case "SERVICE" -> "SERVICE";
            default -> "APPROVE";
        };
        boolean payment = "CASH_MOVEMENT".equals(r.type());
        List<String> check = new ArrayList<>(look == null ? List.of() : look.looks());
        if (rights.ownRequest(me, r.askedById(), r.stepKey())) check.add("OWN");
        if (r.visas() > 1) check.add("VISAS");
        if (payment && r.amount() != null && r.amount().compareTo(limit) > 0) check.add("LIMIT");
        boolean can = !r.paperWanted() || r.paperOnStep();
        UUID proof = look == null ? null : look.proof();
        return new Decision(r.step(), r.instance(), r.type(), r.subject(), r.who(), r.amount(), r.what(), look == null ? null : look.invoice(),
                look == null ? null : look.source(), r.projectName(), r.askedBy(), r.since(), r.late(), r.stepName(), act,
                proof == null ? null : papers.get(proof), proof != null, List.copyOf(check), can,
                // DL4: only a payment, only a visa, nothing to check. An order has its lines to read first.
                payment && look != null && "APPROVE".equals(act) && can && check.isEmpty() && r.insteadOf() == null, r.insteadOf(), r.note(), look == null ? null : look.work());
    }

    /** The last version of each paper, only those this person may download. One question per folder, not per paper. */
    private Map<UUID, Paper> papers(AppUser me, List<UUID> documents) {
        Map<UUID, Paper> out = new HashMap<>();
        if (documents.isEmpty()) return out;
        Map<UUID, Boolean> may = new HashMap<>();
        jdbc.query("""
                select distinct on (d.id) d.id, d.folder_id, r.id, r.file_name, coalesce(r.mime_type, '')
                  from document d join document_revision r on r.document_id = d.id
                 where d.org_id = ? and d.id = any (?) and d.deleted_at is null order by d.id, r.created_at desc
                """, rs -> {
            UUID folder = rs.getObject(2, UUID.class);
            String mime = rs.getString(5);
            if (may.computeIfAbsent(folder, f -> folders.mayOpen(me.getId(), f, FolderAccessService.FolderAction.DOWNLOAD))) {
                out.put(rs.getObject(1, UUID.class), new Paper(rs.getObject(1, UUID.class), rs.getObject(3, UUID.class), rs.getString(4),
                        mime.startsWith("image/") && !mime.contains("svg")));
            }
        }, me.getOrgId(), documents.toArray(UUID[]::new));
        return out;
    }
}
