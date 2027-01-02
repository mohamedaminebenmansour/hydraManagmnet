package tn.hydra.timeline;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.ticket.TicketType;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** T83: the name of another record, instead of its id. Always inside one company (a role or a rights list of HYDRA has none). Every {@code ref:} of words.txt is here (HistoryWordsTest). */
@Component
public class RecordNames {

    static final String GONE = "(supprimé)";

    /** What names each table. {@code t} is the table; every one has an org_id. */
    private static final Map<String, String> NAME = Map.ofEntries(
            Map.entry("project", "t.name"),
            Map.entry("party", "t.name"),
            Map.entry("app_user", "t.full_name"), Map.entry("sub_person", "t.name"),
            Map.entry("stock_item", "t.name"),
            Map.entry("item_family", "t.name"),
            Map.entry("stock_location", "t.name"),
            Map.entry("cash_pot", "t.name"),
            Map.entry("ticket", "t.title"),
            Map.entry("ouvrage", "t.name"),
            Map.entry("role", "t.label"),
            Map.entry("purchase_order", "coalesce(t.number, t.reference, 'BC sans numéro')"),
            Map.entry("bon_livraison", "coalesce(t.reference, 'Réception sans numéro')"),
            Map.entry("purchase_tax", "t.name"),
            Map.entry("company_list_item", "t.label"),
            Map.entry("project_article", "coalesce((select l.designation from bordereau_line l where l.article_id = t.id order by l.created_at desc limit 1), 'Article')"),
            Map.entry("withholding_certificate", "'Attestation n° ' || t.number"),
            Map.entry("facture", "coalesce(t.reference, 'Facture sans numéro')"),
            Map.entry("cash_movement", "coalesce(t.number, t.label, 'Opération sans numéro')"),
            Map.entry("mkt_decompte", "'n°' || t.number"),
            Map.entry("mkt_stop_cause", "t.label"),
            Map.entry("dated_paper", "t.who"),
            Map.entry("let_letter", "coalesce(t.number, t.subject)"),
            Map.entry("let_model", "t.label"),
            Map.entry("sub_model", "t.label"),
            Map.entry("mkt_service_order", "'OS ' || coalesce('n°' || t.number || ' ', '') || 'du ' || to_char(t.dated_on, 'DD/MM/YYYY')"),
            Map.entry("mkt_claim", "case t.kind when 'ADVANCE' then 'Avance' when 'PRICE_UPDATE' then 'Actualisation des prix' when 'LATE_INTEREST' then 'Intérêts de retard' when 'EXTRA_WORK' then 'Travaux en plus' else 'Indemnité d''arrêt' end"),
            Map.entry("extra_work", "t.what"),
            Map.entry("site_test_measure", "t.label"),
            Map.entry("quality_test", "'PV du ' || to_char(t.tested_on, 'DD/MM/YYYY')"),
            Map.entry("mkt_stop", "'Arrêt du ' || to_char(t.started_on, 'DD/MM/YYYY')"),
            Map.entry("payment_voucher", "coalesce(t.own_number, t.number)"),
            Map.entry("party_rib", "concat_ws(' ', '•••• ' || right(t.rib, 4), t.bank_name)"),
            Map.entry("sub_amendment", "'Avenant n° ' || t.number"),
            Map.entry("sub_contract", "(select p.name from party p where p.id = t.party_id)"),
            Map.entry("site_resource", "t.name"),
            Map.entry("site_request", "t.what"),
            Map.entry("site_message", "hydra_speaker((select coalesce(u.full_name, u.email) from app_user u where u.id = t.sender_id), (select p.name from party p where p.id = t.party_id), t.sender_name)"),
            Map.entry("stock_move", "'Sortie du ' || to_char(t.move_date, 'DD/MM/YYYY')"),
            Map.entry("site_team", "t.name"),
            Map.entry("lin_line", "t.name"),
            Map.entry("lin_special", "t.kind"),
            Map.entry("pce_piece", "t.label"),
            Map.entry("site_worker", "coalesce((select n.name from site_worker_name n where n.worker_id = t.id), 'Nom effacé')"),
            Map.entry("site_condition", "t.label"),
            Map.entry("sub_attachment", "'n° ' || t.number"),
            Map.entry("sub_contract_line", "concat_ws(' ', t.code, t.designation)"),
            Map.entry("bordereau_line", "concat_ws(' ', t.article_no, t.designation)"));

    private final JdbcTemplate jdbc;

    RecordNames(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static boolean knows(String table) {
        return NAME.containsKey(table) || List.of("doc_folder", "role_code", "ticket_category").contains(table);
    }

    /** T201: the names of all the records of a table, by id: a whole list is written at once. */
    public Map<String, String> all(UUID org, String table) {
        String sql = table.equals("doc_folder") ? "select f.id::text, f.name from doc_folder f join project p on p.id = f.project_id where p.org_id = ?"
                : "select t.id::text, " + NAME.get(table) + " from " + table + " t where t.org_id = ? or t.org_id is null";
        Map<String, String> names = new HashMap<>();
        jdbc.query(sql, r -> { names.put(r.getString(1), r.getString(2)); }, org);
        return names;
    }

    String name(UUID org, String table, String id) {
        return switch (table) {
            case "ticket_category" -> Arrays.stream(TicketType.values()).map(t -> t.categoryLabel(id)).filter(Objects::nonNull).findFirst().orElseGet(() -> tn.hydra.guard.CompanyLists.firstWord(id));
            case "role_code" -> first("select label from role where code = ? and (org_id = ? or org_id is null) limit 1", id, org);
            case "doc_folder" -> first("select f.name from doc_folder f join project p on p.id = f.project_id where f.id = ?::uuid and p.org_id = ?", id, org);
            default -> first("select " + NAME.get(table) + " from " + table + " t where t.id = ?::uuid and (t.org_id = ? or t.org_id is null)", id, org);
        };
    }

    /** The value of one column of a live row, to name a line that was only changed. The id comes from the history of this company. */
    String live(String table, String column, String rowId) {
        List<String> found = jdbc.queryForList("select " + column + "::text from " + table + " where id::text = ?", String.class, rowId);
        return found.isEmpty() ? null : found.get(0);
    }

    private String first(String sql, Object... args) {
        List<String> found = jdbc.queryForList(sql, String.class, args);
        return found.isEmpty() ? GONE : found.get(0);
    }
}
