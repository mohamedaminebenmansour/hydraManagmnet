package tn.hydra.withholding;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.WithholdingQuery.Candidate;
import tn.hydra.withholding.WithholdingQuery.Line;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** T101, T102 (docs/modules/cash/retenue-a-la-source.md RS10, RS11, RS13): links a payment to the State to a month, and records the certificates given. */
@Service
public class WithholdingService {

    /** amount null: all that is free on the payment, up to what the month still owes. */
    public record Settle(UUID movementId, BigDecimal amount) {}

    /** lines: tax withheld on payments of one supplier in one month. */
    public record Certify(List<UUID> lines, String number, LocalDate issuedOn, String note) {}

    public record Cancel(String reason) {}

    private final JdbcTemplate jdbc;
    private final WithholdingQuery query;
    private final EventLogService audit;
    private final AppUserRepository users;

    public WithholdingService(JdbcTemplate jdbc, WithholdingQuery query, EventLogService audit, AppUserRepository users) {
        this.jdbc = jdbc;
        this.query = query;
        this.audit = audit;
        this.users = users;
    }

    AppUser me(String email) {
        return users.findByEmail(email).orElseThrow(() -> new IllegalStateException("Unknown user: " + email));
    }

    @Transactional
    public UUID settle(AppUser me, YearMonth month, Settle r) {
        if (r == null || r.movementId() == null) throw new BadRequestException("WITHHOLDING_PAYMENT", "Choisissez le paiement fait à l'État.");
        lock(me);
        jdbc.queryForList("select id from cash_movement where id = ? and org_id = ? for no key update", r.movementId(), me.getOrgId());
        Candidate c = query.candidate(me.getOrgId(), r.movementId());
        if (c == null) throw new BusinessRuleException("WITHHOLDING_PAYMENT_NOT_FREE", "Ce paiement ne peut pas être lié : il paie une facture, un fournisseur, il est annulé, ou il est déjà lié en entier.");
        BigDecimal left = query.left(me.getOrgId(), month);
        if (left.signum() <= 0) throw new BusinessRuleException("WITHHOLDING_MONTH_DONE", "Rien ne reste à verser pour ce mois.");
        BigDecimal amount = r.amount() == null ? left.min(c.free()) : r.amount();
        if (amount.signum() <= 0 || amount.stripTrailingZeros().scale() > 3 || amount.compareTo(c.free()) > 0 || amount.compareTo(left) > 0) {
            throw new BadRequestException("WITHHOLDING_SETTLE_AMOUNT", "Au plus " + PaymentWithholding.tnd(left.min(c.free())) + " TND : ce qui reste dû pour le mois, dans la limite du paiement.");
        }
        UUID id = jdbc.queryForObject("insert into withholding_settlement (org_id, month, movement_id, amount, created_by) values (?, ?, ?, ?, ?) returning id", UUID.class,
                me.getOrgId(), Date.valueOf(month.atDay(1)), r.movementId(), amount, me.getId());
        audit.log("WITHHOLDING_SETTLED", "cash_movement", r.movementId(), "{\"month\":\"" + month + "\",\"amount\":" + amount.toPlainString() + "}");
        return id;
    }

    @Transactional
    public void unsettle(AppUser me, UUID id) {
        List<UUID> found = jdbc.queryForList("update withholding_settlement set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ? and cancelled_at is null returning movement_id",
                UUID.class, me.getId(), id, me.getOrgId());
        if (found.isEmpty()) throw new ResourceNotFoundException("WITHHOLDING_NOT_FOUND", "Lien introuvable, ou déjà retiré.");
        audit.log("WITHHOLDING_UNSETTLED", "cash_movement", found.get(0), "{}");
    }

