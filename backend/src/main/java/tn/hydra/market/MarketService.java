package tn.hydra.market;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T27 (spec §4, MK6): a client market, its rates and its start advance. One action = one transaction. */
@Service
public class MarketService {

    public record MarketRequest(UUID projectId, UUID partyId, String reference, LocalDate signedOn, BigDecimal vatRate, BigDecimal retentionRate,
                                String retentionBase, BigDecimal rsRate, BigDecimal vatWithholdingRate, BigDecimal advanceAmount,
                                BigDecimal advanceRecoveryRate, String note, Integer version) {}

    public record Option(UUID id, String label) {}

    /** For the form: the chantiers with an active priced bordereau and no market yet, and the parties that may be the client (not subcontractors). */
    public record Options(List<Option> projects, List<Option> parties) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final EventLogService audit;

    public MarketService(JdbcTemplate jdbc, MarketAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Options options(AppUser me) {
        List<Option> projects = jdbc.query("""
                select p.id, p.name from project p
                 where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF'
                   and (? or hydra_sees_project(p.id, ?, 'MARKET_WRITE'))
                   and exists (select 1 from bordereau_version v join bordereau_line bl on bl.version_id = v.id
                                where v.project_id = p.id and v.status = 'ACTIVE' and bl.quantity is not null and bl.unit_price is not null)
                   and not exists (select 1 from mkt_market m where m.project_id = p.id and m.archived_at is null)
                 order by p.name
                """, (rs, n) -> new Option(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId());
        List<Option> parties = jdbc.query("select id, name from party where org_id = ? and type <> 'SUB' and active and merged_into is null order by name",
                (rs, n) -> new Option(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId());
        return new Options(projects, parties);
    }

    @Transactional
    public UUID create(AppUser me, MarketRequest r) {
        check(me, r);
        if (r.projectId() == null || !access.sees(me, r.projectId(), MarketAccess.WRITE)) throw new BadRequestException("MARKET_PROJECT_UNKNOWN", "Chantier inconnu.");
        Integer priced = jdbc.queryForObject("""
                select count(*) from bordereau_version v join bordereau_line bl on bl.version_id = v.id
                 where v.org_id = ? and v.project_id = ? and v.status = 'ACTIVE' and bl.quantity is not null and bl.unit_price is not null
                """, Integer.class, me.getOrgId(), r.projectId());
        if (priced == null || priced == 0) {
            throw new BusinessRuleException("MARKET_NO_BORDEREAU",
                    "Ce chantier n'a pas de bordereau actif avec des prix. Importez-le dans Chantiers → Bordereau.");
        }
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into mkt_market (org_id, project_id, party_id, reference, signed_on, vat_rate, retention_rate, retention_base, rs_rate,
                                            vat_withholding_rate, advance_amount, advance_recovery_rate, note, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), r.projectId(), r.partyId(), clean(r.reference()), date(r.signedOn()), rate(r.vatRate(), "19"),
                    rate(r.retentionRate(), "10"), base(r.retentionBase()), rate(r.rsRate(), "1.5"), rate(r.vatWithholdingRate(), "25"),
                    rate(r.advanceAmount(), "0"), rate(r.advanceRecoveryRate(), "0"), note(r.note()), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("MARKET_EXISTS", "Ce chantier a déjà un marché client.");
        }
        audit.log("MARKET_CREATED", "mkt_market", id, "{}");
        return id;
    }

    /** MK6: once a décompte is issued, the database refuses a change of the client, the rates or the advance (MKT_MARKET_LOCKED). */
    @Transactional
    public void change(AppUser me, UUID id, MarketRequest r) {
        Header h = access.header(me, id, MarketAccess.WRITE);
        locked(me, h, r);
        check(me, r);
        if (r.version() == null || r.version() != h.version()) changed();
        if (r.projectId() != null && !h.projectId().equals(r.projectId())) {
            throw new BusinessRuleException("MARKET_PROJECT_FIXED", "Le chantier d'un marché ne change pas : créez le marché de l'autre chantier.");
        }
        jdbc.update("""
                update mkt_market set party_id = ?, reference = ?, signed_on = ?, vat_rate = ?, retention_rate = ?, retention_base = ?, rs_rate = ?,
                       vat_withholding_rate = ?, advance_amount = ?, advance_recovery_rate = ?, note = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and version = ?
                """, r.partyId(), clean(r.reference()), date(r.signedOn()), rate(r.vatRate(), "19"), rate(r.retentionRate(), "10"), base(r.retentionBase()),
                rate(r.rsRate(), "1.5"), rate(r.vatWithholdingRate(), "25"), rate(r.advanceAmount(), "0"), rate(r.advanceRecoveryRate(), "0"),
                note(r.note()), me.getId(), id, me.getOrgId(), h.version());
        audit.log("MARKET_CHANGED", "mkt_market", id, "{}");
    }

    /** Said before any other check: on a locked market, a rate out of bounds is not the reason. The trigger hydra_mkt_guard stays the guard. */
    private void locked(AppUser me, Header h, MarketRequest r) {
        if (r == null) return;
        boolean same = h.partyId().equals(r.partyId()) && base(r.retentionBase()).equals(h.retentionBase())
                && h.vatRate().compareTo(rate(r.vatRate(), "19")) == 0 && h.retentionRate().compareTo(rate(r.retentionRate(), "10")) == 0
                && h.rsRate().compareTo(rate(r.rsRate(), "1.5")) == 0 && h.vatWithholdingRate().compareTo(rate(r.vatWithholdingRate(), "25")) == 0
                && h.advanceAmount().compareTo(rate(r.advanceAmount(), "0")) == 0
                && h.advanceRecoveryRate().compareTo(rate(r.advanceRecoveryRate(), "0")) == 0;
        if (same) return;
        Boolean issued = jdbc.queryForObject("select exists (select 1 from mkt_decompte where org_id = ? and market_id = ? and status = 'ISSUED')",
                Boolean.class, me.getOrgId(), h.id());
        if (Boolean.TRUE.equals(issued)) {
            throw new BusinessRuleException("MKT_MARKET_LOCKED",
                    "Un décompte est déjà émis : les taux, le client et l'avance de ce marché ne changent plus.");
        }
    }

    private void check(AppUser me, MarketRequest r) {
        if (r == null) throw new BadRequestException("MARKET_EMPTY", "Remplissez le marché.");
        String ref = clean(r.reference());
        if (ref.isEmpty() || ref.length() > 60) throw new BadRequestException("MARKET_REFERENCE_INVALID", "La référence du marché a de 1 à 60 caractères.");
        if (r.partyId() == null) throw new BadRequestException("MARKET_CLIENT_MISSING", "Choisissez le client.");
        String type = jdbc.query("select type from party where id = ? and org_id = ? and active and merged_into is null",
                (rs, n) -> rs.getString(1), r.partyId(), me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new BadRequestException("MARKET_CLIENT_UNKNOWN", "Client inconnu."));
        if ("SUB".equals(type)) throw new BadRequestException("MARKET_CLIENT_IS_SUB", "Un sous-traitant ne peut pas être le client d'un marché.");
        if (r.signedOn() != null && r.signedOn().isAfter(LocalDate.now(MarketAccess.TUNIS))) {
            throw new BadRequestException("MARKET_DATE_FUTURE", "La date de signature ne peut pas être dans le futur.");
        }
        between(r.vatRate(), 30, "La TVA");
        between(r.retentionRate(), 20, "La retenue de garantie");
        between(r.rsRate(), 15, "La retenue à la source");
        between(r.vatWithholdingRate(), 100, "La retenue de TVA");
        between(r.advanceRecoveryRate(), 100, "Le remboursement de l'avance");
        if (r.advanceAmount() != null && (r.advanceAmount().signum() < 0 || r.advanceAmount().stripTrailingZeros().scale() > 3
                || r.advanceAmount().compareTo(new BigDecimal("1000000000")) >= 0)) {
            throw new BadRequestException("MARKET_ADVANCE_INVALID", "L'avance est un montant positif avec trois décimales au plus.");
        }
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("MARKET_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
    }

    private static void between(BigDecimal v, int max, String what) {
        if (v != null && (v.signum() < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0 || v.stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("MARKET_RATE_INVALID", what + " est un pourcentage entre 0 et " + max + ", deux décimales au plus.");
        }
    }

    private static String base(String b) {
        if (b == null || b.isBlank()) return "TTC";
        if (!"HT".equals(b) && !"TTC".equals(b)) throw new BadRequestException("MARKET_RETENTION_BASE_INVALID", "La retenue se calcule sur le HT ou le TTC.");
        return b;
    }

    private static BigDecimal rate(BigDecimal v, String fallback) {
        return v == null ? new BigDecimal(fallback) : v;
    }

    static void changed() {
        throw new BusinessRuleException("MARKET_CHANGED", "Une autre personne vient de changer ce marché. Rechargez la page, puis recommencez.");
    }

    static String clean(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    static String note(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static Date date(LocalDate d) {
        return d == null ? null : Date.valueOf(d);
    }
}
