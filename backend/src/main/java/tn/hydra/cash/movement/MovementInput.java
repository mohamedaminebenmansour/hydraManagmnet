package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.cash.MoneyKind;
import tn.hydra.cash.MovementNature;
import tn.hydra.cash.PaymentMode;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.normalizeType;

/**
 * What a movement must respect before it is saved: type, amount, date, accounts, linked documents (T14).
 * A new rule on what a person types goes here.
 */
@Service
public class MovementInput {

    private final JdbcTemplate jdbc;

    public MovementInput(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** V1.1 (R2): the stored type of money; 400 MONEY_KIND_INVALID for an unknown code. */
    public String validateMoneyKind(String movementType, String code) {
        MoneyKind requested;
        try {
            requested = MoneyKind.from(code);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("MONEY_KIND_INVALID", "Type d'argent inconnu : " + code);
        }
        return MoneyKind.forMovement(normalizeType(movementType), requested).name();
    }

    public void validateMovementInput(String type, BigDecimal amount, LocalDate date,
                                        UUID fromPotId, UUID toPotId) {
        String t = normalizeType(type);
        if (amount == null || amount.signum() <= 0) {
            throw new BadRequestException("INVALID_AMOUNT",
                    "Le montant doit être positif");
        }
        if (date == null) {
            throw new BadRequestException("DATE_REQUIRED",
                    "La date du mouvement est obligatoire");
        }
        switch (t) {
            case "IN" -> {
                if (toPotId == null || fromPotId != null) {
                    throw new BadRequestException("INVALID_POTS_FOR_IN",
                            "IN: to_pot_id requis, from_pot_id doit être null");
                }
            }
            case "OUT" -> {
                if (fromPotId == null || toPotId != null) {
                    throw new BadRequestException("INVALID_POTS_FOR_OUT",
                            "OUT: from_pot_id requis, to_pot_id doit être null");
                }
            }
            case "TRANSFER" -> {
                if (fromPotId == null || toPotId == null) {
                    throw new BadRequestException("INVALID_POTS_FOR_TRANSFER",
                            "TRANSFER: from_pot_id et to_pot_id requis");
                }
                if (fromPotId.equals(toPotId)) {
                    throw new BadRequestException("SAME_POT_TRANSFER",
                            "TRANSFER: la caisse source et destination doivent être différentes");
                }
            }
            default -> throw new BadRequestException("INVALID_MOVEMENT_TYPE",
                    "Type invalide: " + type + " (IN/OUT/TRANSFER)");
        }
    }

    /**
     * Claimed vs assessed rules (TASK 1):
     *   - assessed, when present, must be strictly positive;
     *   - claimed, when present, must be strictly positive;
     *   - claimed present AND assessed != claimed  →  variance_reason REQUIRED.
     *     (Mirrors DB constraint chk_cm_variance_reason — service gives the
     *     friendly French 400, the DB is the safety net.)
     */
    public void validateClaimedAssessed(BigDecimal claimed, BigDecimal assessed, String varianceReason) {
        if (assessed != null && assessed.signum() <= 0) {
            throw new BadRequestException("INVALID_ASSESSED_AMOUNT",
                    "Le montant évalué doit être positif");
        }
        if (claimed != null && claimed.signum() <= 0) {
            throw new BadRequestException("INVALID_CLAIMED_AMOUNT",
                    "Le montant réclamé doit être positif");
        }
        if (claimed != null && assessed != null && claimed.compareTo(assessed) != 0
                && (varianceReason == null || varianceReason.isBlank())) {
            throw new BadRequestException("VARIANCE_REASON_REQUIRED",
                    "Un motif d'écart est obligatoire quand le montant évalué " +
                    "diffère du montant réclamé");
        }
    }

    /**
     * V26 — validate payment_mode against the Tunisia v1 whitelist.
     * Returns the normalized uppercase code, or {@code null} for blank input
     * (so the DB column stays NULL — legacy-safe). Throws a French 400 for
     * unknown codes; the DB CHECK (chk_cm_payment_mode) is the safety net.
     */
    public String validatePaymentMode(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return PaymentMode.from(raw).name();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("INVALID_PAYMENT_MODE",
                    "Mode de règlement invalide: " + raw +
                    " — valeurs acceptées : ESPECE, CHEQUE, VIREMENT, VERSEMENT, MANDAT, AUTRE");
        }
    }

    /**
     * V26 — validate nature against the Tunisia v1 whitelist.
     * Same contract as {@link #validatePaymentMode}: null for blank, French 400
     * for unknown. DB CHECK (chk_cm_nature) is the safety net.
     */
    public String validateNature(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return MovementNature.from(raw).name();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("INVALID_NATURE",
                    "Nature invalide: " + raw +
                    " — valeurs acceptées : ALIM_CAISSE, SOUS_TRAITANCE, MATERIEL, TRANSPORT, " +
                    "MAIN_OEUVRE, LOCATION, LABO, CARBURANT, DIVERS");
        }
    }

    public void validatePotInOrg(UUID potId, UUID orgId) {
        if (potId == null) return;
        Integer cnt = jdbc.queryForObject(
                "select count(*) from cash_pot where id = ? and org_id = ?",
                Integer.class, potId, orgId);
        if (cnt == null || cnt == 0) {
            throw new BadRequestException("POT_NOT_IN_ORG",
                    "La caisse spécifiée n'appartient pas à votre organisation");
        }
    }

    public UUID lookupProjectFromPot(UUID potId, UUID orgId) {
        if (potId == null) return null;
        List<UUID> rows = jdbc.queryForList(
                "select project_id from cash_pot where id = ? and org_id = ? and project_id is not null",
                UUID.class, potId, orgId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Part 4.1 — Validate commercial link belongs to org + project matches. */
    public UUID validateCommercialLink(UUID linkId, UUID orgId, UUID movementProjectId,
                                          String tableName, String errorCode) {
        Map<String, Object> row = jdbc.queryForMap(
                "select project_id from " + tableName + " where id = ? and org_id = ?",
                linkId, orgId);
        UUID linkProjectId = (UUID) row.get("project_id");
        if (movementProjectId != null && linkProjectId != null
                && !movementProjectId.equals(linkProjectId)) {
            throw new BusinessRuleException(errorCode,
                    "Le " + tableName + " n'appartient pas au même projet que le paiement");
        }
        return linkProjectId;
    }
}
