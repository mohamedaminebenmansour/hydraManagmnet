package tn.hydra.subcontract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.AccountQuery.ChargeRow;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

/**
 * T169 (docs/modules/subcontract/releve.md): what the subcontractor says of his statement, typed by one of ours. Yes = the photo of the signed page, about the amounts of that day.
 * No = one line, with his reason; a contested deduction is not deducted until a person with the right decides (AS4).
 */
@Service
public class StatementAnswers {

    /** A line he can contest. code: the one printed on the PDF (« S2 », « D3 », « P1 »). */
    public record Choice(String kind, UUID refId, String code, String text, BigDecimal amount) {}

    public record Dispute(UUID id, String kind, String text, BigDecimal amount, String reason, UUID documentId, String status, String answer, String by, OffsetDateTime at, String decidedBy, OffsetDateTime decidedAt) {}

    public record Yes(LocalDate on, BigDecimal due, UUID documentId, String by) {}

    /** state: AGREED, CONTESTED, CHANGED (he said yes to another amount), NONE. */
    public record Page(String state, BigDecimal due, Yes yes, List<Dispute> disputes, List<Choice> choices, boolean canWrite, boolean canDecide) {}

    public record NewYes(UUID id, LocalDate day) {}

    public record NewDispute(UUID id, String kind, UUID refId, String reason) {}

    public record Decision(String decision, String answer) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final ChargeService charges;
    private final PaperFiles papers;
    private final EventLogService audit;

