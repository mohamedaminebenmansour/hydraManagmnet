package tn.hydra.purchase.tax;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.tax.PurchaseTaxes.Family;
import tn.hydra.purchase.tax.PurchaseTaxes.InForce;
import tn.hydra.purchase.tax.PurchaseTaxes.Mode;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/** T93 (docs/modules/purchase/taxes-achat.md), T100 (docs/modules/cash/retenue-a-la-source.md): « Entreprise → Taux », the taxes on purchases and the withholding rules. */
@Service
public class PurchaseTaxService {

    /** by null: proposed by HYDRA on the first day. */
    public record Value(UUID id, BigDecimal value, LocalDate from, BigDecimal fromAmount, BigDecimal belowAmount, String reason, String by) {}

    /** now null: no value yet today, or stopped. withheldOn: the withholding is also calculated on it (RS5). values: the newest first. */
    public record Tax(UUID id, String name, Family family, Mode mode, boolean inVatBase, boolean followsVat, boolean withheldOn, LocalDate stoppedFrom, BigDecimal now, List<Value> values) {}

    public record Added(String name, Family family, Mode mode, boolean inVatBase, BigDecimal value, LocalDate from, BigDecimal fromAmount, BigDecimal belowAmount, String reason) {}

    /** fromAmount, belowAmount: the totals TTC it applies to, null = no limit (RS2). */
    public record Changed(BigDecimal value, LocalDate from, BigDecimal fromAmount, BigDecimal belowAmount, String reason) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final BigDecimal MAX_PERCENT = BigDecimal.valueOf(100);
    private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(1_000_000);
    private static final BigDecimal MAX_LIMIT = BigDecimal.valueOf(1_000_000_000);

    private final JdbcTemplate jdbc;
    private final PurchaseTaxes taxes;
    private final EventLogService audit;
    private final AppUserRepository users;

    public PurchaseTaxService(JdbcTemplate jdbc, PurchaseTaxes taxes, EventLogService audit, AppUserRepository users) {
        this.jdbc = jdbc;
        this.taxes = taxes;
        this.audit = audit;
        this.users = users;
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    public List<InForce> on(AppUser me, LocalDate day) {
        return taxes.on(me.getOrgId(), day == null ? LocalDate.now(TUNIS) : day);
    }

    @Transactional
    public List<InForce> withholdings(AppUser me) { return taxes.withholdings(me.getOrgId(), LocalDate.now(TUNIS)); }

    @Transactional
    public List<Tax> all(AppUser me) {
        List<InForce> now = Stream.concat(on(me, null).stream(), taxes.withholdings(me.getOrgId(), LocalDate.now(TUNIS)).stream()).toList();
        return jdbc.query("select id, name, family, mode, in_vat_base, follows_vat, stopped_from, withheld_on from purchase_tax where org_id = ? order by sort_order, name", (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class);
            return new Tax(id, rs.getString(2), Family.valueOf(rs.getString(3)), Mode.valueOf(rs.getString(4)), rs.getBoolean(5), rs.getBoolean(6),
                    rs.getBoolean(8), rs.getObject(7, LocalDate.class), now.stream().filter(t -> t.id().equals(id)).map(InForce::value).findFirst().orElse(null), values(me, id));
        }, me.getOrgId());
    }

    private List<Value> values(AppUser me, UUID id) {
        return jdbc.query("""
                select v.id, v.value, v.valid_from, v.reason, coalesce(u.full_name, u.email), v.from_amount, v.below_amount from purchase_tax_value v left join app_user u on u.id = v.created_by
                 where v.org_id = ? and v.purchase_tax_id = ? and v.cancelled_at is null order by v.valid_from desc
                """, (rs, n) -> new Value(rs.getObject(1, UUID.class), rs.getBigDecimal(2).stripTrailingZeros(), rs.getObject(3, LocalDate.class),
                rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getString(4), rs.getString(5)),
                me.getOrgId(), id);
    }

