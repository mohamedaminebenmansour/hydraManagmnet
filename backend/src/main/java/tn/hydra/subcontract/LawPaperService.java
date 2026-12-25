package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * T166 (docs/modules/subcontract/papiers-du-sous-traitant.md PL-1, PL-2): the guarantee of a contract, and « ses ouvriers sont payés » for each situation.
 * A person says it and joins the paper. Nothing here refuses a payment, and no name and no wage of his workers is kept.
 */
@Service
public class LawPaperService {

    /** answer: GIVEN, MISSING, NOT_NEEDED; null when nobody said. ended: its last day is over. */
    public record Guarantee(String answer, BigDecimal amount, LocalDate until, boolean ended, UUID documentId, String by, OffsetDateTime at, int version) {}

    /** answer: YES, NO; null when nobody said. */
    public record Situation(UUID id, int number, LocalDate to, String answer, UUID documentId, String by, OffsetDateTime at, int version) {}

    public record Page(Guarantee guarantee, List<Situation> situations, boolean canWrite) {}

    /** answer null: « on ne sait pas encore », the answer is taken back. version: the one that was read, 0 when nobody had said. */
    public record GuaranteeChange(String answer, BigDecimal amount, LocalDate until, Integer version) {}

    public record WageChange(String answer, Integer version) {}

    private static final BigDecimal MOST = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final PaperFiling papers;
    private final EventLogService audit;

    public LawPaperService(JdbcTemplate jdbc, SubcontractAccess access, PaperFiling papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        Guarantee g = jdbc.query("""
                select g.answer, g.amount, g.until, g.document_id, coalesce(u.full_name, u.email), g.said_at, g.version
                  from sub_guarantee g join app_user u on u.id = g.said_by where g.contract_id = ? and g.org_id = ?
                """, (rs, n) -> {
            LocalDate until = SubcontractAccess.day(rs.getDate(3));
            return new Guarantee(rs.getString(1), rs.getBigDecimal(2), until, until != null && until.isBefore(today), rs.getObject(4, UUID.class), rs.getString(5),
                    rs.getObject(6, OffsetDateTime.class), rs.getInt(7));
        }, contractId, me.getOrgId()).stream().findFirst().orElse(new Guarantee(null, null, null, false, null, null, null, 0));
        List<Situation> all = jdbc.query("""
                select a.id, a.number, a.period_end, w.answer, w.document_id, coalesce(u.full_name, u.email), w.said_at, coalesce(w.version, 0)
                  from sub_attachment a left join sub_wage_word w on w.attachment_id = a.id left join app_user u on u.id = w.said_by
                 where a.contract_id = ? and a.org_id = ? and a.status = 'VALIDATED' and a.archived_at is null and not a.opening order by a.number desc
                """, (rs, n) -> new Situation(rs.getObject(1, UUID.class), rs.getInt(2), SubcontractAccess.day(rs.getDate(3)), rs.getString(4), rs.getObject(5, UUID.class),
                rs.getString(6), rs.getObject(7, OffsetDateTime.class), rs.getInt(8)), contractId, me.getOrgId());
        return new Page(g, all, access.may(me, h.projectId(), SubcontractAccess.WRITE));
    }

