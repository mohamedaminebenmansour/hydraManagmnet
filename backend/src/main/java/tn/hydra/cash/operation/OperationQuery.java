package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.PartyIdentity;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.ledger.PartnerTransfers;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.PaymentWithholding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * What the form proposes. The rule of the sure value (FRONT-COMPONENTS.md §3): a value is written only when a document gives
 * it, or as a habit with its origin beside it; a guess is only a suggestion to click. Everything is limited to what this
 * person may read.
 */
@Service
public class OperationQuery {

    static final Set<String> KINDS = Set.of("OUT", "IN", "TRANSFER");

    /** One answer of the search: a third party, or one of its open invoices. */
    public record Who(UUID partyId, String name, String type, UUID factureId, String reference, BigDecimal leftToPay) {}

    public record Invoice(UUID id, String reference, LocalDate dueDate, BigDecimal leftToPay, UUID projectId, String projectName,
                          BigDecimal netToPay, BigDecimal paid, BigDecimal inProgress) {}

    /** label: for the whole rest of the invoice; partLabel: for a part of it. accountOrigin says why the account is there. onlyAccountId: no habit yet, and one account only has money (T454). */
    public record Prepared(UUID accountId, String accountOrigin, UUID partyId, String partyName, String partyType, UUID projectId,
                           String projectName, UUID bcId, BigDecimal amount, String amountOrigin, String label, String partLabel,
                           String paymentMode, Invoice invoice, List<Invoice> openInvoices, UUID onlyAccountId) {}

    /** refusal: the words of the person who refused it; null when nobody did. canCancel: its author or the gérant.
     *  canTakeBack: it is being judged and nobody approved it yet. withheld: the tax taken off it (T101), null when there is none.
     *  otherMustPost: why this person may not validate this receipt or transfer (SELF_POST_LIMIT), null when they may (T126). */
    public record Draft(UUID factureId, UUID bcId, String noInvoiceReason, String refusal, boolean canCancel, UUID forPartyId, String deliveryRefs,
                        boolean canTakeBack, PaymentWithholding.Kept withheld, String otherMustPost) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PaymentWithholding withholdings;
    private final LedgerRules ledger;
    private final PartnerTransfers partners;

    public OperationQuery(JdbcTemplate jdbc, AppUserRepository users, PaymentWithholding withholdings, LedgerRules ledger, PartnerTransfers partners) {
        this.partners = partners;
        this.ledger = ledger;
        this.withholdings = withholdings;
        this.jdbc = jdbc;
        this.users = users;
    }

