package tn.hydra.process.template;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.cash.MovementNature;
import tn.hydra.cash.PaymentMode;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * When a model applies: amount, nature, payment mode, third party. Checks and stores the conditions (T14).
 * A new condition starts here; {@code ApprovalRuleService} then decides which model wins.
 */
@Service
public class TemplateConditions {

    private static final String EMPTY_CONDITION_LIST_MSG =
            "Choisissez au moins une valeur ou désactivez cette condition";

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public TemplateConditions(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> validateConditions(UUID orgId, Map<String, Object> conditions) {
        if (conditions == null || conditions.isEmpty()) return new HashMap<>();
        Map<String, Object> normalized = new HashMap<>();
        BigDecimal amountMin = null, amountMax = null;
        for (Map.Entry<String, Object> e : conditions.entrySet()) {
            String key = e.getKey();
            switch (key) {
                case "amount_min" -> {
                    BigDecimal bd = toBd(e.getValue(), "INVALID_AMOUNT_MIN",
                            "Le montant minimum doit être un nombre");
                    if (bd.signum() < 0) throw new BadRequestException("INVALID_AMOUNT_MIN",
                            "Le montant minimum ne peut pas être négatif");
                    if (bd.signum() == 0) throw new BadRequestException("INVALID_AMOUNT_MIN",
                            "Le montant minimum doit être supérieur à 0");
                    if (bd.scale() > 3) throw new BadRequestException("INVALID_AMOUNT_MIN",
                            "Le montant minimum doit avoir au plus 3 décimales");
                    amountMin = bd;
                    normalized.put(key, bd);
                }
                case "amount_max" -> {
                    BigDecimal bd = toBd(e.getValue(), "INVALID_AMOUNT_MAX",
                            "Le montant maximum doit être un nombre");
                    if (bd.signum() < 0) throw new BadRequestException("INVALID_AMOUNT_MAX",
                            "Le montant maximum ne peut pas être négatif");
                    if (bd.signum() == 0) throw new BadRequestException("INVALID_AMOUNT_MAX",
                            "Le montant maximum doit être supérieur à 0");
                    if (bd.scale() > 3) throw new BadRequestException("INVALID_AMOUNT_MAX",
                            "Le montant maximum doit avoir au plus 3 décimales");
                    amountMax = bd;
                    normalized.put(key, bd);
                }
                case "natures" -> {
                    List<String> codes = toStringList(e.getValue(), "INVALID_NATURES", "Les natures doivent être une liste");
                    if (codes.isEmpty())
                        throw new BadRequestException("INVALID_NATURES", EMPTY_CONDITION_LIST_MSG);
                    for (String code : codes) {
                        if (natureCode(code) == null)
                            throw new BadRequestException("INVALID_NATURES", "Nature inconnue : " + code);
                    }
                    normalized.put(key, codes);
                }
                case "payment_modes" -> {
                    List<String> codes = toStringList(e.getValue(), "INVALID_PAYMENT_MODES", "Les modes de règlement doivent être une liste");
                    if (codes.isEmpty())
                        throw new BadRequestException("INVALID_PAYMENT_MODES", EMPTY_CONDITION_LIST_MSG);
                    for (String code : codes) {
                        if (paymentModeCode(code) == null)
                            throw new BadRequestException("INVALID_PAYMENT_MODES", "Mode de règlement inconnu : " + code);
                    }
                    normalized.put(key, codes);
                }
                case "project_ids" -> {
                    List<String> ids = toStringList(e.getValue(), "INVALID_PROJECT_IDS", "Les chantiers doivent être une liste");
                    for (String idStr : ids) {
                        UUID pid = toUuid(idStr);
                        Integer cnt = jdbc.queryForObject(
                                "select count(*) from project where id = ? and org_id = ?",
                                Integer.class, pid, orgId);
                        if (cnt == null || cnt == 0)
                            throw new BadRequestException("INVALID_PROJECT_IDS",
                                    "Chantier introuvable dans votre organisation : " + idStr);
                    }
                    normalized.put(key, ids);
                }
                default -> throw new BadRequestException("UNKNOWN_CONDITION_KEY",
                        "Clé de condition inconnue : " + key
                                + " (clés valides : amount_min, amount_max, project_ids, natures, payment_modes)");
            }
        }
        if (amountMin != null && amountMax != null && amountMin.compareTo(amountMax) > 0)
            throw new BadRequestException("INVALID_AMOUNT_RANGE",
                    "Le montant minimum ne peut pas dépasser le montant maximum");
        return normalized;
    }

    // ── Condition validation (point 2) ────────────────────────────

    public void validateSubjectType(String subjectType) {
        if (subjectType == null || subjectType.isBlank())
            throw new BadRequestException("REQUIRED_FIELDS", "Le type de règle est obligatoire");
        if (!"CASH_PAYMENT".equals(subjectType))
            throw new BusinessRuleException("RULE_SUBJECT_TYPE_UNAVAILABLE",
                    "Ce type de règle n'est pas encore disponible");
    }

    private static String natureCode(String code) {
        if (code == null || code.isBlank()) return null;
        try { return MovementNature.valueOf(code.trim().toUpperCase()).name(); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static String paymentModeCode(String code) {
        if (code == null || code.isBlank()) return null;
        try { return PaymentMode.valueOf(code.trim().toUpperCase()).name(); }
        catch (IllegalArgumentException e) { return null; }
    }

    private static BigDecimal toBd(Object value, String code, String errMsg) {
        if (value == null) throw new BadRequestException(code, errMsg);
        try {
            if (value instanceof BigDecimal bd) return bd;
            if (value instanceof Number n) return new BigDecimal(n.toString());
            if (value instanceof String s) return new BigDecimal(s.trim());
            throw new IllegalArgumentException();
        } catch (BadRequestException e) {
            throw e;
        } catch (Exception e) {
            throw new BadRequestException(code, errMsg);
        }
    }

    private static List<String> toStringList(Object value, String code, String errMsg) {
        if (value == null) throw new BadRequestException(code, errMsg);
        List<String> out = new ArrayList<>();
        if (value instanceof List<?> col) {
            for (Object o : col) out.add(o == null ? null : o.toString());
        } else {
            out.add(value.toString());
        }
        return out;
    }

    private static UUID toUuid(String s) {
        try { return UUID.fromString(s.trim()); }
        catch (Exception e) {
            throw new BadRequestException("INVALID_PROJECT_IDS", "Identifiant de chantier invalide : " + s);
        }
    }

    public static BigDecimal toBdQuiet(Object value) {
        try { return toBd(value, "INVALID_CONDITION", "x"); } catch (Exception e) { return null; }
    }

    public static List<String> toStringListQuiet(Object value) {
        try { return toStringList(value, "INVALID_CONDITION", "x"); } catch (Exception e) { return List.of(); }
    }

    public String conditionsToJson(Map<String, Object> conditions) {
        if (conditions == null || conditions.isEmpty()) return "{}";
        try {
            return objectMapper.writeValueAsString(conditions);
        } catch (Exception e) {
            return "{}";
        }
    }

    // ── conditions JSON <-> Map ───────────────────────────────────

    public Map<String, Object> parseConditionsJson(String json) {
        if (json == null || json.isBlank() || "{}".equals(json.trim())) return new HashMap<>();
        try {
            return objectMapper.readValue(json,
                    new tools.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            return new HashMap<>();
        }
    }
}
