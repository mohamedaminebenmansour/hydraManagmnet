package tn.hydra.subcontract;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T24 (spec ST6, ST7): « pour qui ? ». A stock exit or a payment to someone else is given to one subcontractor; a person decides whether it is
 * deducted. HYDRA never deducts alone: the decision starts from the contract and « Demander » leaves it to decide (CS-3).
 */
@Service
public class ChargeService {

    /**
     * A document that may be linked. mine: a stock exit given to this subcontractor (shown first). price: the proposed unit price of a stock exit,
     * priceRule: where it comes from (« Dernier prix de commande BC-… »), null when there is none to propose. decision: what the link will write; said: why, in the words of
     * his contract, null when it has no table (T165); fixed: the price is the one of his contract.
     */
    public record Candidate(String source, UUID refId, LocalDate date, String label, String who, BigDecimal quantity, String unit,
                            BigDecimal amount, BigDecimal price, String priceRule, boolean mine, String decision, String said, boolean fixed) {}

    public record LinkRequest(String source, UUID refId, BigDecimal unitPrice, String note) {}

    public record DecideRequest(String decision, BigDecimal unitPrice, String note, Integer version) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final EventLogService audit;
    private final SupplyTerms terms;

    public ChargeService(JdbcTemplate jdbc, SubcontractAccess access, EventLogService audit, SupplyTerms terms) {
        this.terms = terms;
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    /**
     * ST6: the stock exits of the chantier (those given to this subcontractor first) and the posted payments of the chantier to others (those made
     * for him first, ST16), not yet linked and not inside the starting position (SD3).
     */
    @Transactional(readOnly = true)
    public List<Candidate> candidates(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        List<Candidate> stock = stock(me, h, false);
        List<Candidate> pay = payments(me, h, false);
        return java.util.stream.Stream.concat(stock.stream(), pay.stream()).toList();
    }

    /** ST14 + ST16: what was given to him or paid for him and is not on his account yet. The caller has checked the right. */
    List<Candidate> handed(AppUser me, Header h) {
        return java.util.stream.Stream.concat(stock(me, h, true).stream(), payments(me, h, true).stream()).toList();
    }

    /** ST16: the posted payments of the chantier to others than him, not cancelled, not linked; onlyMine: those made « pour » him. */
    List<Candidate> payments(AppUser me, Header h, boolean onlyMine) {
        return jdbc.query("""
                select m.id, m.movement_date, coalesce(m.label, m.number, 'Paiement'), t.name, m.amount, m.number, m.for_party_id = ?
                  from cash_movement m left join party t on t.id = m.party_id
                 where m.org_id = ? and m.project_id = ? and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null
                   and m.party_id is distinct from ? and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
                   and (not ? or m.for_party_id = ?) and not hydra_sub_covered(?, m.movement_date, coalesce(m.posted_at, m.created_at))
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                   and not exists (select 1 from sub_charge c where c.movement_id = m.id and c.archived_at is null)
                 order by m.for_party_id = ? desc nulls last, m.movement_date desc, m.created_at desc limit 200
                """, (rs, n) -> new Candidate("PAYMENT", rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(),
                rs.getString(3) + (rs.getString(6) == null ? "" : " (" + rs.getString(6) + ")"), rs.getString(4), null, null,
                rs.getBigDecimal(5), null, null, rs.getBoolean(7), h.supplyRule(), null, false), h.partyId(), me.getOrgId(), h.projectId(), h.partyId(), onlyMine, h.partyId(), h.id(), h.partyId());
    }

    /**
     * ST14: the stock exits of the chantier not linked yet, those given to this subcontractor first, each with its proposed price.
     * onlyMine: only those given to him (« Remis à ce sous-traitant, pas encore rattaché »); the caller has checked the right.
     */
    List<Candidate> stock(AppUser me, Header h, boolean onlyMine) {
        SupplyTerms.Table table = terms.of(me.getOrgId(), h.id(), h.projectId());
        return jdbc.query("""
                select sm.id, sm.move_date, i.name, t.name, sm.qty, sm.uom, sm.party_id = ?, lp.unit_price, coalesce(lp.number, lp.reference), i.id
                  from stock_move sm join stock_item i on i.id = sm.item_id left join party t on t.id = sm.party_id
                  left join lateral (select l.unit_price, po.number, po.reference from purchase_order_line l join purchase_order po on po.id = l.purchase_order_id
                                      where l.org_id = sm.org_id and l.item_id = sm.item_id and l.unit_price is not null and po.status <> 'DRAFT'
                                        and po.status <> 'CANCELLED'
                                      order by po.ordered_at desc, l.created_at desc limit 1) lp on true
                 where sm.org_id = ? and sm.project_id = ? and sm.move_type in ('OUT', 'DIRECT_USE') and (not ? or sm.party_id = ?)
                   and not hydra_sub_covered(?, sm.move_date, sm.created_at) and not exists (select 1 from stock_move r where r.reverses_id = sm.id)
                   and not exists (select 1 from sub_charge c where c.stock_move_id = sm.id and c.archived_at is null)
                 order by sm.party_id = ? desc nulls last, sm.move_date desc, sm.created_at desc limit 200
                """, (rs, n) -> {
            SupplyTerms.Proposal said = table == null ? null : SupplyTerms.item(table, rs.getObject(10, UUID.class), rs.getString(3), rs.getString(6));
            boolean fixed = said != null && said.price() != null;
            BigDecimal price = fixed ? said.price() : rs.getBigDecimal(8);
            String bc = rs.getString(9);
            return new Candidate("STOCK", rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                    rs.getString(6), price == null ? null : Account.money(rs.getBigDecimal(5).multiply(price)), price,
                    fixed ? "Prix de son contrat" : price == null ? null : "Dernier prix de commande" + (bc == null ? "" : " " + bc), rs.getBoolean(7),
                    said == null ? h.supplyRule() : said.decision(), said == null ? null : said.text(), fixed);
        }, h.partyId(), me.getOrgId(), h.projectId(), onlyMine, h.partyId(), h.id(), h.partyId());
    }

    @Transactional
    public UUID link(AppUser me, UUID contractId, LinkRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null || r.refId() == null || !List.of("STOCK", "PAYMENT").contains(String.valueOf(r.source()))) {
            throw new BadRequestException("SUB_CHARGE_INVALID", "Choisissez une sortie de stock ou un paiement.");
        }
        note(r.note());
        boolean stock = "STOCK".equals(r.source());
        if (stock) price(r.unitPrice());
        Candidate found = candidates(me, contractId).stream().filter(c -> c.source().equals(r.source()) && c.refId().equals(r.refId())).findFirst().orElseThrow(() ->
                new BusinessRuleException("SUB_CHARGE_TAKEN", "Ce document est déjà relié à un sous-traitant, ou n'est pas de ce chantier. Rechargez la liste."));
        // The price was agreed once, in the contract: another one is a decision with its reason, not an entry (T165, QA-4).
        if (found.fixed() && found.price().compareTo(r.unitPrice()) != 0) {
            throw new BusinessRuleException("SUB_CHARGE_PRICE_FIXED", "Son contrat fixe ce prix à " + SubcontractWords.amount(found.price()) + " TND. Rechargez la page.");
        }
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into sub_charge (org_id, contract_id, source, stock_move_id, movement_id, unit_price, decision, note, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), contractId, r.source(), stock ? r.refId() : null, stock ? null : r.refId(),
                    stock ? r.unitPrice() : null, found.decision(), ContractService.note(r.note()), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUB_CHARGE_TAKEN", "Ce document est déjà relié à un sous-traitant. Rechargez la liste.");
        }
        audit.log("SUB_CHARGE_LINKED", "sub_charge", id, "{\"decision\":\"" + found.decision() + "\"}");
        return id;
    }

    /** ST7: Déduire, Offert, or back to « À décider ». The price of a stock exit may be corrected at the same time. */
    @Transactional
    public void decide(AppUser me, UUID id, DecideRequest r) {
        Header h = access.headerOf(me, "sub_charge", id, SubcontractAccess.VALIDATE);
        if (r == null || !List.of("DEDUCT", "OFFERED", "ASK").contains(String.valueOf(r.decision()))) {
            throw new BadRequestException("SUB_CHARGE_DECISION_INVALID", "Choisissez « Déduire », « Offert » ou « À décider ».");
        }
        note(r.note());
        Map<String, Object> row = jdbc.queryForMap("select source, unit_price, version from sub_charge where id = ?", id);
        version(row, r.version());
        BigDecimal price = r.unitPrice();
        if ("STOCK".equals(row.get("source"))) price(price == null ? (BigDecimal) row.get("unit_price") : price);
        else price = null;
        if ("STOCK".equals(row.get("source"))) against(me, h, id, r, price);
        jdbc.update("""
                update sub_charge set decision = ?, unit_price = coalesce(?, unit_price), note = ?, decided_by = ?, decided_at = now(), version = version + 1
                 where id = ? and org_id = ?
                """, r.decision(), price, ContractService.note(r.note()), "ASK".equals(r.decision()) ? null : me.getId(), id, me.getOrgId());
        audit.log("SUB_CHARGE_DECIDED", "sub_charge", id, "{\"decision\":\"" + r.decision() + "\"}");
    }

    /** QA-4: a person may decide against the contract, and says why. */
    private void against(AppUser me, Header h, UUID id, DecideRequest r, BigDecimal price) {
        SupplyTerms.Table table = terms.of(me.getOrgId(), h.id(), h.projectId());
        if (table == null || "ASK".equals(r.decision())) return;
        SupplyTerms.Proposal said = jdbc.queryForObject("select i.id, i.name, m.uom from sub_charge c join stock_move m on m.id = c.stock_move_id join stock_item i on i.id = m.item_id where c.id = ?",
                (rs, n) -> SupplyTerms.item(table, rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), id);
        boolean same = "ASK".equals(said.decision()) || said.decision().equals(r.decision()) && (said.price() == null || "OFFERED".equals(r.decision()) || said.price().compareTo(price) == 0);
        if (!same && (r.note() == null || r.note().trim().length() < 3)) {
            throw new BusinessRuleException("SUB_CHARGE_REASON", said.text() + " Dites pourquoi vous décidez autrement.");
        }
    }

    @Transactional
    public void unlink(AppUser me, UUID id, Integer version) {
        access.headerOf(me, "sub_charge", id, SubcontractAccess.WRITE);
        version(jdbc.queryForMap("select version from sub_charge where id = ?", id), version);
        jdbc.update("update sub_charge set archived_at = now(), version = version + 1 where id = ? and org_id = ?", id, me.getOrgId());
        audit.log("SUB_CHARGE_UNLINKED", "sub_charge", id, "{}");
    }

    private static void version(Map<String, Object> row, Integer version) {
        if (version == null || version != ((Number) row.get("version")).intValue()) {
            throw new BusinessRuleException("SUB_CHARGE_CHANGED", "Une autre personne vient de changer cette déduction. Rechargez la page, puis recommencez.");
        }
    }

    private static void price(BigDecimal p) {
        if (p == null || p.signum() < 0 || p.compareTo(MAX) >= 0 || p.stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("SUB_CHARGE_PRICE_INVALID", "Indiquez le prix unitaire de ce que vous lui avez fourni (positif, trois décimales au plus).");
        }
    }

    private static void note(String n) {
        if (n != null && n.length() > 500) throw new BadRequestException("SUB_CHARGE_NOTE_TOO_LONG", "La note a 500 caractères au plus.");
    }
}
