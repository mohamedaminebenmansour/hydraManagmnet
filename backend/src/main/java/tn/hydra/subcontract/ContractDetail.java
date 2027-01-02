package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.subcontract.AccountQuery.ChargeRow;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.AttachmentService.Qty;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.tax.TaxRates;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T24 (spec §8): everything the contract page shows, in one answer. Every figure is calculated here; the screen only displays it. */
@Service
public class ContractDetail {

    /** periodAmount: what this attachement adds; cumulAmount: the works after it (ST4). overBy, overReason: above the contract, it waits for a second person (T442). */
    public record AttachmentRow(UUID id, int number, LocalDate periodEnd, String status, BigDecimal periodAmount, BigDecimal cumulAmount, String note,
                                String validatedBy, OffsetDateTime validatedAt, int version, List<Qty> lines, String overBy, String overReason) {}

    public record Rights(boolean write, boolean validate, boolean pay) {}

    /**
     * « Faire le bon » (ST8): what the money form is opened with; null when there is nothing to pay (ST9) or no right.
     * « Faire une avance » (ST10): only when nothing is left to pay, for at most what the cap still allows.
     */
    public record Bon(BigDecimal amount, String label) {}

    /**
     * T55: opening = the starting position, null when none; openingNotices: what to check about it (SD5); canOpen: this person may type it now (SD1).
     * rates: the changes of TVA since the start, with their first day (T85).
     * signed: marked signed, its lines change only by an avenant (T97).
     * retention: who asked to give it back, with which paper (T443).
     * lastNumber: of the last validated attachement, 0 when none (the paper count goes on, SD2).
     */
    public record Detail(Header contract, Account.Lines account, List<String> sentence, List<Line> lines, List<AttachmentRow> attachments,
                         List<ChargeRow> charges, List<Payment> payments, Rights rights, Bon bon, Bon advance, int validatedCount, UUID draftId,
                         List<AmendmentService.AmendmentRow> amendments, List<ChargeService.Candidate> handed, OpeningQuery.Opening opening,
                         List<String> openingNotices, boolean canOpen, int lastNumber, List<TaxRates.Change> rates, boolean signed,
                         RetentionService.State retention) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final AmendmentService amendments;
    private final ChargeService charges;
    private final OpeningQuery openings;
    private final TaxRates rates;
    private final ContractService contracts;
    private final ContractFacts facts;
    private final ContractDays days;
    private final StatementAnswers answers;
    private final tn.hydra.stock.holder.HandsQuery hands;
    private final SiteWorkQuery site;
    private final RetentionService retention;

    public ContractDetail(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, AmendmentService amendments, ChargeService charges,
                          OpeningQuery openings, TaxRates rates, ContractService contracts, StatementAnswers answers, tn.hydra.stock.holder.HandsQuery hands, ContractFacts facts, ContractDays days, SiteWorkQuery site,
                          RetentionService retention) {
        this.retention = retention;
        this.site = site;
        this.facts = facts;
        this.days = days;
        this.answers = answers;
        this.hands = hands;
        this.contracts = contracts;
        this.rates = rates;
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.amendments = amendments;
        this.charges = charges;
        this.openings = openings;
    }

    @Transactional(readOnly = true)
    public Detail read(AppUser me, UUID id) {
        Header h = access.header(me, id, SubcontractAccess.READ);
        return read(me, h);
    }