    public List<Who> who(Authentication auth, String q) {
        AppUser me = me(auth);
        if (q == null || q.isBlank()) {
            return jdbc.query("""
                    select p.id, p.name, p.type from party p
                      join (select party_id, max(created_at) as last from cash_movement
                             where org_id = ? and created_by = ? and party_id is not null group by party_id) m on m.party_id = p.id
                     where p.org_id = ? and p.active and p.merged_into is null
                     order by m.last desc limit 6
                    """, (rs, i) -> new Who(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), null, null, null),
                    me.getOrgId(), me.getId(), me.getOrgId());
        }
        String text = "%" + like(q.trim().toLowerCase(Locale.ROOT)) + "%";
        // The name without accents, capitals nor legal words (F4), so « societe » finds « Société ».
        String key = PartyIdentity.nameKey(q);
        String keyLike = key == null || key.isBlank() ? text : "%" + like(key) + "%";
        List<Who> out = new ArrayList<>(jdbc.query("""
                select id, name, type from party
                 where org_id = ? and active and merged_into is null
                   and (lower(name) like ? or name_key like ? or lower(coalesce(tax_id, '')) like ?)
                 order by (lower(name) like ?) desc, name limit 6
                """, (rs, i) -> new Who(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), null, null, null),
                me.getOrgId(), text, keyLike, text, text.substring(1)));
        out.addAll(jdbc.query("""
                select y.id, y.name, y.type, f.id, f.reference, b.left_to_pay
                  from facture f join facture_balance b on b.facture_id = f.id join party y on y.id = f.supplier_party_id
                  join app_user u on u.id = ? and hydra_has_permission(u.id, 'CASH_SUBMIT')
                 where f.org_id = ? and f.status = 'VALIDATED' and b.left_to_pay > 0 and lower(f.reference) like ?
                   and hydra_sees_project(f.project_id, u.id, 'CASH_SUBMIT')
                 order by f.due_date nulls last, f.reference limit 4
                """, (rs, i) -> new Who(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class),
                rs.getString(5), rs.getBigDecimal(6)), me.getId(), me.getOrgId(), text));
        return out;
    }

    public Prepared prepare(Authentication auth, String kind, UUID partyId, UUID factureId) {
        AppUser me = me(auth);
        String k = kind(kind);
        UUID account = lastAccount(me, k);
        String origin = account == null ? null : "Votre dernier compte pour ce type d'opération";
        UUID only = account == null && "OUT".equals(k) ? onlyOneWithMoney(me) : null;

        Invoice invoice = null;
        UUID party = partyId;
        UUID bc = null;
        BigDecimal amount = null;
        String label = null;
        String part = null;
        if ("OUT".equals(k) && factureId != null) {
            Object[] f = jdbc.query(INVOICES + " and f.id = ?", (rs, i) -> new Object[] {invoice(rs),
                            rs.getObject("supplier_party_id", UUID.class), rs.getObject("bc_id", UUID.class), rs.getInt("payments")},
                    me.getId(), me.getOrgId(), factureId).stream().findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable"));
            invoice = (Invoice) f[0];
            party = (UUID) f[1];
            bc = (UUID) f[2];
            int before = (Integer) f[3];
            amount = invoice.leftToPay();
            String name = "Facture " + (invoice.reference() == null ? "sans numéro" : invoice.reference());
            label = before == 0 ? name : name + ", solde";
            part = name + ", versement " + (before + 1);
        }
        Object[] who = party == null ? new Object[] {null, null} : jdbc.query("select name, type from party where id = ? and org_id = ?",
                (rs, i) -> new Object[] {rs.getString(1), rs.getString(2)}, party, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable"));
        List<Invoice> open = "OUT".equals(k) && party != null && factureId == null
                ? jdbc.query(INVOICES + " and f.supplier_party_id = ? order by f.due_date nulls last, f.invoice_date limit 5",
                        (rs, i) -> invoice(rs), me.getId(), me.getOrgId(), party)
                : List.of();
        return new Prepared(account, origin, party, (String) who[0], (String) who[1],
                invoice == null ? null : invoice.projectId(), invoice == null ? null : invoice.projectName(), bc, amount,
                invoice == null ? null : "Reste à payer de la facture", label, part, usualMode(me, party), invoice, open, only);
    }

    public Draft draft(Authentication auth, UUID id) {
        AppUser me = me(auth);
        return jdbc.query("""
                select hydra_invoice_now(m.facture_id), m.bc_id, m.no_invoice_reason,
                       (select coalesce(nullif(trim(s.comment), ''), 'Sans motif écrit') from process_step_instance s
                         where s.status = 'REJECTED' and s.instance_id = (   -- a refusal clears the link: look for its last visa
                                 select i.id from process_instance i where i.org_id = m.org_id and i.subject_type = 'CASH_MOVEMENT'
                                    and i.subject_id = m.id order by i.created_at desc limit 1) limit 1) as refusal,
                       m.status = 'DRAFT' and m.process_instance_id is null and (m.created_by = ? or ?) as can_cancel, m.for_party_id,
                       array_to_string(m.delivery_refs, ', '),
                       (m.created_by = ? or ?) and exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING'
                          and not exists (select 1 from process_step_instance s where s.instance_id = i.id and s.step_key = 'APPROVE' and s.status = 'DONE')),
                       m.status = 'DRAFT' and m.movement_type <> 'OUT', m.created_by, m.amount, case m.movement_type when 'TRANSFER' then m.to_pot_id end   -- a payment has its own approval
                  from cash_movement m
                 where m.id = ? and m.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, (rs, i) -> new Draft(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                        rs.getObject(6, UUID.class), rs.getString(7), rs.getBoolean(8), withholdings.kept(me.getOrgId(), id),
                        rs.getBoolean(9) ? otherMustPost(me, rs.getObject(10, UUID.class), rs.getBigDecimal(11), rs.getObject(12, UUID.class)) : null),
                me.getId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), Boolean.TRUE.equals(me.getIsOwner()), id, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Opération introuvable"));
    }

    /** Money for a partner: the gérant (D354). Otherwise a second person above the limit of the company. */
    private String otherMustPost(AppUser me, UUID author, BigDecimal amount, UUID toPot) {
        String partner = partners.refusal(me, toPot, amount);
        return partner != null ? partner : ledger.selfPostRefusal(me, author, amount);
    }

    /** Wordings of operations this person may read: same payee first, then same chantier, then the most used. */
    public List<String> labels(Authentication auth, String kind, String q, UUID partyId, UUID projectId) {
        AppUser me = me(auth);
        String text = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (text.length() < 2 && partyId == null) return List.of();
        return jdbc.queryForList("""
                select label from (
                  select max(m.label) as label, bool_or(m.party_id = ?::uuid) as same_party, bool_or(m.project_id = ?::uuid) as same_site,
                         count(*) as used, max(m.movement_date) as last
                    from cash_movement m
                   where m.org_id = ? and m.movement_type = ? and m.status <> 'VOID' and m.label is not null and m.facture_id is null
                     and m.movement_date > current_date - 730 and lower(m.label) like ?
                     and (? or m.party_id = ?::uuid)
                     and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                   group by lower(trim(m.label))) x
                 order by coalesce(same_party, false) desc, coalesce(same_site, false) desc, used desc, last desc limit 5
                """, String.class, partyId, projectId, me.getOrgId(), kind(kind), "%" + like(text) + "%",
                text.length() >= 2, partyId, me.getId());
    }

    /** Arguments: me, company. Reading what is left to pay asks for the right of « À payer ». */
    private static final String INVOICES = """
            select f.id, f.reference, f.due_date, f.project_id, p.name as project_name, f.supplier_party_id, f.bc_id, b.left_to_pay, b.net_to_pay, b.paid, b.in_progress,
                   (select count(*) from payment_allocation_state a where a.facture_id = f.id and a.state <> 'NONE') as payments
              from facture f join facture_balance b on b.facture_id = f.id join project p on p.id = f.project_id
              join app_user u on u.id = ? and hydra_has_permission(u.id, 'CASH_SUBMIT')
             where f.org_id = ? and f.status = 'VALIDATED' and b.left_to_pay > 0 and hydra_sees_project(f.project_id, u.id, 'CASH_SUBMIT')
            """;

    private static Invoice invoice(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getString("reference"), rs.getObject("due_date", LocalDate.class),
                rs.getBigDecimal("left_to_pay"), rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getBigDecimal("net_to_pay"), rs.getBigDecimal("paid"), rs.getBigDecimal("in_progress"));
    }

    /** The account this person used last for this kind of operation, if it is still open. */
    private UUID lastAccount(AppUser me, String kind) {
        String side = "IN".equals(kind) ? "to_pot_id" : "from_pot_id";
        return jdbc.queryForList("select p.id from cash_movement m join cash_pot p on p.id = m." + side
                        + " where m.org_id = ? and m.created_by = ? and m.movement_type = ? and p.active order by m.created_at desc limit 1",
                UUID.class, me.getOrgId(), me.getId(), kind).stream().findFirst().orElse(null);
    }

    /** T454: the first payment of a person. One account only can pay: nothing to choose. */
    private UUID onlyOneWithMoney(AppUser me) {
        List<UUID> full = jdbc.queryForList("""
                select p.id from cash_pot p join cash_pot_leg l on l.pot_id = p.id
                 where p.org_id = ? and p.active and hydra_sees_pot(p.id, ?) and (p.type <> 'BANK' or ? or hydra_has_permission(?, 'BANK_READ'))
                 group by p.id having sum(l.signed_amount) > 0 limit 2
                """, UUID.class, me.getOrgId(), me.getId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        return full.size() == 1 ? full.getFirst() : null;
    }

    /** Family of the means used last to pay this third party (a transfer, a cheque…). */
    private String usualMode(AppUser me, UUID party) {
        return party == null ? null : jdbc.queryForList("""
                select payment_mode from cash_movement where org_id = ? and party_id = ? and movement_type = 'OUT' and status = 'POSTED'
                   and payment_mode is not null order by movement_date desc, created_at desc limit 1
                """, String.class, me.getOrgId(), party).stream().findFirst().orElse(null);
    }

    static String kind(String kind) {
        String k = kind == null ? "" : kind.trim().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(k)) throw new BadRequestException("KIND_INVALID", "Choisissez Payer, Encaisser ou Transférer.");
        return k;
    }

    private static String like(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
