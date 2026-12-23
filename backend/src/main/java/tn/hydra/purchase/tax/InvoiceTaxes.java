package tn.hydra.purchase.tax;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.exception.BadRequestException;
import tn.hydra.purchase.domain.Facture;
import tn.hydra.purchase.tax.PurchaseTaxes.Family;
import tn.hydra.purchase.tax.PurchaseTaxes.InForce;
import tn.hydra.purchase.tax.PurchaseTaxes.Mode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T93 (docs/modules/purchase/taxes-achat.md PX3, PX6 to PX10): the taxes one invoice carries, copied from the list of its day. The amounts are those of the paper. */
@Component
public class InvoiceTaxes {

    /** taxId null: written by hand (PX9); then name, family and maybe value. base: only for a TVA beside another one, else HYDRA finds it (PX7). */
    public record Asked(UUID taxId, String name, Family family, BigDecimal value, BigDecimal base, BigDecimal amount) {}

    /** expected: the calculation, null when there is nothing to calculate. */
    public record Line(UUID taxId, String name, Family family, Mode mode, BigDecimal value, BigDecimal base, BigDecimal amount, BigDecimal expected) {}

    private static final int MAX_LINES = 12;
    private static final BigDecimal MAX = new BigDecimal("999999999999.999");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final PurchaseTaxes taxes;

    public InvoiceTaxes(JdbcTemplate jdbc, PurchaseTaxes taxes) {
        this.jdbc = jdbc;
        this.taxes = taxes;
    }

