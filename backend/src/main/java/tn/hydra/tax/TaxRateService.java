package tn.hydra.tax;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.tax.TaxRates.Kind;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** T85 (docs/modules/platform/taux-dates.md): the page « Entreprise → Taux »: read, prepare, record and cancel a legal rate. */
@Service
public class TaxRateService {

    public record Row(UUID id, Kind kind, BigDecimal rate, LocalDate from, boolean general, String reason, String by, int records, boolean used) {}

    public record Now(Kind kind, String label, BigDecimal rate) {}

    public record Page(List<Now> now, List<Row> rows) {}

    /**
     * A running market or subcontract the rate could touch (TX3). from: the first day for this one, later than asked when a paper already exists (after: its last day, TX2).
     * usual: it has the general rate of the day before, so it is ticked.
     */
    public record Target(UUID id, boolean market, String label, String project, BigDecimal now, LocalDate from, LocalDate after, boolean usual) {}

    public record Request(Kind kind, BigDecimal rate, LocalDate from, Boolean general, String reason, List<UUID> records) {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final TaxRates rates;
    private final AppUserRepository users;
    private final EventLogService audit;

    public TaxRateService(JdbcTemplate jdbc, TaxRates rates, EventLogService audit, AppUserRepository users) {
        this.jdbc = jdbc;
        this.rates = rates;
        this.audit = audit;
        this.users = users;
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me) {
        Map<Kind, BigDecimal> now = rates.general(me.getOrgId(), LocalDate.now(TUNIS));
        List<Row> rows = jdbc.query("""
                select r.id, r.kind, r.rate, r.valid_from, r.general, r.reason, coalesce(u.full_name, u.email), count(x.id),
                       coalesce(bool_or(hydra_tax_paper_after(x.market_id, x.contract_id, x.valid_from)), false)
                  from tax_rate r left join app_user u on u.id = r.created_by left join tax_rate_use x on x.tax_rate_id = r.id
                 where r.org_id = ? and r.cancelled_at is null group by r.id, u.full_name, u.email order by r.valid_from desc, r.created_at desc
                """, (rs, n) -> new Row(rs.getObject(1, UUID.class), Kind.valueOf(rs.getString(2)), rs.getBigDecimal(3), rs.getDate(4).toLocalDate(), rs.getBoolean(5),
                rs.getString(6), rs.getString(7), rs.getInt(8), rs.getBoolean(9)), me.getOrgId());
        return new Page(List.of(Kind.values()).stream().map(k -> new Now(k, k.label, now.get(k))).toList(), rows);
    }

    @Transactional(readOnly = true)
    public List<Now> current(AppUser me) {
        return page(me).now();
    }

    /** TX3. Those that already have this rate on that day are left out. */
    @Transactional(readOnly = true)
    public List<Target> targets(AppUser me, Kind kind, LocalDate from, BigDecimal rate) {
        if (kind == null || from == null) throw new BadRequestException("TAX_RATE_EMPTY", "Choisissez le taux et sa date de départ.");
        BigDecimal before = rates.general(me.getOrgId(), from.minusDays(1)).get(kind);
        String column = switch (kind) { case VAT -> "vat_rate"; case CLIENT_RS -> "rs_rate"; case CLIENT_VAT -> "vat_withholding_rate"; };
        List<Target> out = new ArrayList<>(jdbc.query("select m.id, m.reference || ' · ' || t.name, p.name, m." + column + """
                , (select max(d.period_end) from mkt_decompte d where d.market_id = m.id and d.status = 'ISSUED' and d.archived_at is null)
                  from mkt_market m join project p on p.id = m.project_id join party t on t.id = m.party_id
                 where m.org_id = ? and m.archived_at is null order by p.name
                """, (rs, n) -> target(rs, true, me, kind, from, before), me.getOrgId()));
        if (kind == Kind.VAT) {
            out.addAll(jdbc.query("""
                    select c.id, c.reference || ' · ' || t.name, p.name, c.vat_rate,
                           (select max(a.period_end) from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null)
                      from sub_contract c join project p on p.id = c.project_id join party t on t.id = c.party_id
                     where c.org_id = ? and c.archived_at is null and c.price_basis = 'HT' order by p.name, c.reference
                    """, (rs, n) -> target(rs, false, me, kind, from, before), me.getOrgId()));
        }
        return out.stream().filter(t -> rate == null || t.now().compareTo(rate) != 0).toList();
    }

