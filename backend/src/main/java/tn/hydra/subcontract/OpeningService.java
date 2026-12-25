package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.AccountQuery.Payment;
import tn.hydra.subcontract.AttachmentService.Qty;
import tn.hydra.subcontract.OpeningQuery.Opening;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T55 (docs/modules/subcontract/situation-de-depart.md): a contract already running before HYDRA. The starting position is the attachement n°k, already
 * validated, with what was paid and deducted up to that day. It writes no money (SD12).
 */
@Service
public class OpeningService {

    /** advance: the part of paid that is an advance still to repay that day (T167, AV5). lines: the cumul per contract line. paid, supplied, paidFor: TTC. version: of the position being corrected, null for the first one. */
    public record OpeningRequest(LocalDate asOf, Integer number, List<Qty> lines, BigDecimal paid, BigDecimal supplied, BigDecimal paidFor, String note,
                                 String reason, Integer version, BigDecimal advance) {}

    /** The account as it will be once saved. known: the payments HYDRA already has up to the day (SD4). */
    public record Preview(Account.Lines account, int knownCount, BigDecimal known, List<String> warnings, List<String> errors) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final OpeningQuery openings;
    private final EventLogService audit;

    public OpeningService(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, OpeningQuery openings, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.openings = openings;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Preview preview(AppUser me, UUID contractId, OpeningRequest r) {
        return preview(me, access.header(me, contractId, SubcontractAccess.VALIDATE), r, openings.of(me, contractId));
    }

    private Preview preview(AppUser me, Header h, OpeningRequest r, Opening now) {
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        List<String> errors = new ArrayList<>(), warnings = new ArrayList<>();
        Map<UUID, BigDecimal> cumul = cumul(r.lines());
        List<Line> lines = query.lines(me, h.id());
        for (UUID id : cumul.keySet()) {
            if (lines.stream().noneMatch(l -> l.id().equals(id))) throw new BadRequestException("SUB_ATTACHMENT_LINE_UNKNOWN", "Ligne de contrat inconnue : rechargez la page.");
        }
        Map<UUID, BigDecimal> before = now == null ? Map.of() : cumul(stored(now.id()));
        List<Account.Work> works = new ArrayList<>();
        for (Line l : lines) {
            BigDecimal q = cumul.getOrDefault(l.id(), BigDecimal.ZERO);
            if (q.signum() < 0) errors.add("Le cumul de « " + l.designation() + " » ne peut pas être négatif.");
            if (q.compareTo(l.quantity()) > 0) {
                warnings.add("« " + l.designation() + " » dépasse le contrat de " + AttachmentService.qty(q.subtract(l.quantity())) + " " + l.unit() + ". Vérifiez le métré.");
            }
            // The works validated after the position stay on top of it.
            works.add(new Account.Work(l.quantity(), l.unitPrice(), l.done().subtract(before.getOrDefault(l.id(), BigDecimal.ZERO)).add(q)));
        }
        BigDecimal paid = amount(r.paid(), "Le montant déjà payé", errors), supplied = amount(r.supplied(), "Le montant des fournitures", errors),
                paidFor = amount(r.paidFor(), "Le montant payé à sa place", errors);
        BigDecimal advance = amount(r.advance(), "L'avance encore ouverte", errors);
        if (advance.compareTo(paid) > 0) errors.add("L'avance encore ouverte fait partie du montant déjà payé : elle ne peut pas le dépasser.");
        if (now != null && !now.editable() && advance.compareTo(now.advance()) != 0) {
            errors.add("Un attachement existe après la situation de départ : l'avance encore ouverte ne change plus. Corrigez la reprise d'une situation, avec son motif.");
        }
        if (r.asOf() == null) errors.add("Indiquez le jour de la situation.");
        else if (r.asOf().isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || r.asOf().getYear() < 2000) errors.add("Le jour de la situation ne peut pas être dans le futur.");
        else if (h.signedOn() != null && r.asOf().isBefore(h.signedOn())) errors.add("Le jour de la situation est avant la signature du contrat (" + SubcontractWords.day(h.signedOn()) + ").");
        if (r.number() == null || r.number() < 1 || r.number() > 999) errors.add("Indiquez le numéro du dernier attachement (1 si vous n'en avez pas).");

        // SD3 and SD4: what HYDRA already has up to the day goes inside the position; the rest stays on top.
        List<Payment> all = query.known(me, h);
        List<Payment> known = r.asOf() == null ? List.of() : all.stream().filter(p -> "PAID".equals(p.state()) && !p.date().isAfter(r.asOf())).toList();
        BigDecimal knownSum = sum(known), posted = sum(all.stream().filter(p -> "PAID".equals(p.state())).toList());
        BigDecimal circuit = sum(all.stream().filter(p -> "IN_PROGRESS".equals(p.state())).toList());
        if (paid.compareTo(knownSum) < 0) {
            errors.add("HYDRA connaît déjà " + (known.size() == 1 ? "1 paiement" : known.size() + " paiements") + " jusqu'au " + SubcontractWords.day(r.asOf()) + " : "
                    + ContractDetail.Money.text(knownSum) + ". Le montant déjà payé doit les comprendre.");
        }
        List<AccountQuery.ChargeRow> linked = query.charges(me, h.id()).stream().filter(c -> !c.cancelled()).toList();
        if (r.asOf() != null) {
            long inside = linked.stream().filter(c -> c.date() != null && !c.date().isAfter(r.asOf())).count();
            if (inside > 0 && (now == null || now.editable())) {      // SD7
                errors.add((inside == 1 ? "1 déduction reliée est datée" : inside + " déductions reliées sont datées") + " jusqu'au " + SubcontractWords.day(r.asOf())
                        + ". Dans l'onglet Déductions, cliquez « Retirer », puis comptez le montant ici : sinon il serait déduit deux fois.");
            }
        }
        List<Account.Charge> charges = new ArrayList<>(linked.stream().map(c -> new Account.Charge(c.source(), c.decision(), c.amount())).toList());
        charges.add(new Account.Charge("STOCK", "DEDUCT", supplied));
        charges.add(new Account.Charge("PAYMENT", "DEDUCT", paidFor));
        Account.Lines a = Account.of(AccountQuery.terms(h), works, charges, paid.add(posted).subtract(knownSum), circuit, 0,
                advance(me, h, now, advance));
        if (a.aboveCap()) {
            warnings.add("Il aurait reçu " + ContractDetail.Money.text(a.advancePaid()) + " de plus que son dû. Vérifiez les quantités et le montant payé.");
        }
        if (cumul.values().stream().allMatch(v -> v.signum() == 0) && paid.signum() == 0) errors.add("Saisissez au moins une quantité ou le montant déjà payé.");
        return new Preview(a, known.size(), knownSum, warnings, errors);
    }

    /** Before any other attachement the whole advance of that day is open; after, it is what the contract calculates. */
    private Account.Advance advance(AppUser me, Header h, Opening now, BigDecimal asked) {
        if ("ONCE".equals(h.advanceWay())) return Account.Advance.AT_ONCE;
        Account.Lines a = query.account(me, h);
        if (now != null && !now.editable()) return new Account.Advance(a.advanceGiven(), a.advanceOpen());
        BigDecimal more = asked.subtract(now == null ? BigDecimal.ZERO : now.advance());
        return new Account.Advance(a.advanceGiven().add(more), a.advanceOpen().add(more).max(BigDecimal.ZERO));
    }

    /** SD1, SD6: the first one, or its correction. Everything changes while nothing else is validated; after, only the amounts, with a reason. */
    @Transactional
    public void save(AppUser me, UUID contractId, OpeningRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        jdbc.queryForObject("select id from sub_contract where id = ? for update", UUID.class, contractId);
        Opening now = openings.of(me, contractId);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        version(now, r.version());
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("SUB_ATTACHMENT_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
        String reason = ContractService.note(r.reason());
        if (reason != null && (reason.length() < 3 || reason.length() > 500)) throw new BadRequestException("SUB_OPENING_REASON", "Le motif a de 3 à 500 caractères.");
        Preview p = preview(me, h, r, now);
        if (!p.errors().isEmpty()) throw new BadRequestException("SUB_OPENING_INVALID", String.join(" ", p.errors()));
        if (now == null && Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_attachment where contract_id = ? and org_id = ? and archived_at is null)",
                Boolean.class, contractId, me.getOrgId()))) {
            throw new BusinessRuleException("SUB_OPENING_TOO_LATE",
                    "Ce contrat a déjà un attachement dans HYDRA : la situation de départ se saisit avant. Abandonnez le brouillon s'il ne sert pas.");
        }
        if (now != null && !now.editable()) {
            amountsOnly(me, now, r, reason);
            return;
        }
        if (now != null) withdraw(me, now);
        UUID id = jdbc.queryForObject("""
                insert into sub_attachment (org_id, contract_id, number, period_end, note, created_by) values (?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), contractId, r.number(), Date.valueOf(r.asOf()), ContractService.note(r.note()), me.getId());
        cumul(r.lines()).forEach((line, q) -> {
            if (q.signum() != 0) {
                jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, ?)", me.getOrgId(), id, line, q);
            }
        });
        jdbc.update("""
                update sub_attachment set opening = true, opening_paid = ?, opening_supplied = ?, opening_paid_for = ?, opening_reason = ?, opening_advance = ?, status = 'VALIDATED',
                       validated_by = ?, validated_at = now()
                 where id = ?
                """, Account.money(r.paid()), Account.money(r.supplied()), Account.money(r.paidFor()), reason, Account.money(r.advance()), me.getId(), id);
        audit.log(now == null ? "SUB_OPENING_RECORDED" : "SUB_OPENING_CORRECTED", "sub_attachment", id, "{\"number\":" + r.number() + "}");
    }

    private void amountsOnly(AppUser me, Opening now, OpeningRequest r, String reason) {
        Map<UUID, BigDecimal> was = cumul(stored(now.id())), is = cumul(r.lines());
        boolean same = now.asOf().equals(r.asOf()) && now.number() == r.number() && java.util.stream.Stream.concat(was.keySet().stream(), is.keySet().stream())
                .allMatch(k -> was.getOrDefault(k, BigDecimal.ZERO).compareTo(is.getOrDefault(k, BigDecimal.ZERO)) == 0);
        if (!same) {
            throw new BusinessRuleException("SUB_OPENING_USED",
                    "Un attachement existe après la situation de départ : le jour, le numéro et les quantités ne changent plus. Corrigez une quantité par l'attachement suivant.");
        }
        if (reason == null) throw new BadRequestException("SUB_OPENING_REASON", "Écrivez pourquoi le montant change.");
        jdbc.update("""
                update sub_attachment set opening_paid = ?, opening_supplied = ?, opening_paid_for = ?, opening_reason = ?, validated_by = ?, validated_at = now(),
                       version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, Account.money(r.paid()), Account.money(r.supplied()), Account.money(r.paidFor()), reason, me.getId(), me.getId(), now.id());
        audit.log("SUB_OPENING_CORRECTED", "sub_attachment", now.id(), "{}");
    }

    @Transactional
    public void remove(AppUser me, UUID contractId, Integer version) {
        access.header(me, contractId, SubcontractAccess.VALIDATE);
        jdbc.queryForObject("select id from sub_contract where id = ? for update", UUID.class, contractId);
        Opening now = openings.of(me, contractId);
        if (now == null) throw new BusinessRuleException("SUB_OPENING_CHANGED", "La situation de départ est déjà retirée. Rechargez la page.");
        version(now, version);
        if (!now.editable()) {
            throw new BusinessRuleException("SUB_OPENING_USED", "Un attachement existe après la situation de départ : elle ne se retire plus, corrigez ses montants.");
        }
        withdraw(me, now);
        audit.log("SUB_OPENING_REMOVED", "sub_attachment", now.id(), "{}");
    }

    private void withdraw(AppUser me, Opening now) {
        jdbc.update("""
                update sub_attachment set status = 'DRAFT', validated_by = null, validated_at = null, archived_at = now(), version = version + 1, updated_by = ?,
                       updated_at = now()
                 where id = ?
                """, me.getId(), now.id());
    }

    private List<Qty> stored(UUID attachmentId) {
        return jdbc.query("select contract_line_id, quantity from sub_attachment_line where attachment_id = ?",
                (rs, n) -> new Qty(rs.getObject(1, UUID.class), rs.getBigDecimal(2)), attachmentId);
    }

    private static void version(Opening now, Integer version) {
        if (now == null ? version != null : version == null || version != now.version()) {
            throw new BusinessRuleException("SUB_OPENING_CHANGED", "Une autre personne vient de changer la situation de départ. Rechargez la page, puis recommencez.");
        }
    }

    private static Map<UUID, BigDecimal> cumul(List<Qty> lines) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        for (Qty q : lines == null ? List.<Qty>of() : lines) {
            if (q.contractLineId() == null || q.quantity() == null) continue;
            if (q.quantity().abs().compareTo(MAX) >= 0 || q.quantity().stripTrailingZeros().scale() > 4) {
                throw new BadRequestException("SUB_ATTACHMENT_QTY_INVALID", "Une quantité a plus de quatre décimales ou est trop grande.");
            }
            out.merge(q.contractLineId(), q.quantity(), BigDecimal::add);
        }
        return out;
    }

    private static BigDecimal amount(BigDecimal v, String what, List<String> errors) {
        if (v == null) return BigDecimal.ZERO.setScale(3);
        if (v.signum() < 0 || v.compareTo(MAX) >= 0 || v.stripTrailingZeros().scale() > 3) {
            errors.add(what + " est positif, avec trois décimales au plus.");
            return BigDecimal.ZERO.setScale(3);
        }
        return Account.money(v);
    }

    private static BigDecimal sum(List<Payment> pays) {
        return pays.stream().map(Payment::amount).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }
}
