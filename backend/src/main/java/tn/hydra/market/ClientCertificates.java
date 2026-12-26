package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.user.AppUser;
import tn.hydra.withholding.WithholdingService;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** T102 (docs/modules/cash/retenue-a-la-source.md RS12): the certificates the clients owe us for the tax they kept. The amounts are those of the décomptes, never typed twice. */
@Service
public class ClientCertificates {

    public record Certificate(UUID id, String number, LocalDate issuedOn, BigDecimal amount, BigDecimal vatAmount, String note, String by) {}

    /** state: NOT_PAID (nothing to ask yet), TO_CLAIM, GAP (the papers do not add up to the décompte) or RECEIVED. */
    public record Row(UUID billId, UUID marketId, String market, UUID partyId, String client, String project, int number, LocalDate paidOn, BigDecimal tax, BigDecimal vat,
                      BigDecimal receivedTax, BigDecimal receivedVat, String state, List<Certificate> certificates) {}

    /** missing: tax and TVA kept on paid décomptes without a paper. mayWrite: this person may record one. */
    public record Board(BigDecimal missing, boolean mayWrite, List<Row> rows) {}

    public record Received(UUID billId, String number, LocalDate issuedOn, BigDecimal amount, BigDecimal vatAmount, String note) {}

    private static final BigDecimal ROUNDING = new BigDecimal("0.010");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final MarketQuery query;
    private final EventLogService audit;