    private Target target(java.sql.ResultSet rs, boolean market, AppUser me, Kind kind, LocalDate from, BigDecimal before) throws java.sql.SQLException {
        UUID id = rs.getObject(1, UUID.class);
        LocalDate paper = rs.getDate(5) == null || rs.getDate(5).toLocalDate().isBefore(from) ? null : rs.getDate(5).toLocalDate();
        LocalDate start = paper == null ? from : paper.plusDays(1);
        BigDecimal now = TaxRates.on(rates.of(me.getOrgId(), id), kind, start, rs.getBigDecimal(4));
        return new Target(id, market, rs.getString(2), rs.getString(3), now, start, paper, now.compareTo(before) == 0);
    }

    /** TX1 to TX4, TX8: the rate and where it applies, together. */
    @Transactional
    public UUID save(AppUser me, Request r) {
        if (r == null || r.kind() == null || r.rate() == null) throw new BadRequestException("TAX_RATE_EMPTY", "Choisissez le taux et sa nouvelle valeur.");
        if (r.rate().signum() < 0 || r.rate().compareTo(BigDecimal.valueOf(r.kind().max)) > 0 || r.rate().stripTrailingZeros().scale() > 2) {
            throw new BadRequestException("TAX_RATE_INVALID", r.kind().label + " : un pourcentage entre 0 et " + r.kind().max + ", deux décimales au plus.");
        }
        if (r.from() == null || r.from().getYear() < 2000 || r.from().isAfter(LocalDate.now(TUNIS).plusYears(2))) {
            throw new BadRequestException("TAX_RATE_DATE", "Indiquez le premier jour du taux, au plus tard dans deux ans.");
        }
        String reason = r.reason() == null ? "" : r.reason().trim();
        if (reason.length() < 3 || reason.length() > 300) throw new BadRequestException("TAX_RATE_REASON", "Indiquez le texte qui change ce taux (loi de finances, attestation).");
        boolean general = !Boolean.FALSE.equals(r.general());
        Set<UUID> asked = new HashSet<>(r.records() == null ? List.of() : r.records());
        if (!general && asked.isEmpty()) throw new BadRequestException("TAX_RATE_NOWHERE", "Cochez au moins un marché ou un contrat, ou choisissez « pour toute la société ».");
        // one at a time for the company: two people who type the law the same morning
        jdbc.queryForList("select id from organization where id = ? for no key update", me.getOrgId());
        if (general) {
            Integer same = jdbc.queryForObject("select count(*) from tax_rate where org_id = ? and kind = ? and valid_from = ? and general and cancelled_at is null",
                    Integer.class, me.getOrgId(), r.kind().name(), Date.valueOf(r.from()));
            if (same != null && same > 0) {
                throw new BusinessRuleException("TAX_RATE_EXISTS", r.kind().label + " a déjà un taux à partir du " + r.from().format(DAY) + ". Annulez-le d'abord s'il est faux.");
            }
        }
        List<Target> chosen = targets(me, r.kind(), r.from(), null).stream().filter(t -> asked.contains(t.id())).toList();
        if (chosen.size() != asked.size()) throw new BadRequestException("TAX_RATE_UNKNOWN", "Un marché ou un contrat coché n'existe plus : rechargez la page.");
        UUID id = jdbc.queryForObject("insert into tax_rate (org_id, kind, rate, valid_from, general, reason, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id", UUID.class,
                me.getOrgId(), r.kind().name(), r.rate(), Date.valueOf(r.from()), general, reason, me.getId());
        for (Target t : chosen) {
            jdbc.update("insert into tax_rate_use (org_id, tax_rate_id, market_id, contract_id, valid_from, created_by) values (?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), id, t.market() ? t.id() : null, t.market() ? null : t.id(), Date.valueOf(t.from()), me.getId());
        }
        audit.log("TAX_RATE_ADDED", "tax_rate", id, "{\"kind\":\"" + r.kind() + "\",\"rate\":\"" + r.rate().toPlainString() + "\",\"from\":\"" + r.from() + "\",\"records\":" + chosen.size() + "}");
        return id;
    }

    /** TX7: the database refuses it once a paper used the rate (TAX_RATE_USED). */
    @Transactional
    public void cancel(AppUser me, UUID id) {
        int n = jdbc.update("update tax_rate set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ? and cancelled_at is null", me.getId(), id, me.getOrgId());
        if (n == 0) throw new ResourceNotFoundException("TAX_RATE_NOT_FOUND", "Taux introuvable, ou déjà annulé.");
        audit.log("TAX_RATE_CANCELLED", "tax_rate", id, "{}");
    }
}