    /** PX1. */
    @Transactional
    public UUID add(AppUser me, Added r) {
        if (r == null || r.family() == null) throw new BadRequestException("PURCHASE_TAX_KIND", "Choisissez : TVA, autre taxe ou retenue à la source.");
        String name = r.name() == null ? "" : r.name().trim().replaceAll("\\s+", " ");
        if (name.length() < 2 || name.length() > 60) throw new BadRequestException("PURCHASE_TAX_NAME", "Écrivez le nom de la taxe, comme sur les factures.");
        Mode mode = r.family() != Family.OTHER || r.mode() == null ? Mode.PERCENT : r.mode();
        String reason = check(mode, r.value(), r.from(), r.fromAmount(), r.belowAmount(), r.reason());
        taxes.ensure(me.getOrgId());
        jdbc.queryForList("select id from organization where id = ? for no key update", me.getOrgId());
        if (jdbc.queryForObject("select count(*) from purchase_tax where org_id = ? and lower(name) = lower(?)", Integer.class, me.getOrgId(), name) > 0) {
            throw new BusinessRuleException("PURCHASE_TAX_EXISTS", "« " + name + " » est déjà dans la liste : changez sa valeur, ou proposez-la de nouveau si elle est arrêtée.");
        }
        UUID id = jdbc.queryForObject("""
                insert into purchase_tax (org_id, name, family, mode, in_vat_base, withheld_on, sort_order, created_by)
                values (?, ?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 10 from purchase_tax where org_id = ?), ?) returning id
                """, UUID.class, me.getOrgId(), name, r.family().name(), mode.name(), r.family() == Family.OTHER && r.inVatBase(), mode == Mode.PERCENT, me.getOrgId(), me.getId());
        insert(me, id, r.value(), r.from(), r.fromAmount(), r.belowAmount(), reason);
        audit.log("PURCHASE_TAX_ADDED", "purchase_tax", id, detail(r.value(), r.from()));
        return id;
    }

    /** PX2: a new value with its first day. */
    @Transactional
    public UUID change(AppUser me, UUID id, Changed r) {
        Tax tax = locked(me, id);
        if (tax.followsVat()) throw new BusinessRuleException("PURCHASE_TAX_FOLLOWS", "Ce taux suit la TVA de la société : changez-la avec « Changer un taux ».");
        if (r == null) throw new BadRequestException("PURCHASE_TAX_VALUE", "Écrivez la nouvelle valeur.");
        String reason = check(tax.mode(), r.value(), r.from(), r.fromAmount(), r.belowAmount(), r.reason());
        if (tax.values().stream().anyMatch(v -> v.from().equals(r.from()))) {
            throw new BusinessRuleException("PURCHASE_TAX_DAY", tax.name() + " a déjà une valeur à partir du " + r.from().format(DAY) + ". Annulez-la d'abord si elle est fausse.");
        }
        UUID value = insert(me, id, r.value(), r.from(), r.fromAmount(), r.belowAmount(), reason);
        audit.log("PURCHASE_TAX_CHANGED", "purchase_tax", id, detail(r.value(), r.from()));
        return value;
    }

    /** PX2: the invoices that took it keep it (PX3). */
    @Transactional
    public void cancel(AppUser me, UUID id, UUID valueId) {
        Tax tax = locked(me, id);
        if (tax.values().stream().noneMatch(v -> v.id().equals(valueId))) throw new ResourceNotFoundException("PURCHASE_TAX_NOT_FOUND", "Valeur introuvable, ou déjà annulée.");
        if (tax.values().size() == 1) throw new BusinessRuleException("PURCHASE_TAX_LAST", "C'est la seule valeur de cette taxe : arrêtez la taxe, ou saisissez d'abord une autre valeur.");
        jdbc.update("update purchase_tax_value set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ?", me.getId(), valueId, me.getOrgId());
        audit.log("PURCHASE_TAX_CANCELLED", "purchase_tax", id, "{}");
    }