    /**
     * PX10: checks what was typed and writes TVA and TTC on the invoice, before it is saved. Null when the caller sends no taxes: the invoice keeps the amounts it was given,
     * but an invoice that has taxes cannot get other amounts without them.
     */
    public List<Line> prepare(Facture f, List<Asked> asked, BigDecimal typedTtc) {
        if (asked == null) {
            List<Line> kept = of(f.getOrgId(), f.getId());
            if (!kept.isEmpty() && (sum(kept, Family.VAT).compareTo(zero(f.getAmountTva())) != 0 || total(f, kept).compareTo(zero(f.getAmountTtc())) != 0)) {
                throw new BadRequestException("INVOICE_TAXES_REQUIRED", "Cette facture a le détail de ses taxes : envoyez-le avec les nouveaux montants.");
            }
            return null;
        }
        if (asked.isEmpty() && f.getAmountHt() == null) return List.of();
        if (f.getAmountHt() == null || f.getAmountHt().signum() < 0) throw new BadRequestException("INVOICE_HT_REQUIRED", "Recopiez le total HT avant les taxes.");
        if (asked.size() > MAX_LINES) throw new BadRequestException("INVOICE_TAX_TOO_MANY", "Douze taxes au plus sur une facture.");
        Map<UUID, InForce> list = taxes.on(f.getOrgId(), f.getInvoiceDate()).stream().collect(Collectors.toMap(InForce::id, t -> t));
        Set<UUID> seen = new HashSet<>();
        for (Asked a : asked) {
            if (a.taxId() != null && !list.containsKey(a.taxId())) {
                throw new BadRequestException("INVOICE_TAX_NOT_IN_FORCE", "Une taxe choisie n'est pas en vigueur le " + f.getInvoiceDate().format(DAY) + " : retirez-la, ou vérifiez la date de la facture.");
            }
            if (a.taxId() != null && !seen.add(a.taxId())) throw new BadRequestException("INVOICE_TAX_TWICE", "« " + list.get(a.taxId()).name() + " » est écrite deux fois.");
            if (!money(a.amount()) || a.base() != null && !money(a.base())) throw new BadRequestException("INVOICE_TAX_AMOUNT", "Écrivez le montant de chaque taxe : positif, trois décimales au plus.");
        }
        BigDecimal more = asked.stream().filter(a -> a.taxId() != null && list.get(a.taxId()).inVatBase()).map(Asked::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<Line> lines = new ArrayList<>();
        for (Asked a : asked) lines.add(line(a, a.taxId() == null ? null : list.get(a.taxId()), f.getAmountHt(), more));
        BigDecimal ttc = total(f, lines);
        if (typedTtc != null && typedTtc.compareTo(ttc) != 0) throw new BadRequestException("INVOICE_TOTAL_MISMATCH", "Le total TTC n'est pas la somme du HT et des taxes. Rechargez la page.");
        f.setAmountTva(sum(lines, Family.VAT));
        f.setAmountTtc(ttc);
        return lines;
    }

    private static Line line(Asked a, InForce t, BigDecimal ht, BigDecimal more) {
        String name = t != null ? t.name() : a.name() == null ? "" : a.name().trim();
        if (name.length() < 2 || name.length() > 60) throw new BadRequestException("INVOICE_TAX_NAME", "Écrivez le nom de la taxe, comme sur la facture.");
        Family family = t != null ? t.family() : a.family() == null ? Family.OTHER : a.family();
        BigDecimal value = t != null ? t.value() : a.value();
        if (t == null && value != null && (value.signum() < 0 || value.compareTo(HUNDRED) > 0)) throw new BadRequestException("INVOICE_TAX_VALUE", "Un taux est entre 0 et 100.");
        Mode mode = t != null ? t.mode() : value == null ? Mode.AMOUNT : Mode.PERCENT;
        BigDecimal base = mode == Mode.AMOUNT ? null : a.base() != null ? a.base() : family == Family.VAT ? ht.add(more) : ht;
        return new Line(t == null ? null : t.id(), name, family, mode, value, base, a.amount(), expected(mode, value, base));
    }

    /** PX7: at the third decimal, tax by tax. */
    static BigDecimal expected(Mode mode, BigDecimal value, BigDecimal base) {
        if (value == null) return null;
        if (mode == Mode.AMOUNT) return value;
        return base == null ? null : base.multiply(value).divide(HUNDRED, 3, RoundingMode.HALF_UP);
    }

    /** After the invoice is saved. Null: nothing was sent, nothing moves. */
    public void store(Facture f, List<Line> lines, UUID by) {
        if (lines == null) return;
        jdbc.update("delete from facture_tax where facture_id = ? and org_id = ?", f.getId(), f.getOrgId());
        int order = 0;
        for (Line l : lines) {
            jdbc.update("""
                    insert into facture_tax (org_id, facture_id, purchase_tax_id, name, family, mode, value, base, amount, sort_order, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, f.getOrgId(), f.getId(), l.taxId(), l.name(), l.family().name(), l.mode().name(), l.value(), l.base(), l.amount(), order++, by);
        }
    }

    public List<Line> of(UUID org, UUID factureId) {
        return jdbc.query("select purchase_tax_id, name, family, mode, value, base, amount from facture_tax where org_id = ? and facture_id = ? order by sort_order", (rs, n) -> {
            Mode mode = Mode.valueOf(rs.getString(4));
            BigDecimal value = rs.getBigDecimal(5) == null ? null : rs.getBigDecimal(5).stripTrailingZeros(), base = rs.getBigDecimal(6);
            return new Line(rs.getObject(1, UUID.class), rs.getString(2), Family.valueOf(rs.getString(3)), mode, value, base, rs.getBigDecimal(7), expected(mode, value, base));
        }, org, factureId);
    }

    private static BigDecimal total(Facture f, List<Line> lines) { return zero(f.getAmountHt()).add(sum(lines, null)); }

    private static BigDecimal sum(List<Line> lines, Family family) {
        return lines.stream().filter(l -> family == null || l.family() == family).map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal zero(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static boolean money(BigDecimal v) { return v != null && v.signum() >= 0 && v.compareTo(MAX) <= 0 && v.stripTrailingZeros().scale() <= 3; }
}
