package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.history.ChangeContext;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** T92 (docs/modules/cash/fournisseur-rapide.md): the roles, the usual terms and the blocking of a third party, and what an order or an invoice may complete. */
@Service
public class PartyTermsService {

    public record Terms(boolean supplier, boolean sub, String main, String sells, String contactName, String email, Integer paymentDays, boolean paymentEndOfMonth,
                        BigDecimal usualTva, LocalDate blockedAt, String blockedBy, String blockedReason, UUID withholdingTaxId, String withholdingName, String withholdingNone) {}

    /** The form shows the fields together, so an empty field empties it. main: the role that counts most when there are two. withholdingTaxId or withholdingNone (why he has none): RS3. */
    public record Request(boolean supplier, boolean sub, String main, String sells, String contactName, String email, Integer paymentDays, boolean paymentEndOfMonth, BigDecimal usualTva,
                          UUID withholdingTaxId, String withholdingNone) {}

    /** What a person who orders or enters invoices may add, only where nothing is written. */
    public record Missing(String taxId, String phone) {}

    /** creates: « Nouveau fournisseur » is offered. manages: the whole record. */
    public record Rights(boolean creates, boolean manages) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final JdbcTemplate jdbc;
    private final PartyService parties;
    private final PartyDuplicateService duplicates;
    private final PartyCreationRight creation;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final ChangeContext changes;

    public PartyTermsService(JdbcTemplate jdbc, PartyService parties, PartyDuplicateService duplicates, PartyCreationRight creation, AppUserRepository users,
                             EventLogService audit, ChangeContext changes) {
        this.jdbc = jdbc;
        this.parties = parties;
        this.duplicates = duplicates;
        this.creation = creation;
        this.users = users;
        this.audit = audit;
        this.changes = changes;
    }

    @Transactional(readOnly = true)
    public Rights rights(Authentication auth) {
        AppUser me = me(auth);
        boolean manages = Boolean.TRUE.equals(me.getIsOwner()) || auth.getAuthorities().stream().anyMatch(a -> "PERM_PARTY_MANAGE".equals(a.getAuthority()));
        return new Rights(creation.allowed(auth, me), manages);
    }

    @Transactional(readOnly = true)
    public Terms read(Authentication auth, UUID id) {
        return terms(parties.get(auth, id));                                   // 404 for a party of another company
    }

