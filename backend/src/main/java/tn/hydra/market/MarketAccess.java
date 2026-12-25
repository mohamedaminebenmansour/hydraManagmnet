package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.tax.TaxRates;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * T27 (spec §3): who may see or change a client market. A market belongs to a chantier: a role « Chantiers affectés » sees only those of its chantiers
 * ({@code hydra_sees_project}). A market of another company, or of a chantier this person does not see, answers 404 (AC-05).
 */
@Component
public class MarketAccess {

    public static final String READ = "MARKET_READ";
    public static final String WRITE = "MARKET_WRITE";
    public static final String ISSUE = "MARKET_ISSUE";
    public static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** The head of a market, as stored. */
    public record Header(UUID id, String reference, UUID projectId, String projectName, UUID partyId, String partyName, LocalDate signedOn,
                         BigDecimal vatRate, BigDecimal retentionRate, String retentionBase, BigDecimal rsRate, BigDecimal vatWithholdingRate,
                         BigDecimal advanceAmount, BigDecimal advanceRecoveryRate, String note, int version) {

        Decompte.Terms terms() {
            return new Decompte.Terms(vatRate, retentionRate, "HT".equals(retentionBase), rsRate, vatWithholdingRate, advanceAmount, advanceRecoveryRate);
        }

        /** T85 (TX5): the terms with the legal rates of this day. */
        Decompte.Terms terms(List<TaxRates.Change> changes, LocalDate day) {
            return new Decompte.Terms(TaxRates.on(changes, TaxRates.Kind.VAT, day, vatRate), retentionRate, "HT".equals(retentionBase),
                    TaxRates.on(changes, TaxRates.Kind.CLIENT_RS, day, rsRate), TaxRates.on(changes, TaxRates.Kind.CLIENT_VAT, day, vatWithholdingRate), advanceAmount, advanceRecoveryRate);
        }
    }

    static final String HEADER_SQL = """
            select m.id, m.reference, m.project_id, p.name, m.party_id, t.name, m.signed_on, m.vat_rate, m.retention_rate, m.retention_base,
                   m.rs_rate, m.vat_withholding_rate, m.advance_amount, m.advance_recovery_rate, m.note, m.version
              from mkt_market m join project p on p.id = m.project_id join party t on t.id = m.party_id
             where m.org_id = ? and m.archived_at is null and (? or hydra_sees_project(m.project_id, ?, ?))
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public MarketAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    public boolean sees(AppUser me, UUID projectId, String perm) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, projectId, me.getId(), perm));
    }

    public boolean has(AppUser me, String perm) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?)", Boolean.class, me.getId(), perm));
    }

    /** The markets this person sees with this permission. */
    public List<Header> headers(AppUser me, String perm) {
        return jdbc.query(HEADER_SQL + " order by p.name", (rs, n) -> header(rs), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm);
    }

    /** Every market of the company, whoever asks: for a rule that must give the same day to everybody. Never shown as it is. */
    List<Header> ofCompany(UUID orgId) {
        return jdbc.query(HEADER_SQL + " order by m.created_at, m.id", (rs, n) -> header(rs), orgId, true, null, null);
    }

    /** One market seen with this permission, else 404. */
    public Header header(AppUser me, UUID id, String perm) {
        return jdbc.query(HEADER_SQL + " and m.id = ?", (rs, n) -> header(rs), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm, id)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("MARKET_NOT_FOUND", "Marché client introuvable."));
    }

    /** The market of a décompte, seen with this permission, else 404. */
    public Header headerOfDecompte(AppUser me, UUID decompteId, String perm) {
        List<UUID> found = jdbc.queryForList("select market_id from mkt_decompte where id = ? and org_id = ? and archived_at is null",
                UUID.class, decompteId, me.getOrgId());
        if (found.isEmpty()) throw new ResourceNotFoundException("MKT_DECOMPTE_NOT_FOUND", "Décompte introuvable.");
        return header(me, found.get(0), perm);
    }

    private static Header header(ResultSet rs) throws SQLException {
        return new Header(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, UUID.class),
                rs.getString(6), day(rs.getDate(7)), rs.getBigDecimal(8), rs.getBigDecimal(9), rs.getString(10), rs.getBigDecimal(11),
                rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getBigDecimal(14), rs.getString(15), rs.getInt(16));
    }

    static LocalDate day(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
