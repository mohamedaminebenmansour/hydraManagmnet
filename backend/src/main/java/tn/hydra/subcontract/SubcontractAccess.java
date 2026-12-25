package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.exception.ResourceNotFoundException;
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
 * T24 (spec §4): who may see or change a subcontract. A contract belongs to a chantier: a role « Chantiers affectés » sees only those of its chantiers
 * ({@code hydra_sees_project}). A contract of another company, or of a chantier this person does not see, answers 404 (AC-05).
 */
@Component
public class SubcontractAccess {

    public static final String READ = "SUBCONTRACT_READ";
    public static final String WRITE = "SUBCONTRACT_WRITE";
    public static final String VALIDATE = "SUBCONTRACT_VALIDATE";
    public static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /**
     * The head of a contract, as stored. receivedOn: the day the retention was released; releaseBasis RECEPTION_DEFINITIVE or CAUTION and
     * releaseRef (n° of the PV or of the bank guarantee) say why (ST17).
     */
    public record Header(UUID id, String reference, String title, UUID projectId, String projectName, UUID partyId, String partyName,
                         LocalDate signedOn, String priceBasis, BigDecimal vatRate, BigDecimal retentionRate, BigDecimal advanceCapRate,
                         String supplyRule, LocalDate receivedOn, String note, int version, String releaseBasis, String releaseRef,
                         String advanceWay, BigDecimal advanceShare, BigDecimal advanceFixed) {}

    static final String HEADER_SQL = """
            select c.id, c.reference, c.title, c.project_id, p.name, c.party_id, t.name, c.signed_on, c.price_basis, c.vat_rate, c.retention_rate,
                   c.advance_cap_rate, c.supply_rule, c.received_on, c.note, c.version,
                   c.retention_release_basis, c.retention_release_ref, c.advance_way, c.advance_share, c.advance_fixed
              from sub_contract c join project p on p.id = c.project_id join party t on t.id = c.party_id
             where c.org_id = ? and c.archived_at is null and (? or hydra_sees_project(c.project_id, ?, ?))
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public SubcontractAccess(JdbcTemplate jdbc, AppUserRepository users) {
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

    /** The right and the chantier: finance sees every chantier without holding every right, and must not be shown a button that will be refused. */
    public boolean may(AppUser me, UUID projectId, String perm) {
        return has(me, perm) && sees(me, projectId, perm);
    }

    /** The contracts this person sees with this permission. */
    public List<Header> headers(AppUser me, String perm) {
        return jdbc.query(HEADER_SQL + " order by p.name, t.name, c.reference", (rs, n) -> header(rs),
                me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm);
    }

    /** One contract seen with this permission, else 404. */
    public Header header(AppUser me, UUID id, String perm) {
        return jdbc.query(HEADER_SQL + " and c.id = ?", (rs, n) -> header(rs), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm, id)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("SUBCONTRACT_NOT_FOUND", "Contrat de sous-traitance introuvable."));
    }

    /** The contract of an attachement or of a deduction, seen with this permission, else 404. */
    public Header headerOf(AppUser me, String table, UUID rowId, String perm) {
        if (!List.of("sub_attachment", "sub_charge").contains(table)) throw new IllegalArgumentException(table);
        List<UUID> found = jdbc.queryForList("select contract_id from " + table + " where id = ? and org_id = ? and archived_at is null",
                UUID.class, rowId, me.getOrgId());
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("sub_attachment".equals(table) ? "SUB_ATTACHMENT_NOT_FOUND" : "SUB_CHARGE_NOT_FOUND",
                    "sub_attachment".equals(table) ? "Attachement introuvable." : "Déduction introuvable.");
        }
        return header(me, found.get(0), perm);
    }

    private static Header header(ResultSet rs) throws SQLException {
        return new Header(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
                rs.getObject(6, UUID.class), rs.getString(7), day(rs.getDate(8)), rs.getString(9), rs.getBigDecimal(10), rs.getBigDecimal(11),
                rs.getBigDecimal(12), rs.getString(13), day(rs.getDate(14)), rs.getString(15), rs.getInt(16),
                rs.getString(17), rs.getString(18), rs.getString(19), rs.getBigDecimal(20), rs.getBigDecimal(21));
    }

    static LocalDate day(Date d) {
        return d == null ? null : d.toLocalDate();
    }
}
