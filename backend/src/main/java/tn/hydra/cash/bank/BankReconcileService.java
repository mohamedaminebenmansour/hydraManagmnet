package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.MoneyKind;
import tn.hydra.cash.MovementNature;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.2 (D140): what a person does with a bank line. « Rapprocher » links it to a movement of the same account and
 * amount; « Délier » undoes it; « Créer l'opération » records what the bank shows but nobody entered (fees, a
 * transfer) as a posted movement dated on the bank date, linked to the line. Every bank line moves money, so there
 * is no free-text « explained »: it is linked or it becomes a movement.
 * <p>« Créer l'opération » does not apply the self-post limit (BR-X-07): the bank statement is the independent
 * second proof of the amount and the date (proof level N1, `15` §7.2). Each creation is logged with the line.
 */
@Service
public class BankReconcileService {

    public record MatchRequest(UUID movementId) {}

    public record CreateRequest(String nature, UUID partyId, UUID projectId, String label, String moneyKind) {}

    public record LineResult(UUID lineId, String status, UUID movementId) {}

    private final JdbcTemplate jdbc;
    private final BankImportService imports;
    private final LedgerRules rules;
    private final EventLogService audit;

    public BankReconcileService(JdbcTemplate jdbc, BankImportService imports, LedgerRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.imports = imports;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional
    public LineResult match(Authentication auth, UUID lineId, MatchRequest req) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = openLine(me, lineId);
        UUID movementId = req == null ? null : req.movementId();
        if (movementId == null) throw new BadRequestException("MOVEMENT_REQUIRED", "Choisissez l'opération à rapprocher.");
        List<BigDecimal> leg = jdbc.queryForList("""
                select g.signed_amount from cash_pot_leg g
                 where g.org_id = ? and g.movement_id = ? and g.pot_id = ? and g.status in ('POSTED', 'IN_TRANSIT')
                """, BigDecimal.class, me.getOrgId(), movementId, l.get("pot_id"));
        if (leg.isEmpty()) {
            throw new BadRequestException("MOVEMENT_NOT_ON_ACCOUNT",
                    "Cette opération n'est pas une opération validée de ce compte bancaire.");
        }
        if (leg.get(0).compareTo((BigDecimal) l.get("amount")) != 0) {
            throw new BadRequestException("AMOUNT_DIFFERENT", "Les montants diffèrent : "
                    + BankImportService.fmt(leg.get(0)) + " dans HYDRA, " + BankImportService.fmt((BigDecimal) l.get("amount"))
                    + " à la banque.");
        }
        Integer taken = jdbc.queryForObject("select count(*) from bank_line where movement_id = ? and id <> ?",
                Integer.class, movementId, lineId);
        if (taken != null && taken > 0) {
            throw new BusinessRuleException("MOVEMENT_ALREADY_MATCHED", "Cette opération est déjà rapprochée d'une autre ligne.");
        }
        jdbc.update("""
                update bank_line set status = 'MATCHED', movement_id = ?, matched_auto = false, matched_by = ?,
                       matched_at = now() where id = ?
                """, movementId, me.getId(), lineId);
        audit.log("BANK_LINE_MATCHED", "bank_line", lineId, "{\"movement\":\"" + movementId + "\"}");
        return new LineResult(lineId, "MATCHED", movementId);
    }

    @Transactional
    public LineResult unmatch(Authentication auth, UUID lineId) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = line(me, lineId);
        if (!"MATCHED".equals(l.get("status"))) {
            throw new BusinessRuleException("LINE_NOT_MATCHED", "Cette ligne n'est pas rapprochée.");
        }
        jdbc.update("""
                update bank_line set status = 'UNMATCHED', movement_id = null, matched_auto = false, matched_by = null,
                       matched_at = null where id = ?
                """, lineId);
        audit.log("BANK_LINE_UNMATCHED", "bank_line", lineId, "{\"movement\":\"" + l.get("movement_id") + "\"}");
        return new LineResult(lineId, "UNMATCHED", null);
    }

    @Transactional
    public LineResult createMovement(Authentication auth, UUID lineId, CreateRequest req) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = openLine(me, lineId);
        BigDecimal signed = (BigDecimal) l.get("amount");
        boolean in = signed.signum() > 0;
        UUID pot = (UUID) l.get("pot_id");
        LocalDate day = ((Date) l.get("op_date")).toLocalDate();
        String nature = null;
        if (req != null && req.nature() != null && !req.nature().isBlank()) {
            try {
                nature = MovementNature.from(req.nature()).name();
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("NATURE_INVALID", "Nature inconnue : " + req.nature());
            }
        }
        String kind;
        try {
            kind = MoneyKind.forMovement(in ? "IN" : "OUT", MoneyKind.from(req == null ? null : req.moneyKind())).name();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("MONEY_KIND_INVALID", "Type d'argent inconnu.");
        }
        String label = req != null && req.label() != null && !req.label().isBlank()
                ? req.label().trim() : (String) l.get("label");
        if (label == null || label.isBlank()) label = in ? "Encaissement bancaire" : "Débit bancaire";
        UUID id = UUID.randomUUID();
        String number = rules.nextNumber(me.getOrgId(), day);
        jdbc.update("""
                insert into cash_movement
                  (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id,
                   party_id, label, note, nature, money_kind, number, status, created_by, created_at, posted_by, posted_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'POSTED', ?, now(), ?, now())
                """, id, me.getOrgId(), in ? "IN" : "OUT", signed.abs(), Date.valueOf(day), in ? null : pot, in ? pot : null,
                req == null ? null : req.projectId(), req == null ? null : req.partyId(), label,
                "Créée depuis le relevé bancaire", nature, kind, number, me.getId(), me.getId());
        jdbc.update("""
                update bank_line set status = 'MATCHED', movement_id = ?, matched_auto = false, matched_by = ?,
                       matched_at = now() where id = ?
                """, id, me.getId(), lineId);
        audit.log("BANK_LINE_MOVEMENT_CREATED", "bank_line", lineId,
                "{\"movement\":\"" + id + "\",\"number\":\"" + number + "\",\"amount\":" + signed + "}");
        return new LineResult(lineId, "MATCHED", id);
    }

    private Map<String, Object> openLine(AppUser me, UUID lineId) {
        Map<String, Object> l = line(me, lineId);
        if ("MATCHED".equals(l.get("status")) && !"VOID".equals(l.get("movement_status"))) {
            throw new BusinessRuleException("LINE_ALREADY_MATCHED", "Cette ligne est déjà rapprochée.");
        }
        if (l.get("movement_id") != null) {     // linked to a movement that was cancelled since: free it first
            jdbc.update("update bank_line set status = 'UNMATCHED', movement_id = null where id = ?", lineId);
        }
        return l;
    }

    private Map<String, Object> line(AppUser me, UUID lineId) {
        List<Map<String, Object>> r = jdbc.queryForList("""
                select l.id, l.pot_id, l.op_date, l.label, l.amount, l.status, l.movement_id, m.status as movement_status
                  from bank_line l left join cash_movement m on m.id = l.movement_id
                 where l.id = ? and l.org_id = ? for update of l
                """, lineId, me.getOrgId());
        if (r.isEmpty()) throw new ResourceNotFoundException("BANK_LINE_NOT_FOUND", "Ligne bancaire introuvable");
        return r.get(0);
    }
}