    @Transactional
    public Terms save(Authentication auth, UUID id, Request r) {
        PartyService.PartyResponse p = open(auth, id);
        if (r.paymentDays() != null && (r.paymentDays() < 0 || r.paymentDays() > 365)) throw new BadRequestException("PARTY_DAYS_INVALID", "Le délai de paiement va de 0 à 365 jours.");
        if (r.usualTva() != null && (r.usualTva().signum() < 0 || r.usualTva().compareTo(HUNDRED) > 0 || r.usualTva().stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("PARTY_TVA_INVALID", "La TVA habituelle va de 0 à 100 %, avec deux décimales au plus.");
        }
        String email = clean(r.email(), 120, "L'adresse e-mail");
        if (email != null && !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) throw new BadRequestException("PARTY_EMAIL_INVALID", "Cette adresse e-mail n'est pas complète.");
        String none = clean(r.withholdingNone(), 200, "La raison");
        if (none != null && none.length() < 3) throw new BadRequestException("PARTY_WITHHOLDING_REASON", "Écrivez pourquoi ce tiers est sans retenue, par exemple « Exonéré, attestation du 01/03 ».");
        if (r.withholdingTaxId() != null && (none != null || jdbc.queryForObject("select count(*) from purchase_tax where id = ? and org_id = ? and family = 'WITHHOLDING'", Integer.class,
                r.withholdingTaxId(), p.orgId()) == 0)) {
            throw new BadRequestException("PARTY_WITHHOLDING_INVALID", "Choisissez une retenue de la liste, ou « sans retenue ».");
        }
        jdbc.update("""
                update party set type = ?, is_supplier = ?, is_sub = ?, sells = ?, contact_name = ?, email = ?, payment_days = ?, payment_end_of_month = ?, usual_tva = ?,
                       withholding_tax_id = ?, withholding_none = ?, updated_at = now()
                 where id = ? and org_id = ?
                """, mainRole(r), r.supplier(), r.sub(), clean(r.sells(), 200, "Ce qu'il vend"), clean(r.contactName(), 120, "Le contact"), email,
                r.paymentDays(), r.paymentDays() != null && r.paymentEndOfMonth(), r.usualTva(), r.withholdingTaxId(), none, id, p.orgId());
        audit.log("PARTY_TERMS_CHANGED", "party", id, "{}");
        return read(auth, id);
    }

    @Transactional
    public Terms block(Authentication auth, UUID id, String reason) {
        PartyService.PartyResponse p = open(auth, id);
        String why = clean(reason, 250, "La raison");
        if (why == null) throw new BadRequestException("PARTY_BLOCK_REASON", "Écrivez pourquoi : la personne qui commande verra cette raison.");
        changes.reason("Bloqué : " + why);
        jdbc.update("update party set blocked_at = coalesce(blocked_at, now()), blocked_by = ?, blocked_reason = ?, updated_at = now() where id = ? and org_id = ?", me(auth).getId(), why, id, p.orgId());
        audit.log("PARTY_BLOCKED", "party", id, "{}");
        return read(auth, id);
    }

    @Transactional
    public Terms unblock(Authentication auth, UUID id) {
        PartyService.PartyResponse p = open(auth, id);
        jdbc.update("update party set blocked_at = null, blocked_by = null, blocked_reason = null, updated_at = now() where id = ? and org_id = ?", id, p.orgId());
        audit.log("PARTY_UNBLOCKED", "party", id, "{}");
        return read(auth, id);
    }

    /** From an order or an invoice: writes the tax id or the phone where there is none. What is written is only changed on the page of the party, by PARTY_MANAGE. */
    @Transactional
    public PartyService.PartyResponse complete(Authentication auth, UUID id, Missing m) {
        creation.require(auth, me(auth));
        PartyService.PartyResponse p = open(auth, id);
        String tax = PartyService.taxIdOrNull(m.taxId()), phone = clean(m.phone(), 40, "Le téléphone");
        if (tax != null && p.taxId() == null) PartyService.refuseSameTaxId(duplicates.candidates(p.orgId(), "", tax, id));
        int n = jdbc.update("""
                update party set tax_id = coalesce(tax_id, ?), phone = coalesce(phone, ?), updated_at = now()
                 where id = ? and org_id = ? and (tax_id is null and ?::text is not null or phone is null and ?::text is not null)
                """, tax, phone, id, p.orgId(), tax, phone);
        if (n == 0) throw new BusinessRuleException("PARTY_NOTHING_TO_COMPLETE", "Il n'y a rien à ajouter : la fiche a déjà cette information.");
        audit.log("PARTY_COMPLETED", "party", id, "{}");
        return parties.get(auth, id);
    }

    /** The main role decides if a payment without an invoice is a warning (« Sans facture »): a supplier's one is, a subcontractor's one has his contract. */
    static String mainRole(Request r) {
        if (r.supplier() && r.sub()) return "SUB".equals(r.main()) ? "SUB" : "SUPPLIER";
        return r.supplier() ? "SUPPLIER" : r.sub() ? "SUB" : "OTHER";
    }

    private PartyService.PartyResponse open(Authentication auth, UUID id) {
        PartyService.PartyResponse p = parties.get(auth, id);
        if (p.mergedInto() != null) throw new BusinessRuleException("PARTY_MERGED", "Cette fiche a été fusionnée : ouvrez « " + p.mergedIntoName() + " ».");
        return p;
    }

    private Terms terms(PartyService.PartyResponse p) {
        return jdbc.queryForObject("""
                select p.sells, p.contact_name, p.email, p.blocked_at::date as blocked_on, coalesce(u.full_name, u.email) as blocker, p.withholding_tax_id, t.name as withholding, p.withholding_none
                  from party p left join app_user u on u.id = p.blocked_by left join purchase_tax t on t.id = p.withholding_tax_id where p.id = ? and p.org_id = ?
                """, (rs, i) -> new Terms(p.supplier(), p.sub(), p.type(), rs.getString("sells"), rs.getString("contact_name"), rs.getString("email"), p.paymentDays(), p.paymentEndOfMonth(),
                p.usualTva(), rs.getObject("blocked_on", LocalDate.class), rs.getString("blocker"), p.blockedReason(),
                rs.getObject("withholding_tax_id", UUID.class), rs.getString("withholding"), rs.getString("withholding_none")), p.id(), p.orgId());
    }

    private static String clean(String raw, int max, String what) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().replaceAll("\\s+", " ");
        if (s.length() > max) throw new BadRequestException("PARTY_TEXT_TOO_LONG", what + " dépasse " + max + " caractères.");
        return s;
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
