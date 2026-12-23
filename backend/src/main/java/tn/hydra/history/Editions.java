package tn.hydra.history;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tn.hydra.common.BusinessRuleException;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * T79 (docs/core/CHANGED-BY-OTHER.md): « someone else changed this ». The state a person read has a name, its edition: the last change the database history
 * (change_log) holds for the record. It leaves with the record and comes back with the save; another one now is refused, and the refusal says who, when and what.
 * Access is checked by the call that reads or saves.
 */
@Service
public class Editions {

    /** On the answer that carries the record, and on the request that changes it. */
    public static final String HEADER = "X-Hydra-Edition";

    /** ignored: columns that no form of the record shows. Their change is nobody's surprise. */
    public enum Kind {
        ORDER("purchase_order", "purchase_order_line", "cette commande"),
        INVOICE("facture", "facture_line", "cette facture"),
        PARTY("party", null, "cette fiche", "name_key"),
        SITE("project", null, "ce chantier"),
        USER("app_user", "user_role", "ce compte", "password_hash", "password_changed_at", "must_change_password", "absent_until");

        private final String table;
        private final String child;
        private final String words;
        private final String[] ignored;

        Kind(String table, String child, String words, String... ignored) {
            this.table = table;
            this.child = child;
            this.words = words;
            this.ignored = ignored;
        }
    }

    private static final Map<String, String> FIELDS = Map.ofEntries(
            Map.entry("name", "nom"), Map.entry("full_name", "nom"), Map.entry("phone", "téléphone"), Map.entry("job_title", "fonction"), Map.entry("is_active", "accès"),
            Map.entry("role_id", "rôles"), Map.entry("type", "type"), Map.entry("active", "active ou non"), Map.entry("tax_id", "matricule fiscal"), Map.entry("address", "adresse"),
            Map.entry("city", "ville"), Map.entry("rne", "numéro RNE"), Map.entry("is_supplier", "rôle"), Map.entry("is_sub", "rôle"), Map.entry("sells", "ce qu'il vend"), Map.entry("contact_name", "contact"),
            Map.entry("email", "e-mail"), Map.entry("payment_days", "délai de paiement"), Map.entry("payment_end_of_month", "délai de paiement"), Map.entry("usual_tva", "TVA habituelle"),
            Map.entry("blocked_reason", "blocage"), Map.entry("merged_into", "fusion"), Map.entry("code", "code"), Map.entry("status", "état"),
            Map.entry("client_name", "client"), Map.entry("location", "lieu"), Map.entry("governorate", "gouvernorat"), Map.entry("start_date", "début"), Map.entry("end_date", "fin"),
            Map.entry("project_type", "type"), Map.entry("description", "description"), Map.entry("contract_value", "montant du marché"), Map.entry("supplier_party_id", "fournisseur"),
            Map.entry("project_id", "chantier"), Map.entry("reference", "référence"), Map.entry("ordered_at", "date"), Map.entry("expected_at", "livraison prévue"),
            Map.entry("notes", "notes"), Map.entry("document_id", "document"), Map.entry("item_id", "article"), Map.entry("qty_ordered", "quantité"), Map.entry("qty", "quantité"),
            Map.entry("uom", "unité"), Map.entry("unit_price", "prix"), Map.entry("invoice_date", "date"), Map.entry("due_date", "échéance"), Map.entry("amount_ht", "montant HT"),
            Map.entry("amount_tva", "TVA"), Map.entry("amount_ttc", "montant TTC"), Map.entry("withheld_amount", "retenue"));

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** The changes that count, of the record and of its lines. Parameters: table, id, child, id, ignored. */
    private static final String CHANGES = """
             from change_log l
            where ((l.table_name = ? and l.row_id = ?) or (l.table_name = ? and l.parent_id = ?))
              and (l.op <> 'UPDATE' or exists (select 1 from jsonb_object_keys(l.after) k where k <> all (?)))
            """;

    private final JdbcTemplate jdbc;

