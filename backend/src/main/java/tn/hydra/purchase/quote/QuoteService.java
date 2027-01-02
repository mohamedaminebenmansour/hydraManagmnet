package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tn.hydra.common.PressOnce;

/**
 * Writes a quote (docs/modules/purchase/devis.md). A draft is saved whole and changes nothing else. « Vérifier » is the moment a person confirms it: the arithmetic
 * is checked (DV3), the names are remembered (DV4) and the paper is frozen (DV1). A correction is a new version; the old one counts until the new one is checked.
 */
@Service
public class QuoteService {

    /** id: null for a new line; a line of the draft that is not in the list is removed. factor: ignored when both units are the same. */
    public record Line(UUID id, String reference, String words, UUID itemId, BigDecimal factor, BigDecimal quantity, String unit, BigDecimal unitPrice, BigDecimal discountPct,
                       BigDecimal vatRate, BigDecimal printedTotal) {}

    public record Draft(UUID projectId, UUID supplierId, UUID requestId, String number, LocalDate quotedOn, LocalDate validUntil, BigDecimal discountPct, String transport,
                        BigDecimal transportAmount, Integer deliveryDays, Integer paymentDays, BigDecimal printedTotal, String note, List<Line> lines, Integer version) {}

    private static final Set<String> TRANSPORT = Set.of("INCLUDED", "EXTRA", "UNKNOWN");
    private static final int MAX_LINES = 200;

    private final JdbcTemplate jdbc;
    private final QuoteAccess access;
    private final QuoteQuery query;
    private final SupplierNames names;
    private final PaperFiles papers;
    private final EventLogService audit;

    public QuoteService(JdbcTemplate jdbc, QuoteAccess access, QuoteQuery query, SupplierNames names, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.names = names;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AppUser me, Draft d) {
        check(me, d);
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        UUID id = jdbc.queryForObject("insert into supplier_quote (org_id, project_id, supplier_id, created_by) values (?, ?, ?, ?) returning id", UUID.class,
                me.getOrgId(), d.projectId(), d.supplierId(), me.getId());
        write(me, id, d);
        audit.log("QUOTE_CREATED", "supplier_quote", id, "{}");
        return id;
    }

    @Transactional
    public void save(AppUser me, UUID id, Draft d) {
        QuoteQuery.Quote old = open(me, id, d == null ? null : d.version());
        check(me, d);
        if (old.documentId() != null && !old.projectId().equals(d.projectId())) {
            throw new BusinessRuleException("QUOTE_PAPER_FILED", "Le papier est déjà classé dans le dossier de « " + old.projectName() + " » : annulez ce devis et saisissez-le sur le bon chantier.");
        }
        write(me, id, d);
        audit.log("QUOTE_CHANGED", "supplier_quote", id, "{}");
    }