    @Transactional
    public UUID certify(AppUser me, Certify r) {
        if (r == null || r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("CERTIFICATE_LINES", "Choisissez au moins un paiement.");
        String number = number(r.number()), note = note(r.note());
        issued(r.issuedOn());
        lock(me);
        HashSet<UUID> asked = new HashSet<>(r.lines());
        List<Line> lines = query.register(me.getOrgId()).lines().stream().filter(l -> asked.contains(l.id())).toList();
        if (lines.size() != asked.size() || lines.stream().anyMatch(l -> !WithholdingQuery.toCertify(l))) {
            throw new BusinessRuleException("CERTIFICATE_LINE_GONE", "Un de ces paiements n'attend plus d'attestation : rechargez la page.");
        }
        if (lines.stream().map(l -> l.partyId() + " " + YearMonth.from(l.date())).distinct().count() > 1) {
            throw new BadRequestException("CERTIFICATE_MIXED", "Une attestation est pour un seul fournisseur et un seul mois.");
        }
        if (lines.stream().anyMatch(l -> r.issuedOn().isBefore(l.date()))) throw new BadRequestException("CERTIFICATE_DATE", "L'attestation ne peut pas être faite avant le paiement.");
        UUID party = lines.get(0).partyId();
        refuseTwice(jdbc, me.getOrgId(), "GIVEN", party, number);
        BigDecimal amount = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        UUID id = jdbc.queryForObject("""
                insert into withholding_certificate (org_id, direction, party_id, number, issued_on, amount, note, created_by) values (?, 'GIVEN', ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), party, number, Date.valueOf(r.issuedOn()), amount, note, me.getId());
        for (Line l : lines) jdbc.update("update payment_withholding set certificate_id = ? where id = ? and org_id = ?", id, l.id(), me.getOrgId());
        audit.log("CERTIFICATE_GIVEN", "withholding_certificate", id, "{\"amount\":" + amount.toPlainString() + "}");
        return id;
    }

    /** RS13: the payments wait again; the number stays readable in the history. */
    @Transactional
    public void cancel(AppUser me, UUID id, Cancel r) {
        cancel(jdbc, me, "GIVEN", id, r == null ? null : r.reason());
        jdbc.update("update payment_withholding set certificate_id = null where certificate_id = ? and org_id = ?", id, me.getOrgId());
        audit.log("CERTIFICATE_CANCELLED", "withholding_certificate", id, "{}");
    }

    // ── shared with the certificates received (tn.hydra.market) ─────────────────────────────────────────────────

    public static String number(String raw) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > 60) throw new BadRequestException("CERTIFICATE_NUMBER", "Recopiez le numéro de l'attestation.");
        return s;
    }

    public static String note(String raw) {
        String s = raw == null || raw.isBlank() ? null : raw.trim();
        if (s != null && s.length() > 300) throw new BadRequestException("CERTIFICATE_NOTE", "La remarque dépasse 300 caractères.");
        return s;
    }

    public static void issued(LocalDate day) {
        if (day == null || day.getYear() < 2000 || day.isAfter(LocalDate.now(WithholdingQuery.TUNIS))) throw new BadRequestException("CERTIFICATE_DATE", "Indiquez la date de l'attestation, au plus tard aujourd'hui.");
    }

    public static void refuseTwice(JdbcTemplate jdbc, UUID org, String direction, UUID party, String number) {
        if (jdbc.queryForObject("select count(*) from withholding_certificate where org_id = ? and direction = ? and party_id = ? and upper(trim(number)) = upper(?) and cancelled_at is null",
                Integer.class, org, direction, party, number) > 0) {
            throw new BusinessRuleException("CERTIFICATE_TWICE", "L'attestation n° " + number + " est déjà enregistrée pour ce tiers.");
        }
    }

    public static void cancel(JdbcTemplate jdbc, AppUser me, String direction, UUID id, String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("CERTIFICATE_REASON", "Écrivez pourquoi vous annulez cette attestation.");
        if (jdbc.update("update withholding_certificate set cancelled_at = now(), cancelled_by = ?, cancel_reason = ? where id = ? and org_id = ? and direction = ? and cancelled_at is null",
                me.getId(), why, id, me.getOrgId(), direction) == 0) {
            throw new ResourceNotFoundException("CERTIFICATE_NOT_FOUND", "Attestation introuvable, ou déjà annulée.");
        }
    }

    /** Two people on the same month or the same supplier wait for each other. */
    private void lock(AppUser me) {
        jdbc.queryForList("select id from organization where id = ? for no key update", me.getOrgId());
    }
}
