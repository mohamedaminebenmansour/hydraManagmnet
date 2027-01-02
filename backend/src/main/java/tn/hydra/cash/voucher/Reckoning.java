package tn.hydra.cash.voucher;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * T431 (FF15) « Comment ce montant est calculé »: the account of a subcontractor on the day of the request, kept on the bon. It is never calculated again: his account moves, the paper must say what was known then.
 * sign: 1 or -1 in the calculation, 0 for a total.
 */
public final class Reckoning {

    public record Row(String code, BigDecimal amount, int sign) {}

    /** label: as it is read on the bon, in « Le dossier » and on the page of the payment. */
    public record Said(String label, BigDecimal amount, int sign) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Map<String, String> WORDS = Map.ofEntries(Map.entry("WORKS", "Travaux sur ses attachements"), Map.entry("VAT", "TVA"), Map.entry("WORKS_TTC", "Travaux avec TVA"), Map.entry("RETENTION", "Retenue de garantie"),
            Map.entry("SUPPLIED", "Fourni ou prêté par nous"), Map.entry("PAID_FOR_HIM", "Payé à sa place"), Map.entry("LATE", "Retard"), Map.entry("DUE", "Ce qui lui est dû"), Map.entry("PAID", "Déjà payé"),
            Map.entry("IN_PROGRESS", "Déjà en validation"), Map.entry("ADVANCE_OPEN", "Avance pas encore reprise"), Map.entry("LEFT", "Reste dû avant ce paiement"), Map.entry("THIS", "Ce paiement règle"), Map.entry("WITHHELD", "Retenue à la source, versée à l'État"),
            Map.entry("NET", "Il reçoit"));

    private Reckoning() {}

    public static String json(List<Row> rows) { return JSON.writeValueAsString(rows); }

    static List<Said> read(String json) {
        if (json == null) return List.of();
        return JSON.readValue(json, new TypeReference<List<Row>>() {}).stream().map(r -> new Said(WORDS.getOrDefault(r.code(), r.code()), r.amount(), r.sign())).toList();
    }
}
