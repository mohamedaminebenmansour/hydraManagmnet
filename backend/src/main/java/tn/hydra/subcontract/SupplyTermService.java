package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.subcontract.SupplyTerms.Kind;
import tn.hydra.subcontract.SupplyTerms.Table;
import tn.hydra.subcontract.SupplyTerms.Term;
import tn.hydra.subcontract.SupplyTerms.Who;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** T165 (docs/modules/subcontract/qui-apporte-quoi.md): writes who brings what, for the company, a chantier or a contract, and freezes it at the signature. */
@Service
public class SupplyTermService {

    public record Item(UUID id, String name, String unit) {}

    /** A ready table (plan-metier/27 §3.2): who brings each kind; what it does not name stays « à décider ». */
    public record Model(String code, String label, String hint, Map<Kind, Who> who) {}

    /** The place of the table: contractId, else projectId, else the company. */
    public record Place(UUID contractId, UUID projectId) {}

    /**
     * from: where the table that counts comes from, null when nobody wrote one. own: written here. frozen: signed, nothing moves. onPaper: signed without a table, it may be copied
     * once from the paper. rev: goes back with the change, so that two people do not write over each other.
     */
    public record Page(String from, boolean own, List<Term> terms, boolean canEdit, boolean frozen, boolean onPaper, boolean canSite, boolean canCompany, String rev, List<Model> models, List<Item> items) {}

    public record TermRequest(String kind, UUID itemId, String who, BigDecimal price, String unit) {}

    /** terms empty: this place says nothing any more, the one above counts. */
    public record Change(List<TermRequest> terms, String rev) {}

    static final List<Model> MODELS = List.of(
            new Model("KEYS", "Clé en main", "Il apporte tout. Nous payons le travail fini.", all(Who.HE)),
            new Model("SUPPORT", "Travail + appui", "Nous donnons le matériel et l'appui, et nous les déduisons. Le cas le plus courant.",
                    Map.of(Kind.MATERIAL, Who.DEDUCT, Kind.MACHINE, Who.DEDUCT, Kind.DRIVER, Who.DEDUCT, Kind.FUEL, Who.DEDUCT, Kind.LODGING, Who.HE)),
            new Model("HOURS", "Régie", "Il apporte ses ouvriers, nous donnons le reste sans déduire.",
                    Map.of(Kind.MATERIAL, Who.FREE, Kind.MACHINE, Who.FREE, Kind.DRIVER, Who.FREE, Kind.FUEL, Who.FREE, Kind.LODGING, Who.HE)),
            new Model("FIXED", "Forfait", "Nous donnons le matériel, il apporte tout pour le poser.",
                    Map.of(Kind.MATERIAL, Who.FREE, Kind.MACHINE, Who.HE, Kind.DRIVER, Who.HE, Kind.FUEL, Who.HE, Kind.LODGING, Who.HE)));

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final SupplyTerms terms;
    private final EventLogService audit;

    public SupplyTermService(JdbcTemplate jdbc, SubcontractAccess access, SupplyTerms terms, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.terms = terms;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Place p) {
        UUID org = me.getOrgId(), site = p.projectId();
        List<Term> own;
        Table now;
        boolean edit, frozen = false, onPaper = false;
        if (p.contractId() != null) {
            Header h = access.header(me, p.contractId(), SubcontractAccess.READ);
            site = h.projectId();
            own = terms.rows(org, null, h.id());
            now = terms.of(org, h.id(), site);
            boolean signed = signed(h.id());
            frozen = signed && !own.isEmpty();
            onPaper = signed && own.isEmpty();
            edit = !frozen && access.may(me, site, signed ? SubcontractAccess.VALIDATE : SubcontractAccess.WRITE);
        } else {
            if (site != null) site(me, site, SubcontractAccess.READ);
            own = terms.rows(org, site, null);
            now = terms.of(org, site);
            edit = site == null ? access.has(me, "ORG_SETTINGS") : access.may(me, site, SubcontractAccess.VALIDATE);
        }
        List<Item> items = !edit ? List.of() : jdbc.query("select id, name, uom from stock_item where org_id = ? and active order by name limit 2000",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org);
        return new Page(now == null ? null : now.from(), !own.isEmpty(), now == null ? List.of() : now.terms(), edit, frozen, onPaper, access.may(me, site, SubcontractAccess.VALIDATE),
                access.has(me, "ORG_SETTINGS"), rev(own), MODELS, items);
    }