    /** reason: why the paper is accepted although its own amounts do not fall right. */
    @Transactional
    public void confirm(AppUser me, UUID id, Integer version, String reason) {
        QuoteQuery.Quote q = open(me, id, version);
        if (q.quotedOn() == null) throw new BadRequestException("QUOTE_DATE", "Indiquez la date écrite sur le devis.");
        if (q.lines().isEmpty()) throw new BadRequestException("QUOTE_LINES", "Ajoutez au moins une ligne.");
        for (int i = 0; i < q.lines().size(); i++) {
            QuoteQuery.Line l = q.lines().get(i);
            if (l.words() == null && l.reference() == null) throw new BadRequestException("QUOTE_WORDS", "Ligne " + (i + 1) + " : écrivez le nom donné par le fournisseur.");
            if (l.unitPrice() == null) throw new BadRequestException("QUOTE_PRICE", "Ligne " + (i + 1) + " : il manque le prix unitaire.");
            if (l.unit() == null) throw new BadRequestException("QUOTE_UNIT", "Ligne " + (i + 1) + " : il manque l'unité.");
        }
        if (!q.gaps().isEmpty() && (reason == null || reason.isBlank())) {
            throw new BusinessRuleException("QUOTE_GAP", "Les montants du papier ne tombent pas juste : corrigez la saisie, ou écrivez pourquoi vous acceptez le devis ainsi.");
        }
        jdbc.update("update supplier_quote set state = 'CHECKED', gap_reason = ?, checked_by = ?, checked_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                q.gaps().isEmpty() ? null : QuoteAccess.reason(reason), me.getId(), me.getId(), id, me.getOrgId());
        if (q.replacesId() != null) {
            jdbc.update("update supplier_quote set state = 'REPLACED', version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and state = 'CHECKED'", me.getId(), q.replacesId(), me.getOrgId());
        }
        for (QuoteQuery.Line l : q.lines()) names.teach(me, q.supplierId(), l.reference(), l.words(), l.unit(), l.itemId(), l.factor());
        audit.log("QUOTE_CHECKED", "supplier_quote", id, "{\"gaps\":" + q.gaps().size() + "}");
    }

    /** DV1: a copy to correct. Pressed twice, it opens the same copy. */
    @Transactional
    public UUID correct(AppUser me, UUID id) {
        QuoteQuery.Quote q = locked(me, id);
        if (q.correctedBy() != null) return q.correctedBy();
        if (!"CHECKED".equals(q.state())) throw new BusinessRuleException("QUOTE_STATE", "Seul un devis vérifié se corrige.");
        UUID copy = jdbc.queryForObject("""
                insert into supplier_quote (org_id, project_id, supplier_id, request_id, number, quoted_on, valid_until, discount_pct, transport, transport_amount, delivery_days, payment_days,
                                            printed_total, total_ht, note, document_id, read_by, replaces_id, created_by)
                select org_id, project_id, supplier_id, request_id, number, quoted_on, valid_until, discount_pct, transport, transport_amount, delivery_days, payment_days,
                       printed_total, total_ht, note, document_id, read_by, id, ? from supplier_quote where id = ? and org_id = ? returning id
                """, UUID.class, me.getId(), id, me.getOrgId());
        jdbc.update("""
                insert into supplier_quote_line (org_id, quote_id, position, reference, words, item_id, factor, quantity, unit, unit_price, discount_pct, vat_rate, printed_total, as_read)
                select org_id, ?, position, reference, words, item_id, factor, quantity, unit, unit_price, discount_pct, vat_rate, printed_total, as_read
                  from supplier_quote_line where quote_id = ? and org_id = ?
                """, copy, id, me.getOrgId());
        audit.log("QUOTE_CORRECTED", "supplier_quote", id, "{\"by\":\"" + copy + "\"}");
        return copy;
    }

    @Transactional
    public void cancel(AppUser me, UUID id, Integer version, String reason) {
        QuoteQuery.Quote q = locked(me, id);
        same(q, version);
        if (!Set.of("DRAFT", "CHECKED").contains(q.state())) throw new BusinessRuleException("QUOTE_STATE", "Ce devis est déjà remplacé ou annulé.");
        if (q.correctedBy() != null) throw new BusinessRuleException("QUOTE_CORRECTING", "Une correction de ce devis est ouverte : vérifiez-la ou annulez-la d'abord.");
        jdbc.update("update supplier_quote set state = 'CANCELLED', cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                QuoteAccess.reason(reason), me.getId(), id, me.getOrgId());
        audit.log("QUOTE_CANCELLED", "supplier_quote", id, "{}");
    }

    /** The material of a line, said after « Vérifier »: the paper does not change, only our reading of it. */
    @Transactional
    public void link(AppUser me, UUID id, UUID line, UUID item, BigDecimal factor) {
        QuoteQuery.Quote q = locked(me, id);
        if (!"CHECKED".equals(q.state())) throw new BusinessRuleException("QUOTE_STATE", "Reliez cette ligne dans le brouillon.");
        QuoteQuery.Line l = q.lines().stream().filter(x -> x.id().equals(line)).findFirst().orElseThrow(QuoteQuery::notFound);
        if (item == null) throw new BadRequestException("QUOTE_ITEM", "Choisissez l'article.");
        BigDecimal f = factor(l.unit(), units(me, Set.of(item)).get(item), factor);
        if (f == null) throw new BadRequestException("QUOTE_FACTOR", "Dites combien de nos unités il y a dans une unité du fournisseur.");
        jdbc.update("update supplier_quote_line set item_id = ?, factor = ? where id = ? and org_id = ?", item, f, line, me.getOrgId());
        jdbc.update("update supplier_quote set version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", me.getId(), id, me.getOrgId());
        names.teach(me, q.supplierId(), l.reference(), l.words(), l.unit(), item, f);
        audit.log("QUOTE_LINE_LINKED", "supplier_quote", id, "{\"line\":\"" + line + "\"}");
    }

    /** The paper itself: in the draft, or later when it was forgotten. A paper already joined to a checked quote stays. */
    @Transactional
    public void paper(Authentication auth, AppUser me, UUID id, MultipartFile file) {
        QuoteQuery.Quote q = locked(me, id);
        if (!"DRAFT".equals(q.state()) && !("CHECKED".equals(q.state()) && q.documentId() == null)) throw new BusinessRuleException("QUOTE_STATE", "Le papier de ce devis ne change plus : utilisez « Corriger ».");
        UUID document = papers.keep(auth, q.projectId(), "05_ACHAT.DEVIS", "Devis " + q.supplierName() + (q.number() == null ? "" : " " + q.number()), DocType.AUTRE, file);
        jdbc.update("update supplier_quote set document_id = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", document, me.getId(), id, me.getOrgId());
        audit.log("QUOTE_PAPER_ADDED", "supplier_quote", id, "{}");
    }

    // ---- Writing the draft ----

    private void write(AppUser me, UUID id, Draft d) {
        List<QuoteRules.Amounts> amounts = d.lines().stream().map(l -> new QuoteRules.Amounts(l.quantity(), l.unitPrice(), l.discountPct(), null)).toList();
        jdbc.update("""
                update supplier_quote set project_id = ?, supplier_id = ?, request_id = ?, number = ?, quoted_on = ?, valid_until = ?, discount_pct = ?, transport = ?, transport_amount = ?,
                       delivery_days = ?, payment_days = ?, printed_total = ?, total_ht = ?, note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?
                """, d.projectId(), d.supplierId(), d.requestId(), QuoteAccess.text(d.number(), 60, "Le numéro"), d.quotedOn(), d.validUntil(), zero(d.discountPct()), d.transport(),
                "EXTRA".equals(d.transport()) ? d.transportAmount() : null, d.deliveryDays(), d.paymentDays(), d.printedTotal(), QuoteRules.total(amounts, d.discountPct()),
                QuoteAccess.text(d.note(), 1000, "La note"), me.getId(), id, me.getOrgId());

        Set<UUID> before = new HashSet<>(jdbc.queryForList("select id from supplier_quote_line where quote_id = ? and org_id = ?", UUID.class, id, me.getOrgId()));
        Set<UUID> items = new HashSet<>();
        for (Line l : d.lines()) if (l.itemId() != null) items.add(l.itemId());
        Map<UUID, String> units = units(me, items);
        Set<UUID> kept = new HashSet<>();
        for (int i = 0; i < d.lines().size(); i++) {
            Line l = d.lines().get(i);
            if (l.id() != null && (!before.contains(l.id()) || !kept.add(l.id()))) throw new BusinessRuleException("QUOTE_LINE_MISMATCH", "Une ligne n'appartient pas à ce devis : rouvrez-le.");
            BigDecimal factor = l.itemId() == null ? null : factor(l.unit(), units.get(l.itemId()), l.factor());
            Object[] values = {i, QuoteAccess.text(l.reference(), 60, "La référence"), QuoteAccess.text(l.words(), 300, "Le nom de l'article"), l.itemId(), factor, l.quantity(),
                    QuoteAccess.text(l.unit(), 20, "L'unité"), l.unitPrice(), zero(l.discountPct()), l.vatRate(), l.printedTotal(), id, me.getOrgId(), l.id()};
            jdbc.update(l.id() == null ? """
                    insert into supplier_quote_line (position, reference, words, item_id, factor, quantity, unit, unit_price, discount_pct, vat_rate, printed_total, quote_id, org_id, id)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, coalesce(?::uuid, gen_random_uuid()))
                    """ : """
                    update supplier_quote_line set position = ?, reference = ?, words = ?, item_id = ?, factor = ?, quantity = ?, unit = ?, unit_price = ?, discount_pct = ?, vat_rate = ?,
                           printed_total = ? where quote_id = ? and org_id = ? and id = ?
                    """, values);
        }
        before.removeAll(kept);
        for (UUID gone : before) jdbc.update("delete from supplier_quote_line where id = ? and org_id = ?", gone, me.getOrgId());
    }

    private void check(AppUser me, Draft d) {
        if (d == null || d.supplierId() == null) throw new BadRequestException("QUOTE_SUPPLIER", "Choisissez le fournisseur.");
        access.requireProject(me, d.projectId());
        if (!exists("select exists (select 1 from party where id = ? and org_id = ? and active)", d.supplierId(), me.getOrgId())) throw new BadRequestException("QUOTE_SUPPLIER", "Fournisseur introuvable : rechargez la page.");
        if (d.requestId() != null && !exists("select exists (select 1 from price_request where id = ? and org_id = ? and project_id = ? and cancelled_at is null)", d.requestId(), me.getOrgId(), d.projectId())) {
            throw new BadRequestException("QUOTE_REQUEST", "Ce besoin n'est pas sur ce chantier, ou il est annulé.");
        }
        if (d.transport() == null || !TRANSPORT.contains(d.transport())) throw new BadRequestException("QUOTE_TRANSPORT", "Dites si le transport est inclus.");
        if (d.validUntil() != null && d.quotedOn() != null && d.validUntil().isBefore(d.quotedOn())) throw new BadRequestException("QUOTE_VALIDITY", "La fin de validité est avant la date du devis.");
        if (d.quotedOn() != null && d.quotedOn().isAfter(LocalDate.now().plusDays(1))) throw new BadRequestException("QUOTE_DATE", "La date du devis est dans le futur.");
        days(d.deliveryDays(), 730, "Le délai de livraison");
        days(d.paymentDays(), 365, "Le délai de paiement");
        QuoteAccess.percent(d.discountPct(), "La remise du devis");
        QuoteAccess.number(d.transportAmount(), 3, true, "Le transport");
        QuoteAccess.number(d.printedTotal(), 3, true, "Le total écrit");
        if (d.lines() == null || d.lines().size() > MAX_LINES) throw new BadRequestException("QUOTE_LINES", "Un devis a au plus " + MAX_LINES + " lignes.");
        for (int i = 0; i < d.lines().size(); i++) {
            Line l = d.lines().get(i);
            String at = "Ligne " + (i + 1) + ", ";
            QuoteAccess.number(l.quantity(), 4, false, at + "la quantité");
            QuoteAccess.number(l.unitPrice(), 3, true, at + "le prix unitaire");
            QuoteAccess.percent(l.discountPct(), at + "la remise");
            QuoteAccess.percent(l.vatRate(), at + "la TVA");
            QuoteAccess.number(l.printedTotal(), 3, true, at + "le montant écrit");
            QuoteAccess.number(l.factor(), 6, false, at + "la conversion");
        }
    }

    private static void days(Integer n, int max, String what) {
        if (n != null && (n < 0 || n > max)) throw new BadRequestException("QUOTE_DAYS", what + " : entre 0 et " + max + " jours.");
    }

    /** DV6. Same unit: one for one, whatever was typed. */
    private static BigDecimal factor(String theirs, String ours, BigDecimal typed) {
        if (ours == null) throw new BadRequestException("QUOTE_ITEM", "Article inconnu : rechargez la page.");
        QuoteAccess.number(typed, 6, false, "La conversion");
        return !QuoteRules.unitKey(theirs).isEmpty() && QuoteRules.unitKey(theirs).equals(QuoteRules.unitKey(ours)) ? BigDecimal.ONE : typed;
    }

    private Map<UUID, String> units(AppUser me, Set<UUID> items) {
        Map<UUID, String> out = new HashMap<>();
        if (!items.isEmpty()) {
            jdbc.query("select id, uom from stock_item where org_id = ? and id = any(?)", rs -> { out.put(rs.getObject(1, UUID.class), rs.getString(2)); }, me.getOrgId(), items.toArray(UUID[]::new));
        }
        return out;
    }

    private boolean exists(String sql, Object... args) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args)); }

    private static BigDecimal zero(BigDecimal n) { return n == null ? BigDecimal.ZERO : n; }

    /** The row is held until the end, so two people cannot check, correct or cancel the same quote at once. */
    private QuoteQuery.Quote locked(AppUser me, UUID id) {
        jdbc.queryForList("select id from supplier_quote where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        QuoteQuery.Quote q = query.one(me, id);
        if (!q.mayWrite()) throw QuoteQuery.notFound();
        return q;
    }

    private QuoteQuery.Quote open(AppUser me, UUID id, Integer version) {
        QuoteQuery.Quote q = locked(me, id);
        if (!"DRAFT".equals(q.state())) throw new BusinessRuleException("QUOTE_STATE", "Ce devis n'est plus un brouillon. S'il est vérifié, utilisez « Corriger ».");
        same(q, version);
        return q;
    }

    private static void same(QuoteQuery.Quote q, Integer version) {
        if (version == null || version != q.version()) throw new BusinessRuleException("QUOTE_CHANGED", "Quelqu'un a modifié ce devis pendant que vous l'aviez ouvert : rouvrez-le.");
    }
}