    @Transactional
    public void guarantee(AppUser me, UUID contractId, GuaranteeChange r) {
        access.header(me, contractId, SubcontractAccess.WRITE);
        String answer = answer(r == null ? null : r.answer(), List.of("GIVEN", "MISSING", "NOT_NEEDED"));
        boolean given = "GIVEN".equals(answer);
        BigDecimal amount = given ? r.amount() : null;
        LocalDate until = given ? r.until() : null;
        if (amount != null && (amount.signum() <= 0 || amount.compareTo(MOST) >= 0 || amount.stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("SUB_GUARANTEE_AMOUNT", "Le montant de la garantie est positif, avec trois décimales au plus.");
        }
        if (until != null && (until.getYear() < 2000 || until.getYear() > 2100)) throw new BadRequestException("SUB_GUARANTEE_DATE", "Vérifiez la date de fin de la garantie.");
        int seen = r == null || r.version() == null ? 0 : r.version();
        int done = seen == 0
                ? answer == null ? 1 : jdbc.update("insert into sub_guarantee (org_id, contract_id, answer, amount, until, said_by) values (?, ?, ?, ?, ?, ?) on conflict (contract_id) do nothing",
                        me.getOrgId(), contractId, answer, amount, ContractService.date(until), me.getId())
                : answer == null ? jdbc.update("delete from sub_guarantee where contract_id = ? and version = ?", contractId, seen)
                : jdbc.update("update sub_guarantee set answer = ?, amount = ?, until = ?, said_by = ?, said_at = now(), version = version + 1 where contract_id = ? and version = ?",
                        answer, amount, ContractService.date(until), me.getId(), contractId, seen);
        if (done != 1) ContractService.changed();
        audit.log("SUB_GUARANTEE_SAID", "sub_contract", contractId, "{\"answer\":\"" + answer + "\"}");
    }

    @Transactional
    public void workers(AppUser me, UUID attachmentId, WageChange r) {
        Header h = situation(me, attachmentId);
        String answer = answer(r == null ? null : r.answer(), List.of("YES", "NO"));
        int seen = r == null || r.version() == null ? 0 : r.version();
        int done = seen == 0
                ? answer == null ? 1 : jdbc.update("insert into sub_wage_word (org_id, contract_id, attachment_id, answer, said_by) values (?, ?, ?, ?, ?) on conflict (attachment_id) do nothing",
                        me.getOrgId(), h.id(), attachmentId, answer, me.getId())
                : answer == null ? jdbc.update("delete from sub_wage_word where attachment_id = ? and version = ?", attachmentId, seen)
                : jdbc.update("update sub_wage_word set answer = ?, said_by = ?, said_at = now(), version = version + 1 where attachment_id = ? and version = ?",
                        answer, me.getId(), attachmentId, seen);
        if (done != 1) ContractService.changed();
        audit.log("SUB_WORKERS_PAID_SAID", "sub_contract", h.id(), "{\"attachment\":\"" + attachmentId + "\",\"answer\":\"" + answer + "\"}");
    }

    @Transactional
    public void guaranteePaper(Authentication auth, AppUser me, UUID contractId, MultipartFile file) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        said("select count(*) from sub_guarantee where contract_id = ? and answer = 'GIVEN'", contractId, "Dites d'abord que la garantie est reçue, puis ajoutez son papier.");
        UUID document = papers.file(auth, h.projectId(), "01_ADMIN.MARCHE", "Garantie " + h.reference(), DocType.MARCHE, file);
        // Another scan replaces the link; the first document stays in Documents.
        jdbc.update("update sub_guarantee set document_id = ?, version = version + 1 where contract_id = ?", document, contractId);
    }

    @Transactional
    public void workersPaper(Authentication auth, AppUser me, UUID attachmentId, MultipartFile file) {
        Header h = situation(me, attachmentId);
        said("select count(*) from sub_wage_word where attachment_id = ? and answer = 'YES'", attachmentId, "Dites d'abord que ses ouvriers sont payés, puis ajoutez son papier.");
        Integer number = jdbc.queryForObject("select number from sub_attachment where id = ?", Integer.class, attachmentId);
        UUID document = papers.file(auth, h.projectId(), "01_ADMIN.MARCHE", "Ouvriers payés " + h.reference() + " situation " + number, DocType.MARCHE, file);
        jdbc.update("update sub_wage_word set document_id = ?, version = version + 1 where attachment_id = ?", document, attachmentId);
    }

    /** Only a validated situation is about to be paid. The starting position is work of before HYDRA. */
    private Header situation(AppUser me, UUID attachmentId) {
        Header h = access.headerOf(me, "sub_attachment", attachmentId, SubcontractAccess.WRITE);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select status = 'VALIDATED' and not opening from sub_attachment where id = ?", Boolean.class, attachmentId))) {
            throw new BusinessRuleException("SUB_WORKERS_NOT_VALIDATED", "Validez d'abord cette situation.");
        }
        return h;
    }

    private void said(String count, UUID id, String text) {
        if (jdbc.queryForObject(count, Integer.class, id) == 0) throw new BusinessRuleException("SUB_PAPER_ANSWER_FIRST", text);
    }

    private static String answer(String given, List<String> known) {
        if (given != null && !known.contains(given)) throw new BadRequestException("SUB_PAPER_ANSWER", "Réponse inconnue : rechargez la page.");
        return given;
    }
}
