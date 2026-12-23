package tn.hydra.purchase.tax;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.tax.TaxRates;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T93 (docs/modules/purchase/taxes-achat.md), T100 (docs/modules/cash/retenue-a-la-source.md): the taxes of a purchase, and the withholding rules, in force on a day. The list of the first day is written the first time it is read. */
@Component
public class PurchaseTaxes {

    public enum Family { VAT, OTHER, WITHHOLDING }

    public enum Mode { PERCENT, AMOUNT }

    /** value: % or TND, on the day asked. from, below: the totals TTC it applies to, null = no limit (RS2). */
    public record InForce(UUID id, String name, Family family, Mode mode, BigDecimal value, boolean inVatBase, BigDecimal from, BigDecimal below) {

        /** RS2: the minimum is included. */
        public boolean appliesTo(BigDecimal total) {
            return (from == null || total.compareTo(from) >= 0) && (below == null || total.compareTo(below) < 0);
        }
    }

    /** §3 of the spec. The accountant has not confirmed them (52, K-04 and K-08). value null: it follows the general TVA (PX5). */
    private record First(String name, Family family, Mode mode, boolean inVatBase, String value, LocalDate from) {}

    private static final LocalDate Y2018 = LocalDate.of(2018, 1, 1);
    private static final LocalDate Y2021 = LocalDate.of(2021, 1, 1);

    private static final List<First> FIRST = List.of(
            new First("TVA, taux normal", Family.VAT, Mode.PERCENT, false, null, null),
            new First("TVA, taux intermédiaire", Family.VAT, Mode.PERCENT, false, "13", Y2018),
            new First("TVA, taux réduit", Family.VAT, Mode.PERCENT, false, "7", Y2018),
            new First("Sans TVA (exonéré ou suspendu)", Family.VAT, Mode.PERCENT, false, "0", Y2018),
            new First("FODEC", Family.OTHER, Mode.PERCENT, true, "1", Y2018),
            new First("Timbre fiscal", Family.OTHER, Mode.AMOUNT, false, "1", LocalDate.of(2023, 1, 1)));

    /** RS1. The accountant has not confirmed them (52, K-19). The purchases start at MINIMUM, the fees and rents at the first dinar. */
    private static final List<First> FIRST_WITHHOLDING = List.of(
            new First("Achats, société imposée à 20 %", Family.WITHHOLDING, Mode.PERCENT, false, "1", Y2021),
            new First("Achats, personne, ou société imposée à 35 ou 40 %", Family.WITHHOLDING, Mode.PERCENT, false, "1.5", Y2021),
            new First("Achats, société imposée à 10 %", Family.WITHHOLDING, Mode.PERCENT, false, "0.5", Y2021),
            new First("Honoraires, société ou régime réel", Family.WITHHOLDING, Mode.PERCENT, false, "3", Y2021),
            new First("Honoraires, régime forfaitaire", Family.WITHHOLDING, Mode.PERCENT, false, "10", Y2021),
            new First("Loyer d'un local", Family.WITHHOLDING, Mode.PERCENT, false, "10", Y2021));

    private static final BigDecimal MINIMUM = BigDecimal.valueOf(1000);

    private final JdbcTemplate jdbc;
    private final TaxRates rates;

    public PurchaseTaxes(JdbcTemplate jdbc, TaxRates rates) {
        this.jdbc = jdbc;
        this.rates = rates;
    }

    /** So nobody has to set anything up. A tax is stopped, never deleted: an empty list means a new company, or one of before T100 for the withholdings. */
    @Transactional
    public void ensure(UUID org) {
        ensure(org, FIRST, "family <> 'WITHHOLDING'", 0);
        ensure(org, FIRST_WITHHOLDING, "family = 'WITHHOLDING'", 1000);
    }

    private void ensure(UUID org, List<First> list, String which, int order) {
        String there = "select exists (select 1 from purchase_tax where org_id = ? and " + which + ")";
        if (Boolean.TRUE.equals(jdbc.queryForObject(there, Boolean.class, org))) return;
        jdbc.queryForList("select id from organization where id = ? for no key update", org);
        if (Boolean.TRUE.equals(jdbc.queryForObject(there, Boolean.class, org))) return;
        for (First f : list) {
            UUID id = jdbc.queryForObject("""
                    insert into purchase_tax (org_id, name, family, mode, in_vat_base, follows_vat, withheld_on, sort_order) values (?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (org_id, lower(name)) do update set name = excluded.name returning id
                    """, UUID.class, org, f.name(), f.family().name(), f.mode().name(), f.inVatBase(), f.value() == null, f.mode() == Mode.PERCENT, order += 10);
            if (f.value() != null) {
                jdbc.update("insert into purchase_tax_value (org_id, purchase_tax_id, value, valid_from, from_amount, reason) values (?, ?, ?, ?, ?, 'Valeur proposée par HYDRA')",
                        org, id, new BigDecimal(f.value()), Date.valueOf(f.from()), f.family() == Family.WITHHOLDING && f.name().startsWith("Achats") ? MINIMUM : null);
            }
        }
    }

    /** PX2, PX4, PX5: what an invoice of this day may carry, in the order of the list. */
    @Transactional
    public List<InForce> on(UUID org, LocalDate day) {
        return inForce(org, day, "t.family <> 'WITHHOLDING'");
    }

    /** RS1: the withholding rules of this day. */
    @Transactional
    public List<InForce> withholdings(UUID org, LocalDate day) {
        return inForce(org, day, "t.family = 'WITHHOLDING'");
    }

    private List<InForce> inForce(UUID org, LocalDate day, String which) {
        ensure(org);
        BigDecimal vat = rates.general(org, day).get(TaxRates.Kind.VAT);
        return jdbc.query("""
                select t.id, t.name, t.family, t.mode, t.in_vat_base, t.follows_vat, v.value, v.from_amount, v.below_amount
                  from purchase_tax t left join lateral (
                    select value, from_amount, below_amount from purchase_tax_value
                     where purchase_tax_id = t.id and cancelled_at is null and valid_from <= ? order by valid_from desc limit 1) v on true
                 where t.org_id = ? and (t.stopped_from is null or t.stopped_from > ?) and (t.follows_vat or v.value is not null) and \
                """ + which + " order by t.sort_order, t.name",
                (rs, n) -> new InForce(rs.getObject(1, UUID.class), rs.getString(2), Family.valueOf(rs.getString(3)), Mode.valueOf(rs.getString(4)),
                (rs.getBoolean(6) ? vat : rs.getBigDecimal(7)).stripTrailingZeros(), rs.getBoolean(5), rs.getBigDecimal(8), rs.getBigDecimal(9)),
                Date.valueOf(day), org, Date.valueOf(day));
    }
}