    /** PX4. from null: today. */
    @Transactional
    public void stop(AppUser me, UUID id, LocalDate from) {
        locked(me, id);
        LocalDate day = from == null ? LocalDate.now(TUNIS) : from;
        day(day);
        jdbc.update("update purchase_tax set stopped_from = ?, stopped_by = ? where id = ? and org_id = ?", Date.valueOf(day), me.getId(), id, me.getOrgId());
        audit.log("PURCHASE_TAX_STOPPED", "purchase_tax", id, "{\"from\":\"" + day + "\"}");
    }

    @Transactional
    public void resume(AppUser me, UUID id) {
        locked(me, id);
        jdbc.update("update purchase_tax set stopped_from = null, stopped_by = null where id = ? and org_id = ?", id, me.getOrgId());
        audit.log("PURCHASE_TAX_RESUMED", "purchase_tax", id, "{}");
    }

    /** RS5: is the withholding also calculated on this tax? */
    @Transactional
    public void withheldOn(AppUser me, UUID id, boolean yes) {
        if (locked(me, id).family() == Family.WITHHOLDING) throw new BadRequestException("PURCHASE_TAX_KIND", "Une retenue ne se calcule pas sur elle-même.");
        jdbc.update("update purchase_tax set withheld_on = ? where id = ? and org_id = ?", yes, id, me.getOrgId());
        audit.log("PURCHASE_TAX_CHANGED", "purchase_tax", id, "{\"withheldOn\":" + yes + "}");
    }

    /** Two people on the same tax wait for each other. */
    private Tax locked(AppUser me, UUID id) {
        jdbc.queryForList("select id from purchase_tax where id = ? and org_id = ? for no key update", id, me.getOrgId());
        return all(me).stream().filter(t -> t.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("PURCHASE_TAX_NOT_FOUND", "Taxe introuvable."));
    }

    private UUID insert(AppUser me, UUID id, BigDecimal value, LocalDate from, BigDecimal least, BigDecimal below, String reason) {
        return jdbc.queryForObject("insert into purchase_tax_value (org_id, purchase_tax_id, value, valid_from, from_amount, below_amount, reason, created_by) values (?, ?, ?, ?, ?, ?, ?, ?) returning id", UUID.class,
                me.getOrgId(), id, value, Date.valueOf(from), least, below, reason, me.getId());
    }

    /** The reason, trimmed. */
    private static String check(Mode mode, BigDecimal value, LocalDate from, BigDecimal least, BigDecimal below, String reason) {
        boolean percent = mode == Mode.PERCENT;
        if (value == null || value.signum() < 0 || value.compareTo(percent ? MAX_PERCENT : MAX_AMOUNT) > 0 || value.stripTrailingZeros().scale() > (percent ? 2 : 3)) {
            throw new BadRequestException("PURCHASE_TAX_VALUE", percent ? "La valeur est un pourcentage entre 0 et 100, deux décimales au plus." : "La valeur est un montant en TND, trois décimales au plus.");
        }
        day(from);
        if (amountBad(least) || amountBad(below) || below != null && below.compareTo(least == null ? BigDecimal.ZERO : least) <= 0) {
            throw new BadRequestException("PURCHASE_TAX_LIMITS", "Vérifiez les montants : positifs, trois décimales au plus, et « moins de » plus grand que « à partir de ».");
        }
        String text = reason == null ? "" : reason.trim();
        if (text.length() < 3 || text.length() > 300) throw new BadRequestException("PURCHASE_TAX_REASON", "Indiquez le texte ou la raison (loi de finances, attestation).");
        return text;
    }

    private static boolean amountBad(BigDecimal v) { return v != null && (v.signum() < 0 || v.compareTo(MAX_LIMIT) > 0 || v.stripTrailingZeros().scale() > 3); }

    private static void day(LocalDate day) {
        if (day == null || day.getYear() < 2000 || day.isAfter(LocalDate.now(TUNIS).plusYears(2))) {
            throw new BadRequestException("PURCHASE_TAX_DATE", "Indiquez le premier jour, au plus tard dans deux ans.");
        }
    }

    private static String detail(BigDecimal value, LocalDate from) { return "{\"value\":\"" + value.toPlainString() + "\",\"from\":\"" + from + "\"}"; }
}
