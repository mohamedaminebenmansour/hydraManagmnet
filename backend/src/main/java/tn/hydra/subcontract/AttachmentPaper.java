package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.proof.PaperProofs;
import tn.hydra.proof.ProofSheet;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/** T366 (docs/modules/subcontract/attachement-papier.md): one attachement with the metres behind it, on the screen and on the paper that he signs. */
@Service
public class AttachmentPaper {

    /** One line of his contract: before this paper, on it, after it. price and amount: of his contract, never of the client. */
    record Line(String code, String designation, String unit, BigDecimal contract, BigDecimal before, BigDecimal period, BigDecimal after, BigDecimal price, BigDecimal amount) {}

    /** checkedBy: who validated it; null while it is a draft. */
    record Paper(String company, Header head, int number, LocalDate end, boolean opening, String note, String checkedBy, LocalDate checkedOn, List<Line> lines, ProofSheet.Sheet sheet) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AttachmentService attachments;
    private final ProofSheet proofs;

    public AttachmentPaper(JdbcTemplate jdbc, SubcontractAccess access, AttachmentService attachments, ProofSheet proofs) {
        this.jdbc = jdbc;
        this.access = access;
        this.attachments = attachments;
        this.proofs = proofs;
    }

    /** The metres of a validated attachement, or those that a draft would hold today. */
    @Transactional(readOnly = true)
    public ProofSheet.Sheet sheet(AppUser me, UUID id) { return proofs.of(me, PaperProofs.Side.SUB, id, attachments.next(me, id)); }

    @Transactional(readOnly = true)
    public byte[] pdf(AppUser me, UUID id) { return AttachmentPdf.write(read(me, id), LocalDateTime.now(SubcontractAccess.TUNIS)); }

    String fileName(AppUser me, UUID id) {
        Header h = access.headerOf(me, "sub_attachment", id, SubcontractAccess.READ);
        Integer number = jdbc.queryForObject("select number from sub_attachment where id = ?", Integer.class, id);
        return "attachement-" + number + "-" + h.reference().replaceAll("[^A-Za-z0-9-]+", "-") + ".pdf";
    }

    private Paper read(AppUser me, UUID id) {
        Header h = access.headerOf(me, "sub_attachment", id, SubcontractAccess.READ);
        String company = jdbc.queryForObject("select coalesce(nullif(trim(c.raison_sociale), ''), o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId());
        List<Line> lines = jdbc.query("""
                select coalesce(l.code, l.position::text), l.designation, l.unit, l.quantity + coalesce((select sum(d.quantity_delta) from sub_amendment_line d where d.contract_line_id = l.id), 0),
                       coalesce((select sum(q.quantity) from sub_attachment_line q join sub_attachment b on b.id = q.attachment_id
                                  where q.contract_line_id = l.id and b.status = 'VALIDATED' and b.archived_at is null and b.number < a.number), 0) as before,
                       coalesce(n.quantity, 0) as period, l.unit_price
                  from sub_attachment a join sub_contract_line l on l.contract_id = a.contract_id left join sub_attachment_line n on n.attachment_id = a.id and n.contract_line_id = l.id
                 where a.id = ? order by l.position
                """, (rs, i) -> {
            BigDecimal before = rs.getBigDecimal(5), period = rs.getBigDecimal(6), price = rs.getBigDecimal(7), after = before.add(period);
            return new Line(rs.getString(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), before, period, after, price,
                    Account.money(after.multiply(price)).subtract(Account.money(before.multiply(price))));   // the same rounding as the page of the contract
        }, id);
        ProofSheet.Sheet sheet = sheet(me, id);
        return jdbc.queryForObject("""
                select a.number, a.period_end, a.opening, a.note, case when a.status = 'VALIDATED' then coalesce(u.full_name, u.email, '') end, (a.validated_at at time zone 'Africa/Tunis')::date
                  from sub_attachment a left join app_user u on u.id = a.validated_by where a.id = ?
                """, (rs, i) -> new Paper(company, h, rs.getInt(1), rs.getObject(2, LocalDate.class), rs.getBoolean(3), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class), lines, sheet), id);
    }
}