    /** « Relevé PDF » (spec §9): the same answer as the page, drawn on paper. */
    @Transactional(readOnly = true)
    public byte[] statement(AppUser me, UUID id) {
        Detail d = read(me, access.header(me, id, SubcontractAccess.READ));
        String company = jdbc.queryForObject("""
                select coalesce(nullif(trim(c.raison_sociale), ''), o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, String.class, me.getOrgId());
        return StatementPdf.write(company, d, answers.page(me, id), hands.of(me.getOrgId(), d.contract().projectId(), d.contract().partyId()), java.time.LocalDateTime.now(SubcontractAccess.TUNIS));
    }

    /** What the contract form offers: the chantiers where this person may write a contract, and the subcontractors of the company. */
    public record Option(UUID id, String label) {}

    public record Options(List<Option> projects, List<Option> parties) {}

    /** ST14: the subcontractors with an active contract on this chantier, « Nom — contrat », for who sees this chantier. */
    @Transactional(readOnly = true)
    public List<Option> onSite(AppUser me, UUID projectId) {
        return jdbc.query("""
                select t.id, t.name || ' — ' || c.reference from sub_contract c join party t on t.id = c.party_id
                 where c.org_id = ? and c.project_id = ? and c.archived_at is null
                   and (? or hydra_sees_project_any(c.project_id, ?, 'STOCK_MOVE', 'SUBCONTRACT_READ', 'CASH_DRAFT', 'CASH_SUBMIT')) order by t.name
                """, (rs, n) -> new Option(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), projectId, Boolean.TRUE.equals(me.getIsOwner()), me.getId());
    }

    @Transactional(readOnly = true)
    public Options options(AppUser me) {
        List<Option> projects = jdbc.query("""
                select p.id, p.name from project p
                 where p.org_id = ? and p.kind <> 'SIEGE' and (? or hydra_sees_project(p.id, ?, 'SUBCONTRACT_WRITE')) order by p.name
                """, (rs, n) -> new Option(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        List<Option> parties = jdbc.query("select id, name from party where org_id = ? and is_sub and active order by name",
                (rs, n) -> new Option(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId());
        return new Options(projects, parties);
    }

    Detail read(AppUser me, Header h) {
        List<Line> lines = query.lines(me, h.id());
        List<ChargeRow> charges = query.charges(me, h.id());
        List<Payment> pays = query.payments(me, h);
        Account.Lines a = query.account(me, h);
        List<AttachmentRow> atts = attachments(h.id(), lines);
        int validated = (int) atts.stream().filter(x -> "VALIDATED".equals(x.status())).count();
        int last = atts.stream().filter(x -> "VALIDATED".equals(x.status())).mapToInt(AttachmentRow::number).max().orElse(0);
        OpeningQuery.Opening opening = openings.of(me, h.id());
        UUID draft = atts.stream().filter(x -> "DRAFT".equals(x.status())).map(AttachmentRow::id).findFirst().orElse(null);
        Rights rights = new Rights(access.may(me, h.projectId(), SubcontractAccess.WRITE), access.may(me, h.projectId(), SubcontractAccess.VALIDATE),
                access.may(me, h.projectId(), "CASH_DRAFT"));
        Bon bon = rights.pay() && a.left().signum() > 0
                ? new Bon(a.left(), (last == 0 ? "Avance" : "Situation n°" + last) + " — " + h.reference() + " — " + h.partyName()) : null;
        BigDecimal room = a.advanceCap().subtract(a.advancePaid());
        Bon advance = rights.pay() && a.left().signum() <= 0 && room.signum() > 0 ? new Bon(room, "Avance — " + h.reference() + " — " + h.partyName()) : null;
        List<ChargeService.Candidate> handed = a.handed() == 0 ? List.of() : this.charges.handed(me, h);
        return new Detail(h, a, said(me, h, sentence(h, a, validated, handed, opening, waiting(me, h, lines), pays.stream().filter(p -> "IN_PROGRESS".equals(p.state())).map(Payment::amount).toList())), lines, atts, charges, pays, rights, bon, advance, validated, draft,
                amendments.list(me.getOrgId(), h.id()), handed, opening, opening == null ? List.of() : openings.notices(me, h, opening, pays),
                rights.validate() && opening == null && atts.isEmpty(), last, rates.of(me.getOrgId(), h.id()), contracts.signed(me, h.id()), retention.state(me, h, a, lines));
    }

    /** FF1: what the site accepted and no attachement counts yet, in the prices of the contract, before TVA. The same quantities as « Mon travail, mon argent ». */
    record Waiting(BigDecimal amount, List<String> what, boolean ht) {
        static final Waiting NOTHING = new Waiting(BigDecimal.ZERO, List.of(), true);
    }

    private Waiting waiting(AppUser me, Header h, List<Line> lines) {
        Map<UUID, SiteWorkQuery.Site> onSite = site.of(me, h, lines, LocalDate.now(SubcontractAccess.TUNIS));
        BigDecimal amount = BigDecimal.ZERO;
        List<String> what = new ArrayList<>();
        for (Line l : lines) {
            BigDecimal more = SiteWorkQuery.more(onSite, l);
            if (more == null) continue;
            amount = amount.add(Account.money(l.done().add(more).multiply(l.unitPrice())).subtract(l.doneAmount()));
            what.add(more.stripTrailingZeros().toPlainString().replace('.', ',') + " " + l.unit());
        }
        return what.isEmpty() ? Waiting.NOTHING : new Waiting(amount, what, "HT".equals(h.priceBasis()));
    }

    /** T177: the days of the contract after the money, on the page and on the relevé: he reads the same end day as we do. */
    private List<String> said(AppUser me, Header h, List<String> sentence) {
        if (!contracts.signed(me, h.id())) return sentence;
        java.time.LocalDate today = java.time.LocalDate.now(SubcontractAccess.TUNIS);
        ContractDays.State s = days.state(h, ContractFacts.counting(facts.all(me.getOrgId(), h.id()), today), days.order(h.id()), days.added(me.getOrgId(), h.id()), today);
        if (s != null) sentence.add(s.sentence());
        return sentence;
    }

    /** The attachements in order, each with what it adds to the cumul of the ones before (validated ones only count as « before »). */
    List<AttachmentRow> attachments(UUID contractId, List<Line> lines) {
        Map<UUID, BigDecimal> price = new HashMap<>();
        for (Line l : lines) price.put(l.id(), l.unitPrice());
        Map<UUID, List<Qty>> qty = new HashMap<>();
        jdbc.query("""
                select l.attachment_id, l.contract_line_id, l.quantity from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id
                 where a.contract_id = ? and a.archived_at is null
                """, rs -> { qty.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Qty(rs.getObject(2, UUID.class), rs.getBigDecimal(3))); },
                contractId);
        Map<UUID, BigDecimal> cumul = new HashMap<>();
        List<AttachmentRow> out = new ArrayList<>();
        jdbc.query("""
                select a.id, a.number, a.period_end, a.status, a.note, coalesce(u.full_name, u.email), a.validated_at, a.version, coalesce(o.full_name, o.email), a.over_reason
                  from sub_attachment a left join app_user u on u.id = a.validated_by left join app_user o on o.id = a.over_asked_by
                 where a.contract_id = ? and a.archived_at is null order by a.number
                """, rs -> {
            UUID id = rs.getObject(1, UUID.class);
            List<Qty> mine = qty.getOrDefault(id, List.of());
            BigDecimal added = BigDecimal.ZERO.setScale(3);
            Map<UUID, BigDecimal> after = new HashMap<>(cumul);
            for (Qty q : mine) {
                BigDecimal p = price.getOrDefault(q.contractLineId(), BigDecimal.ZERO), before = cumul.getOrDefault(q.contractLineId(), BigDecimal.ZERO);
                BigDecimal now = before.add(q.quantity());
                after.put(q.contractLineId(), now);
                added = added.add(Account.money(now.multiply(p)).subtract(Account.money(before.multiply(p))));
            }
            BigDecimal total = after.entrySet().stream().map(e -> Account.money(e.getValue().multiply(price.getOrDefault(e.getKey(), BigDecimal.ZERO))))
                    .reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
            String status = rs.getString(4);
            if ("VALIDATED".equals(status)) cumul.putAll(after);
            out.add(new AttachmentRow(id, rs.getInt(2), rs.getDate(3).toLocalDate(), status, added, total, rs.getString(5), rs.getString(6),
                    rs.getObject(7, OffsetDateTime.class), rs.getInt(8), mine, rs.getString(9), rs.getString(10)));
        }, contractId);
        return out;
    }

    /** The account in two or three sentences, built by written rules (no model, D160). */
    static List<String> sentence(Header h, Account.Lines a, int validated, List<ChargeService.Candidate> handed, OpeningQuery.Opening opening, Waiting waiting, List<BigDecimal> onTheWay) {
        List<String> s = new ArrayList<>();
        // FF1, FF2: what is not counted yet is said first. « Trop payé » is not true while work already accepted waits for its paper.
        boolean more = !waiting.what().isEmpty();
        if (more) {
            s.add("Travail accepté sur le chantier, sans attachement : " + String.join(" + ", waiting.what()) + (waiting.amount().signum() > 0 ? ", soit " + Money.text(waiting.amount()) + (waiting.ht() ? " hors TVA" : "") : "")
                    + ". L'attachement reste à faire : ce travail n'est pas encore dans le compte ci-dessous.");
        }
        if (onTheWay.size() == 1) s.add("Un paiement de " + Money.text(onTheWay.getFirst()) + " à " + h.partyName() + " attend sa validation : l'argent n'est pas encore parti.");
        else if (onTheWay.size() > 1) s.add(onTheWay.size() + " paiements à " + h.partyName() + " attendent leur validation, " + Money.text(a.inCircuit()) + " en tout : l'argent n'est pas encore parti.");
        if (a.left().signum() > 0) s.add("Il reste " + Money.text(a.left()) + " à payer à " + h.partyName() + ".");
        else if (a.left().signum() < 0 && !a.aboveCap()) s.add(h.partyName() + " a reçu " + Money.text(a.left().negate())
                + " d'avance, dans le plafond de " + Money.text(a.advanceCap()) + ". Les prochains attachements la couvriront." + (more ? "" : " Pas de nouveau bon."));
        else if (a.left().signum() < 0) s.add(h.partyName() + " a reçu " + Money.text(a.left().negate()) + (more ? " de plus que le travail déjà sur un attachement." : " de plus que son dû. Pas de nouveau bon."));
        else if (!onTheWay.isEmpty()) s.add("Après cette validation, rien ne lui reste dû.");
        else s.add(h.partyName() + (more ? " est payé de tout ce qui est sur un attachement." : " est payé de tout son dû."));
        if (a.advanceOpen().signum() > 0) s.add("Avance encore ouverte : " + Money.text(a.advanceOpen()) + ", " + SubcontractWords.way(h.advanceWay(), h.advanceShare(), h.advanceFixed()) + ".");
        int since = opening == null ? validated : validated - 1;
        String count = since + (since == 1 ? " attachement validé" : " attachements validés");
        s.add(validated == 0 ? "Aucun attachement validé : les travaux comptent 0."
                : (opening == null ? count : "Situation de départ au " + SubcontractWords.day(opening.asOf()) + (since == 0 ? "" : ", puis " + count)) + ", travaux " + Money.text(a.worksTtc())
                  + (a.contractAmount().signum() > 0 ? " (" + a.worksTtc().multiply(BigDecimal.valueOf(100)).divide(a.contractAmount(), 0, java.math.RoundingMode.HALF_UP)
                  + " % du contrat)." : "."));
        if (a.toDecideCount() > 0) {
            s.add(a.toDecideCount() + (a.toDecideCount() == 1 ? " déduction à décider : " : " déductions à décider : ") + Money.text(a.toDecide()) + " non déduits.");
        }
        long given = handed.stream().filter(c -> "STOCK".equals(c.source())).count(), lent = handed.stream().filter(c -> "LENT".equals(c.source())).count(), paidFor = handed.size() - given - lent;
        if (given > 0) {
            s.add(given == 1 ? "1 sortie de stock remise à " + h.partyName() + " n'est pas encore rattachée à son compte."
                    : given + " sorties de stock remises à " + h.partyName() + " ne sont pas encore rattachées à son compte.");
        }
        if (lent > 0) {
            s.add(lent == 1 ? "1 prêt à " + h.partyName() + " (engin, équipe ou carburant) n'est pas encore rattaché à son compte."
                    : lent + " prêts à " + h.partyName() + " (engins, équipes ou carburant) ne sont pas encore rattachés à son compte.");
        }
        if (paidFor > 0) {
            s.add(paidFor == 1 ? "1 paiement fait pour " + h.partyName() + " n'est pas encore rattaché à son compte."
                    : paidFor + " paiements faits pour " + h.partyName() + " ne sont pas encore rattachés à son compte.");
        }
        if (a.aboveCap()) s.add("Avance de " + Money.text(a.advancePaid()) + " au-dessus du plafond de " + h.advanceCapRate().stripTrailingZeros().toPlainString()
                + " % (" + Money.text(a.advanceCap()) + ").");
        return s;
    }

    /** Amounts in words for the sentence and the PDF: « 21 000,000 TND ». */
    static final class Money {
        private Money() {}

        static String text(BigDecimal v) {
            return number(v) + "\u00a0TND";
        }

        /** « 21 000,000 » with no-break spaces: a phone never cuts an amount in two lines. */
        static String number(BigDecimal v) {
            java.text.DecimalFormat f = new java.text.DecimalFormat("#,##0.000", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE));
            return f.format(v).replace('\u202f', '\u00a0');
        }
    }
}