    public StatementAnswers(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, ChargeService charges, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.charges = charges;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        Account.Lines a = query.account(me, h);
        List<Dispute> all = jdbc.query("""
                select d.id, d.kind, d.line_text, d.amount, d.reason, d.document_id, d.status, d.answer, coalesce(u.full_name, u.email, s.name || ' (lui-même, sur son téléphone)'), d.created_at, coalesce(v.full_name, v.email), d.decided_at
                  from sub_dispute d left join app_user u on u.id = d.created_by left join sub_person s on s.id = d.said_by left join app_user v on v.id = d.decided_by
                 where d.contract_id = ? and d.org_id = ? order by d.status = 'OPEN' desc, d.created_at desc limit 100
                """, (rs, n) -> new Dispute(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getString(5), rs.getObject(6, UUID.class), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getObject(10, OffsetDateTime.class), rs.getString(11), rs.getObject(12, OffsetDateTime.class)), contractId, me.getOrgId());
        record Said(Yes yes, BigDecimal works) {}
        Said last = jdbc.query("""
                select s.said_on, s.due, s.document_id, coalesce(u.full_name, u.email), s.works from sub_statement_answer s join app_user u on u.id = s.created_by
                 where s.contract_id = ? and s.org_id = ? order by s.created_at desc limit 1
                """, (rs, n) -> new Said(new Yes(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2), rs.getObject(3, UUID.class), rs.getString(4)), rs.getBigDecimal(5)),
                contractId, me.getOrgId()).stream().findFirst().orElse(null);
        String state = all.stream().anyMatch(d -> "OPEN".equals(d.status())) ? "CONTESTED" : last == null ? "NONE"
                : last.yes().due().compareTo(a.due()) == 0 && last.works().compareTo(a.worksTtc()) == 0 ? "AGREED" : "CHANGED";
        return new Page(state, a.due(), last == null ? null : last.yes(), all, choices(me, h), access.may(me, h.projectId(), SubcontractAccess.WRITE), access.may(me, h.projectId(), SubcontractAccess.VALIDATE));
    }

    /** What is on the statement and counts: a validated situation, a deduction made, a payment. The codes are those of the PDF. */
    List<Choice> choices(AppUser me, Header h) {
        List<Choice> out = new ArrayList<>(jdbc.query("""
                select id, number from sub_attachment where contract_id = ? and org_id = ? and status = 'VALIDATED' and archived_at is null and not opening order by number desc
                """, (rs, n) -> new Choice("ATTACHMENT", rs.getObject(1, UUID.class), "S" + rs.getInt(2), "Travaux de la situation n° " + rs.getInt(2), null), h.id(), me.getOrgId()));
        List<ChargeRow> rows = query.charges(me, h.id());
        for (int i = 0; i < rows.size(); i++) {
            ChargeRow c = rows.get(i);
            if ("DEDUCT".equals(c.decision()) && !c.cancelled()) out.add(new Choice("CHARGE", c.id(), code('D', i), SubcontractWords.source(c.source()) + " : " + c.label(), c.amount()));
        }
        List<Payment> pays = query.payments(me, h);
        for (int i = 0; i < pays.size(); i++) {
            Payment p = pays.get(i);
            if (p.id() != null && AccountQuery.moved(p)) out.add(new Choice("PAYMENT", p.id(), code('P', i), (p.amount().signum() < 0 ? "Argent rendu " : "Paiement ") + (p.number() == null ? "" : p.number() + " ") + "du " + p.date().format(DAY), p.amount()));
        }
        return out;
    }

    static String code(char letter, int index) { return letter + String.valueOf(index + 1); }

    @Transactional
    public void agree(Authentication auth, AppUser me, UUID contractId, NewYes r, MultipartFile page) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null || r.id() == null) throw new BadRequestException("SUB_ANSWER_INVALID", "Rechargez la page, puis recommencez.");
        lock(contractId);
        if (!jdbc.queryForList("select 1 from sub_statement_answer where id = ? and contract_id = ?", r.id(), contractId).isEmpty()) return;
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS), day = r.day() == null ? today : r.day();
        if (day.isAfter(today)) throw new BadRequestException("SUB_ANSWER_DAY", "Choisissez un jour déjà passé, ou aujourd'hui.");
        if (page == null || page.isEmpty()) throw new BadRequestException("SUB_ANSWER_PAPER", "Ajoutez la photo du relevé signé : c'est elle qui ferme la discussion.");
        if (!jdbc.queryForList("select 1 from sub_dispute where contract_id = ? and status = 'OPEN'", contractId).isEmpty()) {
            throw new BusinessRuleException("SUB_ANSWER_OPEN", "Il conteste encore une ligne. Décidez-la d'abord, puis redonnez-lui le relevé.");
        }
        Account.Lines a = query.account(me, h);
        UUID document = papers.keep(auth, h.projectId(), "01_ADMIN.MARCHE", "Relevé signé " + h.reference(), DocType.MARCHE, page);
        jdbc.update("insert into sub_statement_answer (id, org_id, contract_id, said_on, works, due, document_id, created_by) values (?, ?, ?, ?, ?, ?, ?, ?)",
                r.id(), me.getOrgId(), contractId, day, a.worksTtc(), a.due(), document, me.getId());
        audit.log("SUB_STATEMENT_AGREED", "sub_contract", contractId, "{\"due\":\"" + a.due() + "\"}");
    }

    @Transactional
    public void contest(Authentication auth, AppUser me, UUID contractId, NewDispute r, MultipartFile paper) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        contest(me, h, r, me.getId(), null, () -> paper == null || paper.isEmpty() ? null : papers.keep(auth, h.projectId(), "01_ADMIN.MARCHE", "Contestation " + h.reference(), DocType.MARCHE, paper));
    }

    /**
     * T431 (FF6, RL8): he says no from his own phone. org, firm and person: those of his token, never of the request. The same rules as at the office: a contested deduction waits for a person who decides (AS4),
     * and the office reads it on « Accueil ». « Autre chose » is not a line of his account: he says it to the office.
     */
    @Transactional
    public void contestHimself(UUID org, UUID firm, UUID person, UUID contractId, NewDispute r) {
        Header h = jdbc.query(SubcontractAccess.HEADER_SQL + " and c.party_id = ? and c.id = ?", (rs, i) -> SubcontractAccess.header(rs), org, true, null, SubcontractAccess.READ, firm, contractId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_DISPUTE_LINE", "Cette ligne n'est plus sur votre compte."));
        if (r == null || !List.of("ATTACHMENT", "CHARGE", "PAYMENT").contains(String.valueOf(r.kind())) || r.refId() == null) throw new BadRequestException("SUB_ANSWER_INVALID", "Choisissez la ligne.");
        AppUser office = new AppUser();                                          // these readings ask the company only, as in HisAccount
        office.setOrgId(org);
        contest(office, h, r, null, person, () -> null);
    }

    private void contest(AppUser me, Header h, NewDispute r, UUID typedBy, UUID saidBy, java.util.function.Supplier<UUID> page) {
        UUID contractId = h.id();
        if (r == null || r.id() == null || r.kind() == null) throw new BadRequestException("SUB_ANSWER_INVALID", "Choisissez la ligne qu'il conteste.");
        String reason = r.reason() == null ? "" : r.reason().trim();
        if (reason.length() < 3 || reason.length() > 500) throw new BadRequestException("SUB_DISPUTE_REASON", "Écrivez ce qu'il dit : 3 à 500 lettres.");
        lock(contractId);
        if (!jdbc.queryForList("select 1 from sub_dispute where id = ? and contract_id = ?", r.id(), contractId).isEmpty()) return;
        Choice line = "OTHER".equals(r.kind()) ? new Choice("OTHER", null, null, "Autre chose", null)
                : choices(me, h).stream().filter(c -> c.kind().equals(r.kind()) && c.refId().equals(r.refId())).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_DISPUTE_LINE", "Cette ligne n'est plus sur son relevé. Rechargez la page."));
        UUID document = page.get();
        String text = line.text().length() > 300 ? line.text().substring(0, 300) : line.text();
        try {
            jdbc.update("""
                    insert into sub_dispute (id, org_id, contract_id, kind, attachment_id, charge_id, movement_id, line_text, amount, reason, document_id, created_by, said_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, r.id(), me.getOrgId(), contractId, line.kind(), ref(line, "ATTACHMENT"), ref(line, "CHARGE"), ref(line, "PAYMENT"), text, line.amount(), reason, document, typedBy, saidBy);
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUB_DISPUTE_TWICE", "Cette ligne est déjà contestée. Rechargez la page.");
        }
        if ("CHARGE".equals(line.kind())) {                                       // AS4: visible, and not deducted until a person decides
            jdbc.update("update sub_charge set decision = 'ASK', decided_by = null, decided_at = now(), version = version + 1 where id = ? and org_id = ?", line.refId(), me.getOrgId());
        }
        audit.logAs(me.getOrgId(), typedBy, "SUB_LINE_CONTESTED", "sub_contract", contractId, "{\"kind\":\"" + line.kind() + "\",\"himself\":" + (saidBy != null) + "}");
    }

    /** KEPT: the line was right, a deduction counts again. CORRECTED: he is right, a deduction is given up; work and payments are corrected where they were typed. */
    @Transactional
    public void decide(AppUser me, UUID disputeId, Decision r) {
        UUID contract = jdbc.queryForList("select contract_id from sub_dispute where id = ? and org_id = ?", UUID.class, disputeId, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_DISPUTE_NOT_FOUND", "Contestation introuvable."));
        Header h = access.header(me, contract, SubcontractAccess.VALIDATE);
        if (r == null || !List.of("KEPT", "CORRECTED").contains(String.valueOf(r.decision()))) throw new BadRequestException("SUB_DISPUTE_DECISION", "Choisissez « On garde la ligne » ou « Il a raison ».");
        String answer = r.answer() == null ? "" : r.answer().trim();
        if (answer.length() < 3 || answer.length() > 500) throw new BadRequestException("SUB_DISPUTE_ANSWER", "Écrivez votre réponse : il la lira sur son relevé.");
        lock(h.id());
        record Line(String status, UUID charge, Integer version) {}
        Line line = jdbc.queryForObject("select d.status, d.charge_id, c.version from sub_dispute d left join sub_charge c on c.id = d.charge_id where d.id = ?",
                (rs, n) -> new Line(rs.getString(1), rs.getObject(2, UUID.class), rs.getObject(3, Integer.class)), disputeId);
        if (!"OPEN".equals(line.status())) throw new BusinessRuleException("SUB_DISPUTE_DONE", "Cette ligne est déjà décidée. Rechargez la page.");
        if (line.charge() != null) {                                              // the one place that decides a deduction; it closes the dispute too
            charges.decide(me, line.charge(), new ChargeService.DecideRequest("KEPT".equals(r.decision()) ? "DEDUCT" : "OFFERED", null, answer, line.version()));
        } else {
            jdbc.update("update sub_dispute set status = ?, answer = ?, decided_by = ?, decided_at = now() where id = ? and status = 'OPEN'", r.decision(), answer, me.getId(), disputeId);
        }
        audit.log("SUB_DISPUTE_DECIDED", "sub_contract", h.id(), "{\"decision\":\"" + r.decision() + "\"}");
    }

    private static UUID ref(Choice c, String kind) { return kind.equals(c.kind()) ? c.refId() : null; }

    private void lock(UUID contractId) { jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 169))", contractId.toString()); }
}
