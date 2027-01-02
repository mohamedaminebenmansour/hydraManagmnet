package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.ContractService.LineRequest;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T24b (spec ST13): the avenant. Once an attachement is validated, the contract changes only here: a quantity moved on a line
 * (plus or minus, never below what is already validated) and new lines. The line itself is never rewritten; an avenant is final.
 */
@Service
public class AmendmentService {

    /** A quantity moved on an existing line. */
    public record Delta(UUID contractLineId, BigDecimal quantity) {}

    public record AmendmentRequest(LocalDate signedOn, String object, List<Delta> deltas, List<LineRequest> lines, Integer version) {}

    /** One avenant as the page shows it: what it moved, what it added, and the change of the contract amount. */
    public record AmendmentRow(UUID id, int number, LocalDate signedOn, String object, BigDecimal amount, List<String> changes,
                               String createdBy, OffsetDateTime createdAt, UUID documentId) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractService contracts;
    private final AccountQuery query;
    private final EventLogService audit;
    private final ContractFacts facts;

    public AmendmentService(JdbcTemplate jdbc, SubcontractAccess access, ContractService contracts, AccountQuery query, EventLogService audit, ContractFacts facts) {
        this.facts = facts;
        this.jdbc = jdbc;
        this.access = access;
        this.contracts = contracts;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AppUser me, UUID contractId, AmendmentRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        if (r.version() == null || r.version() != h.version()) ContractService.changed();
        if (!contracts.validated(me, contractId) && !contracts.signed(me, contractId)) {
            throw new BusinessRuleException("SUBCONTRACT_NO_AMENDMENT_YET",
                    "Le contrat n'est pas signé et aucun attachement n'est validé : modifiez directement le contrat (« Modifier le contrat »).");
        }
        String object = object(r.object());
        date(h, r.signedOn());
        List<Delta> deltas = r.deltas() == null ? List.of() : r.deltas().stream().filter(d -> d.quantity() != null && d.quantity().signum() != 0).toList();
        List<LineRequest> added = r.lines() == null ? List.of() : r.lines();
        if (deltas.isEmpty() && added.isEmpty()) {
            throw new BadRequestException("SUBCONTRACT_AMENDMENT_EMPTY", "Un avenant change au moins une quantité ou ajoute une ligne.");
        }
        Map<UUID, AccountQuery.Line> lines = new HashMap<>();
        for (AccountQuery.Line l : query.lines(me, contractId)) lines.put(l.id(), l);
        for (Delta d : deltas) {
            AccountQuery.Line l = lines.get(d.contractLineId());
            if (l == null) throw new BadRequestException("SUBCONTRACT_LINE_UNKNOWN", "Ligne de contrat inconnue : rechargez la page.");
            if (d.quantity().abs().compareTo(MAX) >= 0 || d.quantity().stripTrailingZeros().scale() > 4) {
                throw new BadRequestException("SUBCONTRACT_LINE_INVALID", "« " + l.designation() + " » : quatre décimales au plus.");
            }
            BigDecimal after = l.quantity().add(d.quantity());
            if (after.signum() <= 0 || after.compareTo(l.done()) < 0) {
                throw new BusinessRuleException("SUBCONTRACT_AMENDMENT_BELOW_DONE", "« " + l.designation() + " » : la quantité du contrat deviendrait "
                        + AttachmentService.qty(after) + " " + l.unit() + ", moins que le cumul validé (" + AttachmentService.qty(l.done()) + ").");
            }
        }
        ContractService.checkLines(added, lines.size() + 1);
        contracts.checkArticles(me, h.projectId(), added);
        UUID id = open(me, h, r.signedOn(), object);
        for (Delta d : deltas) {
            jdbc.update("insert into sub_amendment_line (org_id, amendment_id, contract_line_id, quantity_delta) values (?, ?, ?, ?)",
                    me.getOrgId(), id, d.contractLineId(), d.quantity());
        }
        int position = jdbc.queryForObject("select coalesce(max(position), 0) from sub_contract_line where contract_id = ?", Integer.class, contractId);
        for (LineRequest l : added) contracts.insertLine(me, contractId, ++position, l, id);
        return id;
    }