    public ClientCertificates(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, MarketQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.query = query;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Board board(AppUser me) {
        List<Row> rows = new ArrayList<>();
        Map<UUID, List<Certificate>> papers = papers(me);
        boolean mayWrite = false;
        Predicate<Header> may = bills.mayEach(me, MarketAccess.WRITE);
        for (Header h : access.headers(me, MarketAccess.READ)) {
            rows.addAll(rows(me, h, papers));
            mayWrite = mayWrite || may.test(h);
        }
        BigDecimal missing = rows.stream().filter(r -> "TO_CLAIM".equals(r.state()) || "GAP".equals(r.state()))
                .map(r -> r.tax().add(r.vat()).subtract(r.receivedTax()).subtract(r.receivedVat()).max(BigDecimal.ZERO)).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Board(missing, mayWrite, rows);
    }

    private List<Row> rows(AppUser me, Header h, Map<UUID, List<Certificate>> papers) {
        Map<UUID, MarketBills.Bill> paid = new HashMap<>();
        for (MarketBills.Bill b : bills.billsOf(me, h)) if (b.id() != null) paid.put(b.id(), b);
        List<Row> out = new ArrayList<>();
        for (DecompteRow d : query.decomptes(me, h.id())) {
            if (d.figures() == null || d.opening() || d.figures().rs().add(d.figures().vatWithheld()).signum() <= 0) continue;
            List<Certificate> mine = papers.getOrDefault(d.id(), List.of());
            BigDecimal tax = mine.stream().map(Certificate::amount).reduce(BigDecimal.ZERO, BigDecimal::add), vat = mine.stream().map(Certificate::vatAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            MarketBills.Bill b = paid.get(d.id());
            boolean money = b != null && (b.paidOn() != null || b.paid().signum() > 0);
            out.add(new Row(d.id(), h.id(), h.reference(), h.partyId(), h.partyName(), h.projectName(), d.number(), b == null ? null : b.paidOn(), d.figures().rs(), d.figures().vatWithheld(), tax, vat,
                    state(money, !mine.isEmpty(), d.figures().rs().subtract(tax), d.figures().vatWithheld().subtract(vat)), mine));
        }
        return out;
    }

    static String state(boolean paid, boolean paper, BigDecimal taxGap, BigDecimal vatGap) {
        if (!paper) return paid ? "TO_CLAIM" : "NOT_PAID";
        return taxGap.abs().compareTo(ROUNDING) > 0 || vatGap.abs().compareTo(ROUNDING) > 0 ? "GAP" : "RECEIVED";
    }

    private Map<UUID, List<Certificate>> papers(AppUser me) {
        Map<UUID, List<Certificate>> out = new HashMap<>();
        jdbc.query("""
                select c.decompte_id, c.id, c.number, c.issued_on, c.amount, c.vat_amount, c.note, coalesce(u.full_name, u.email)
                  from withholding_certificate c left join app_user u on u.id = c.created_by
                 where c.org_id = ? and c.direction = 'RECEIVED' and c.cancelled_at is null order by c.issued_on
                """, rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Certificate(rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class),
                    rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getString(7), rs.getString(8)));
        }, me.getOrgId());
        return out;
    }

    /** A difference with the décompte is said on the page, never refused: the client's paper is what counts for the tax office. */
    @Transactional
    public UUID receive(AppUser me, Received r) {
        if (r == null || r.billId() == null) throw new BadRequestException("CERTIFICATE_BILL", "Choisissez le décompte.");
        Header h = writable(me, r.billId());
        String number = WithholdingService.number(r.number()), note = WithholdingService.note(r.note());
        WithholdingService.issued(r.issuedOn());
        BigDecimal tax = money(r.amount()), vat = money(r.vatAmount());
        if (tax.add(vat).signum() <= 0) throw new BadRequestException("CERTIFICATE_AMOUNT", "Recopiez le montant de l'attestation.");
        jdbc.queryForList("select id from organization where id = ? for no key update", me.getOrgId());
        if (query.decomptes(me, h.id()).stream().noneMatch(d -> d.id().equals(r.billId()) && d.figures() != null)) {
            throw new BusinessRuleException("CERTIFICATE_BILL_DRAFT", "Ce décompte est encore un brouillon : l'attestation vient après son paiement.");
        }
        WithholdingService.refuseTwice(jdbc, me.getOrgId(), "RECEIVED", h.partyId(), number);
        UUID id = jdbc.queryForObject("""
                insert into withholding_certificate (org_id, direction, party_id, decompte_id, number, issued_on, amount, vat_amount, note, created_by)
                values (?, 'RECEIVED', ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), h.partyId(), r.billId(), number, Date.valueOf(r.issuedOn()), tax, vat, note, me.getId());
        audit.log("CERTIFICATE_RECEIVED", "withholding_certificate", id, "{\"amount\":" + tax.add(vat).toPlainString() + "}");
        return id;
    }

    @Transactional
    public void cancel(AppUser me, UUID id, String reason) {
        List<UUID> bill = jdbc.queryForList("select decompte_id from withholding_certificate where id = ? and org_id = ? and direction = 'RECEIVED'", UUID.class, id, me.getOrgId());
        if (!bill.isEmpty()) writable(me, bill.get(0));
        WithholdingService.cancel(jdbc, me, "RECEIVED", id, reason);
        audit.log("CERTIFICATE_CANCELLED", "withholding_certificate", id, "{}");
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, String state) {
        List<Row> rows = board(me).rows().stream().filter(r -> state == null || state.isBlank() || state.equals(r.state())).toList();
        List<Object[]> out = new ArrayList<>(rows.stream().map(r -> new Object[] {r.client(), r.market(), r.project(), String.valueOf(r.number()), r.paidOn(), r.tax(), r.vat(), r.receivedTax(), r.receivedVat(),
                String.join(", ", r.certificates().stream().map(Certificate::number).toList())}).toList());
        out.add(new Object[] {"Total", null, null, null, null, sum(rows, Row::tax), sum(rows, Row::vat), sum(rows, Row::receivedTax), sum(rows, Row::receivedVat), null});
        return ExcelTable.write("Attestations à recevoir", new String[] {"Client", "Marché", "Chantier", "Décompte", "Payé le", "Retenue à la source", "Retenue de TVA", "Reçu : retenue", "Reçu : TVA", "N° d'attestation"}, out);
    }

    private Header writable(AppUser me, UUID bill) {
        Header h = access.headerOfDecompte(me, bill, MarketAccess.READ);
        if (!bills.may(me, h, MarketAccess.WRITE)) throw new AccessDeniedException("MARKET_WRITE");
        return h;
    }

    private static BigDecimal money(BigDecimal v) {
        if (v == null) return BigDecimal.ZERO;
        if (v.signum() < 0 || v.stripTrailingZeros().scale() > 3 || v.precision() - v.scale() > 12) throw new BadRequestException("CERTIFICATE_AMOUNT", "Un montant est positif, avec trois décimales au plus.");
        return v;
    }

    private static BigDecimal sum(List<Row> rows, java.util.function.Function<Row, BigDecimal> f) { return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add); }
}
