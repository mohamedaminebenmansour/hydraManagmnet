package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.1 (R5, A3, D139, docs/modules/tresorerie.md T3): « Contre-passer ». A posted movement is never edited: the
 * correction is the mirror movement (same amount, pockets swapped, IN ↔ OUT), dated today, posted at once and
 * linked by {@code reverses_id}. The original stays visible. A movement is reversed once; a reversal is not
 * reversed again (write the right movement instead).
 */
@Service
public class CorrectionService {

    public record ReverseRequest(String reason) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashService cash;
    private final LedgerRules rules;
    private final PartnerTransfers partners;

    public CorrectionService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                             CashService cash, LedgerRules rules, PartnerTransfers partners) {
        this.partners = partners;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.cash = cash;
        this.rules = rules;
    }

    @Transactional
    public MovementResponse reverse(Authentication auth, UUID movementId, ReverseRequest req) {
        AppUser me = users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        String reason = req == null || req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty()) {
            throw new BadRequestException("REASON_REQUIRED", "Le motif de la contre-passation est obligatoire.");
        }
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, movement_type, amount, received_amount, from_pot_id, to_pot_id, project_id, party_id,
                       money_kind, nature, status, number, reverses_id
                  from cash_movement where id = ? and org_id = ? for update
                """, movementId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Mouvement introuvable");
        Map<String, Object> o = rows.get(0);
        if (!"POSTED".equals(o.get("status"))) {
            throw new BusinessRuleException("MOVEMENT_NOT_POSTED",
                    "Seul un mouvement validé peut être contre-passé.");
        }
        if (o.get("reverses_id") != null) {
            throw new BusinessRuleException("IS_REVERSAL",
                    "Ce mouvement est déjà une contre-passation : saisissez plutôt le bon mouvement.");
        }
        Integer done = jdbc.queryForObject("select count(*) from cash_movement where reverses_id = ?",
                Integer.class, movementId);
        if (done != null && done > 0) {
            throw new BusinessRuleException("ALREADY_REVERSED", "Ce mouvement a déjà été contre-passé.");
        }

        String type = (String) o.get("movement_type");
        String mirrorType = switch (type) {
            case "IN" -> "OUT";
            case "OUT" -> "IN";
            default -> "TRANSFER";
        };
        UUID from = (UUID) o.get("to_pot_id");
        UUID to = (UUID) o.get("from_pot_id");
        // A transfer received in part gives back what arrived; the gap stays « écart de transit ».
        BigDecimal amount = o.get("received_amount") != null
                ? (BigDecimal) o.get("received_amount") : (BigDecimal) o.get("amount");
        if (amount.signum() == 0) {
            throw new BusinessRuleException("NOTHING_TO_REVERSE", "Rien n'est arrivé : il n'y a rien à contre-passer.");
        }
        if ("TRANSFER".equals(mirrorType)) partners.check(me, to, amount);
        rules.checkCorrection(me, amount);
        if (from != null) cash.requireSufficientBalance(from, me.getOrgId(), amount, true);

        LocalDate today = LocalDate.now();
        String number = rules.nextNumber(me.getOrgId(), today);
        String originalNumber = (String) o.get("number");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_movement
                  (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id,
                   project_id, party_id, label, note, nature, money_kind, reverses_id, number,
                   status, created_by, created_at, posted_by, posted_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'POSTED', ?, now(), ?, now())
                """, id, me.getOrgId(), mirrorType, amount, Date.valueOf(today), from, to,
                o.get("project_id"), o.get("party_id"),
                "Contre-passation de " + (originalNumber == null ? "mouvement" : originalNumber), reason,
                o.get("nature"), o.get("money_kind"), movementId, number, me.getId(), me.getId());
        audit.log("CASH_MOVEMENT_REVERSED", "cash_movement", movementId,
                "{\"reversalId\":\"" + id + "\",\"number\":\"" + number + "\",\"amount\":" + amount
                        + ",\"reason\":\"" + reason.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}");
        return cash.getMovement(auth, id);
    }
}