    public Editions(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Read the record and say which edition it is. The edition is taken first: a change between the two is refused later, never missed. */
    public <T> T read(Kind kind, UUID id, Supplier<T> record) {
        String edition = now(kind, id);
        T out = record.get();
        say(edition);
        return out;
    }

    /** Save only over the edition the person read. Without the header (a caller that shows no form) nothing is compared. */
    @Transactional
    public <T> T save(Kind kind, UUID id, Supplier<T> change) {
        // « no key »: rows that point to this one can still be written meanwhile, by the audit for example.
        jdbc.queryForList("select id from " + kind.table + " where id = ? for no key update", id);
        String seen = seen();
        if (seen != null && !seen.equals(now(kind, id))) refuse(kind, id, seen);
        T out = change.get();
        say(now(kind, id));
        return out;
    }

    /** Last change and number of changes: two people may write at once, and the lower number may arrive after the higher one. */
    private String now(Kind kind, UUID id) {
        return jdbc.queryForObject("select coalesce(max(l.id), 0) || '-' || count(*)" + CHANGES, String.class, parameters(kind, id));
    }

    private void refuse(Kind kind, UUID id, String seen) {
        long last = number(seen);
        List<Map<String, Object>> changes = jdbc.queryForList("select l.id, l.table_name, l.occurred_at, l.op, l.user_id = hydra_current_user() as mine, "
                + "(select u.full_name from app_user u where u.id = l.user_id) as name, array_to_string(array(select jsonb_object_keys(coalesce(l.after, l.before))), ',') as keys"
                + CHANGES + " order by l.id desc limit 50", parameters(kind, id));
        List<Map<String, Object>> since = changes.stream().filter(c -> ((Number) c.get("id")).longValue() > last).toList();
        Map<String, Object> latest = since.isEmpty() ? changes.isEmpty() ? null : changes.getFirst() : since.getFirst();
        throw new BusinessRuleException("RECORD_CHANGED", latest == null ? "Une autre personne vient de changer " + kind.words + ". Votre saisie n'est pas enregistrée."
                : sentence(kind, latest, since));
    }

    private static String sentence(Kind kind, Map<String, Object> latest, List<Map<String, Object>> since) {
        boolean mine = Boolean.TRUE.equals(latest.get("mine"));
        String who = mine ? "Vous avez changé " : Objects.requireNonNullElse(latest.get("name"), "Une autre personne") + " a changé ";
        List<String> what = since.stream().filter(c -> "UPDATE".equals(c.get("op")) || !kind.table.equals(c.get("table_name"))).flatMap(c -> words(kind, c)).distinct().limit(5).toList();
        return who + kind.words + (mine ? " dans une autre fenêtre " : " ") + when(((Timestamp) latest.get("occurred_at")).toInstant().atZone(TUNIS))
                + (what.isEmpty() ? "" : " (" + String.join(", ", what) + ")") + ". Votre saisie n'est pas enregistrée.";
    }

    /** A line added or removed is « lignes », not the list of its columns. */
    private static java.util.stream.Stream<String> words(Kind kind, Map<String, Object> change) {
        if (!"UPDATE".equals(change.get("op"))) return java.util.stream.Stream.of(kind == Kind.USER ? "rôles" : "lignes");
        return java.util.Arrays.stream(String.valueOf(change.get("keys")).split(",")).map(FIELDS::get).filter(Objects::nonNull);
    }

    private static String when(ZonedDateTime at) {
        String hour = at.format(DateTimeFormatter.ofPattern("HH:mm"));
        return at.toLocalDate().equals(LocalDate.now(TUNIS)) ? "aujourd'hui à " + hour : "le " + at.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + " à " + hour;
    }

    private static Object[] parameters(Kind kind, UUID id) {
        return new Object[]{kind.table, id.toString(), kind.child, id.toString(), kind.ignored};
    }

    private static long number(String edition) {
        try {
            return Long.parseLong(edition.substring(0, Math.max(edition.indexOf('-'), 0)));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String seen() {
        String s = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a ? a.getRequest().getHeader(HEADER) : null;
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static void say(String edition) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a && a.getResponse() != null) a.getResponse().setHeader(HEADER, edition);
    }
}
