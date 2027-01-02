package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.DraftPaper;
import tn.hydra.common.DraftPaper.Missing;
import tn.hydra.common.DraftPaper.Paper;
import tn.hydra.guard.Control;
import tn.hydra.subcontract.AttachmentService.AttachmentRequest;
import tn.hydra.subcontract.AttachmentService.Preview;
import tn.hydra.subcontract.AttachmentService.PreviewLine;
import tn.hydra.subcontract.AttachmentService.Qty;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T380 (docs/modules/market/papiers-du-mois.md PM2 to PM8): the attachement of the month of one subcontractor, from what the chantier accepted for him. It writes a draft, never more. */
@Component
public class ContractDraft {

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final AttachmentService papers;

    public ContractDraft(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, AttachmentService papers) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.papers = papers;
    }

    /** The contracts of this chantier that this person may write. */
    public List<UUID> mine(AppUser me, UUID site) {
        if (!access.has(me, SubcontractAccess.WRITE)) return List.of();
        return access.headers(me, SubcontractAccess.WRITE).stream().filter(h -> h.projectId().equals(site)).map(Header::id).toList();
    }

    @Transactional(readOnly = true)
    public DraftPaper of(AppUser me, UUID contract, LocalDate end) {
        Header h = access.header(me, contract, SubcontractAccess.WRITE);
        Paper last = paper(me, h, "VALIDATED"), draft = paper(me, h, "DRAFT");
        List<PreviewLine> site = papers.preview(me, contract, List.of(), end).lines();
        Map<UUID, BigDecimal> written = draft == null ? Map.of() : jdbc.query("select contract_line_id, quantity from sub_attachment_line where attachment_id = ?", (rs, n) -> new Qty(rs.getObject(1, UUID.class), rs.getBigDecimal(2)), draft.id()).stream()
                .collect(Collectors.toMap(Qty::contractLineId, Qty::quantity, BigDecimal::add));
        List<Qty> typed = draft == null ? take(site) : written.entrySet().stream().map(e -> new Qty(e.getKey(), e.getValue())).toList();
        Preview p = papers.preview(me, contract, typed, draft == null ? end : draft.end());
        List<Missing> missing = new ArrayList<>();
        if (!typed.isEmpty()) p.points().forEach(x -> missing.add(new Missing(x.text(), x.mode() == Control.Mode.BLOCK)));
        if (!typed.isEmpty()) p.warnings().forEach(w -> missing.add(new Missing(w, false)));
        p.rock().forEach(w -> missing.add(new Missing(w, false)));
        for (PreviewLine l : site) {
            String name = "« " + l.designation() + " » : ";
            if (l.unnamed() != null && l.unnamed().signum() > 0) missing.add(new Missing(name + said(l.unnamed(), l) + " acceptés sans dire qui les a faits. Dites-le sur la saisie, sinon ils ne sont pas à lui.", false));
            if (draft != null && l.onSite() != null) {
                BigDecimal more = (l.toTake() == null ? BigDecimal.ZERO : l.toTake()).subtract(written.getOrDefault(l.contractLineId(), BigDecimal.ZERO));
                if (more.signum() != 0) missing.add(new Missing(name + "le chantier a " + said(more.abs(), l) + (more.signum() > 0 ? " de plus" : " de moins") + " que ce brouillon.", false));
            }
            if (l.toTake() == null && l.onSite() != null && l.onSite().compareTo(l.before()) < 0) {
                missing.add(new Missing(name + said(l.before(), l) + " déjà payés, " + said(l.onSite(), l) + " acceptés sur le chantier pour lui. Vérifiez : rien n'est repris tout seul.", false));
            }
        }
        twice(me, h, missing);
        List<DraftPaper.Line> lines = p.lines().stream().filter(l -> l.period().signum() != 0).map(l -> new DraftPaper.Line(l.designation(), l.unit(), l.before(), l.period(), l.after(), l.unitPrice(), l.periodAmount())).toList();
        return new DraftPaper(h.id(), false, h.partyName(), h.reference(), h.priceBasis(), DraftPaper.state(last, draft, end, !lines.isEmpty()), last, draft, lines, p.periodAmount(), missing, query.account(me, h).left());
    }

    private static List<Qty> take(List<PreviewLine> site) { return site.stream().filter(l -> l.toTake() != null).map(l -> new Qty(l.contractLineId(), l.toTake())).toList(); }

    private static String said(BigDecimal q, PreviewLine l) { return AttachmentService.qty(q) + " " + l.unit(); }

    /** QT3: two lines of the contract on one article cannot be told apart; a person types them. */
    private void twice(AppUser me, Header h, List<Missing> missing) {
        List<AccountQuery.Line> all = query.lines(me, h.id()).stream().filter(l -> l.articleId() != null).toList();
        List<String> names = all.stream().filter(l -> all.stream().filter(x -> x.articleId().equals(l.articleId())).count() > 1).map(AccountQuery.Line::designation).distinct().toList();
        if (!names.isEmpty()) missing.add(new Missing("Deux lignes du contrat sur le même article : leurs quantités se saisissent à la main (" + String.join(", ", names) + ").", false));
    }

    private Paper paper(AppUser me, Header h, String status) {
        return jdbc.query("select id, number, period_end from sub_attachment where org_id = ? and contract_id = ? and status = ? and archived_at is null order by period_end desc, number desc limit 1",
                (rs, n) -> new Paper(rs.getObject(1, UUID.class), rs.getInt(2), rs.getDate(3).toLocalDate()), me.getOrgId(), h.id(), status).stream().findFirst().orElse(null);
    }

    /** PM5: a draft, checked as if a person had typed it. */
    @Transactional
    public UUID prepare(AppUser me, UUID contract, LocalDate end) {
        List<Qty> lines = take(papers.preview(me, contract, List.of(), end).lines());
        if (lines.isEmpty()) throw new BusinessRuleException("NOTHING_NEW", "Rien de nouveau pour lui sur le chantier depuis le dernier attachement.");
        return papers.open(me, contract, new AttachmentRequest(end, null, lines, null));
    }
}