    /** The avenant itself, without what it changes: a quantity and a line here, an answer of the contract in {@link FactService} (T177). One at a time per contract: its number follows the last one. */
    UUID open(AppUser me, Header h, LocalDate signedOn, String text) {
        String object = object(text);
        date(h, signedOn);
        jdbc.queryForObject("select id from sub_contract where id = ? and org_id = ? for update", UUID.class, h.id(), me.getOrgId());
        int number = jdbc.queryForObject("select coalesce(max(number), 0) + 1 from sub_amendment where contract_id = ? and org_id = ?", Integer.class, h.id(), me.getOrgId());
        UUID id = jdbc.queryForObject("insert into sub_amendment (org_id, contract_id, number, signed_on, object, created_by) values (?, ?, ?, ?, ?, ?) returning id",
                UUID.class, me.getOrgId(), h.id(), number, Date.valueOf(signedOn), object, me.getId());
        jdbc.update("update sub_contract set version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", me.getId(), h.id(), me.getOrgId());
        // T442: the signed avenant answers the question of the work above the contract.
        jdbc.update("update sub_attachment set over_asked_by = null, over_asked_at = null, over_reason = null, version = version + 1, updated_at = now() where contract_id = ? and org_id = ? and status = 'DRAFT' and over_asked_by is not null", h.id(), me.getOrgId());
        audit.log("SUBCONTRACT_AMENDED", "sub_contract", h.id(), "{\"number\":" + number + "}");
        return id;
    }

    private static String object(String text) {
        String object = ContractService.clean(text);
        if (object.length() < 2 || object.length() > 300) throw new BadRequestException("SUBCONTRACT_AMENDMENT_OBJECT", "Dites l'objet de l'avenant (2 à 300 caractères).");
        return object;
    }

    private static void date(Header h, LocalDate day) {
        if (day == null || day.isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || day.getYear() < 2000 || h.signedOn() != null && day.isBefore(h.signedOn())) {
            throw new BadRequestException("SUBCONTRACT_AMENDMENT_DATE", "La date de l'avenant est entre la signature du contrat et aujourd'hui.");
        }
    }

    /** The avenants of a contract, newest first, each with its lines in words. */
    List<AmendmentRow> list(UUID orgId, UUID contractId) {
        Map<UUID, List<String>> changes = new HashMap<>();
        Map<UUID, Integer> numbers = new HashMap<>();
        jdbc.query("select id, number from sub_amendment where contract_id = ?", rs -> { numbers.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, contractId);
        if (!numbers.isEmpty()) {
            List<ContractFacts.Fact> facts = this.facts.all(orgId, contractId);
            numbers.forEach((a, n) -> facts.stream().filter(f -> "AMENDMENT".equals(f.source()) && n.equals(f.amendment()))
                    .forEach(f -> changes.computeIfAbsent(a, k -> new ArrayList<>()).add(FactWords.label(f.kind()) + " : " + FactWords.said(f))));
        }
        Map<UUID, BigDecimal> amounts = new HashMap<>();
        jdbc.query("""
                select d.amendment_id, l.designation, l.unit, d.quantity_delta, round(d.quantity_delta * l.unit_price, 3)
                  from sub_amendment_line d join sub_contract_line l on l.id = d.contract_line_id
                 where l.contract_id = ? order by l.position
                """, rs -> {
            UUID a = rs.getObject(1, UUID.class);
            BigDecimal q = rs.getBigDecimal(4);
            changes.computeIfAbsent(a, k -> new ArrayList<>()).add(rs.getString(2) + " : " + (q.signum() > 0 ? "+" : "−")
                    + AttachmentService.qty(q.abs()) + " " + rs.getString(3));
            amounts.merge(a, rs.getBigDecimal(5), BigDecimal::add);
        }, contractId);
        jdbc.query("""
                select l.amendment_id, l.designation, l.unit, l.quantity, round(l.quantity * l.unit_price, 3)
                  from sub_contract_line l where l.contract_id = ? and l.amendment_id is not null order by l.position
                """, rs -> {
            UUID a = rs.getObject(1, UUID.class);
            changes.computeIfAbsent(a, k -> new ArrayList<>()).add("Nouvelle ligne : " + rs.getString(2) + ", " + AttachmentService.qty(rs.getBigDecimal(4))
                    + " " + rs.getString(3));
            amounts.merge(a, rs.getBigDecimal(5), BigDecimal::add);
        }, contractId);
        return jdbc.query("""
                select a.id, a.number, a.signed_on, a.object, coalesce(u.full_name, u.email), a.created_at, a.document_id
                  from sub_amendment a left join app_user u on u.id = a.created_by
                 where a.contract_id = ? order by a.number desc
                """, (rs, n) -> {
            UUID a = rs.getObject(1, UUID.class);
            return new AmendmentRow(a, rs.getInt(2), rs.getDate(3).toLocalDate(), rs.getString(4), amounts.getOrDefault(a, BigDecimal.ZERO),
                    changes.getOrDefault(a, List.of()), rs.getString(5), rs.getObject(6, OffsetDateTime.class), rs.getObject(7, UUID.class));
        }, contractId);
    }
}