    @Transactional
    public void save(AppUser me, Place p, Change r) {
        UUID org = me.getOrgId();
        if (r == null || r.terms() == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        List<Term> asked = check(org, r.terms());
        boolean signed = false;
        if (p.contractId() != null) {
            Header h = access.header(me, p.contractId(), SubcontractAccess.WRITE);
            lock(me, h.id());                                       // the signature takes the same row: never a table half frozen
            signed = signed(h.id());
            if (signed) {
                access.header(me, h.id(), SubcontractAccess.VALIDATE);
                if (!access.may(me, h.projectId(), SubcontractAccess.VALIDATE)) throw new BusinessRuleException("SUBCONTRACT_SUPPLY_SIGNED", "Le contrat est signé : la personne qui valide les travaux recopie ce que dit le papier.");
                if (!terms.rows(org, null, h.id()).isEmpty()) throw new BusinessRuleException("SUBCONTRACT_SUPPLY_FROZEN", "Ce contrat est signé : qui apporte quoi ne change plus.");
                if (asked.isEmpty()) throw new BadRequestException("SUBCONTRACT_SUPPLY_EMPTY", "Dites au moins une chose.");
            }
        } else {
            if (p.projectId() != null) site(me, p.projectId(), SubcontractAccess.VALIDATE);
            jdbc.query("select pg_advisory_xact_lock(hashtext(?))", rs -> { }, "supply" + (p.projectId() == null ? org : p.projectId()));
        }
        UUID site = p.contractId() != null ? null : p.projectId();
        List<Term> own = terms.rows(org, site, p.contractId());
        if (!Objects.equals(r.rev(), rev(own))) throw new BusinessRuleException("SUBCONTRACT_SUPPLY_CHANGED", "Une autre personne vient de changer ce tableau. Rechargez la page, puis recommencez.");
        write(me, site, p.contractId(), own, asked);
        if (signed) freeze(me, p.contractId());
        if (p.contractId() != null) audit.log("SUBCONTRACT_SUPPLY_CHANGED", "sub_contract", p.contractId(), "{}");
        else audit.log("SUPPLY_RULE_CHANGED", site == null ? "organization" : "project", site == null ? org : site, "{}");
    }

    /** SG1 + QA-3, called by the signature: the table that counts today becomes the one of this contract, for good. */
    void sign(AppUser me, Header h) {
        Table t = terms.of(me.getOrgId(), h.id(), h.projectId());
        if (t == null) return;
        if (!"CONTRACT".equals(t.from())) write(me, null, h.id(), List.of(), t.terms());
        freeze(me, h.id());
    }

    void unsign(UUID contractId) { jdbc.update("update sub_contract_check set supply_frozen_at = null where contract_id = ?", contractId); }

    private void freeze(AppUser me, UUID contractId) {
        jdbc.update("update sub_contract_check set supply_frozen_at = now(), updated_by = ?, updated_at = now() where contract_id = ?", me.getId(), contractId);
    }

    private void lock(AppUser me, UUID contractId) {
        jdbc.update("insert into sub_contract_check (contract_id, org_id, updated_by) values (?, ?, ?) on conflict do nothing", contractId, me.getOrgId(), me.getId());
        jdbc.queryForObject("select version from sub_contract_check where contract_id = ? for update", Integer.class, contractId);
    }

    /** Only what changed is written, so the history says what changed. */
    private void write(AppUser me, UUID site, UUID contract, List<Term> before, List<Term> after) {
        Map<String, Term> old = new HashMap<>();
        before.forEach(t -> old.put(key(t), t));
        String at = " org_id = ? and project_id is not distinct from ? and contract_id is not distinct from ? and kind = ? and item_id is not distinct from ?";
        for (Term t : after) {
            Term o = old.remove(key(t));
            if (o == null) {
                jdbc.update("insert into sub_supply_term (org_id, project_id, contract_id, kind, item_id, who, price, unit, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                        me.getOrgId(), site, contract, t.kind().name(), t.itemId(), t.who().name(), t.price(), t.unit(), me.getId());
            } else if (!line(o).equals(line(t))) {
                jdbc.update("update sub_supply_term set who = ?, price = ?, unit = ?, updated_by = ?, updated_at = now() where" + at,
                        t.who().name(), t.price(), t.unit(), me.getId(), me.getOrgId(), site, contract, t.kind().name(), t.itemId());
            }
        }
        for (Term gone : old.values()) jdbc.update("delete from sub_supply_term where" + at, me.getOrgId(), site, contract, gone.kind().name(), gone.itemId());
    }

    private List<Term> check(UUID org, List<TermRequest> asked) {
        if (asked.size() > 200) throw new BadRequestException("SUBCONTRACT_SUPPLY_TOO_MANY", "200 lignes au plus.");
        Set<String> seen = new HashSet<>();
        List<Term> out = asked.stream().map(t -> {
            Kind kind;
            Who who;
            try {
                kind = Kind.valueOf(String.valueOf(t.kind()));
                who = Who.valueOf(String.valueOf(t.who()));
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("SUBCONTRACT_SUPPLY_INVALID", "Pour chaque ligne, dites qui l'apporte.");
            }
            Item item = null;
            if (t.itemId() != null) {
                if (kind != Kind.MATERIAL) throw new BadRequestException("SUBCONTRACT_SUPPLY_INVALID", "Un article du stock se dit dans « Matériel ».");
                item = jdbc.query("select id, name, uom from stock_item where id = ? and org_id = ?", (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), t.itemId(), org)
                        .stream().findFirst().orElseThrow(() -> new BadRequestException("SUBCONTRACT_SUPPLY_ITEM", "Article inconnu : rechargez la page."));
            }
            BigDecimal price = who == Who.DEDUCT ? t.price() : null;
            String label = item == null ? kind.label : item.name(), unit = price == null ? null : item == null ? ContractService.blank(t.unit()) : item.unit();
            if (price != null && (price.signum() <= 0 || price.compareTo(MAX) >= 0 || price.stripTrailingZeros().scale() > 3)) {
                throw new BadRequestException("SUBCONTRACT_SUPPLY_PRICE", "« " + label + " » : le prix est positif, avec trois décimales au plus.");
            }
            if (price != null && kind == Kind.MATERIAL && item == null) {
                throw new BadRequestException("SUBCONTRACT_SUPPLY_PRICE", "Un seul prix pour tout le matériel n'a pas de sens : ajoutez l'article, puis son prix.");
            }
            if (price != null && (unit == null || unit.length() > 12)) throw new BadRequestException("SUBCONTRACT_SUPPLY_UNIT", "« " + label + " » : dites le prix de quoi (heure, jour, litre…).");
            Term term = new Term(kind, t.itemId(), label, who, price, unit);
            if (!seen.add(key(term))) throw new BadRequestException("SUBCONTRACT_SUPPLY_TWICE", "« " + label + " » est écrit deux fois.");
            return term;
        }).toList();
        return out;
    }

    private void site(AppUser me, UUID projectId, String perm) {
        Boolean known = jdbc.queryForObject("select exists (select 1 from project where id = ? and org_id = ?)", Boolean.class, projectId, me.getOrgId());
        if (!Boolean.TRUE.equals(known) || !access.sees(me, projectId, perm)) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
    }

    private boolean signed(UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_contract_check where contract_id = ? and signed_at is not null)", Boolean.class, contractId));
    }

    private static Map<Kind, Who> all(Who who) {
        Map<Kind, Who> out = new java.util.EnumMap<>(Kind.class);
        for (Kind k : Kind.values()) if (k != Kind.OTHER) out.put(k, who);
        return out;
    }

    private static String key(Term t) { return t.kind() + "/" + t.itemId(); }

    private static String line(Term t) { return key(t) + "/" + t.who() + "/" + (t.price() == null ? "" : t.price().setScale(3).toPlainString()) + "/" + t.unit(); }

    private static String rev(List<Term> terms) { return Integer.toHexString(terms.stream().map(SupplyTermService::line).sorted().toList().hashCode()); }
}
