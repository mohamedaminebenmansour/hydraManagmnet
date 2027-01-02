package tn.hydra.timeline;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * T83: the records that have a « Historique » (docs/modules/platform/historique.md). Each one: the rights that open its page (one is enough),
 * its table, the tables of its lines, and the tables of the lines of those lines written « child < middle ».
 */
public enum RecordKind {

    PROJECT(Set.of("PROJECT_READ"), "project", "project_member", "project_role_assignee", "project_start_skip", "article_test_need", "quality_test", "item_need", "material_approval", "crew_week_check", "site_week_task", "site_meeting", "site_meeting_decision", "lin_line", "lin_seen",
            "lin_point < lin_line", "lin_measure < lin_line", "lin_special", "lin_special_need < lin_special", "pce_plan", "pce_piece < pce_plan"),
    TICKET(Set.of("TICKET_READ"), "ticket", "ticket_attachment", "ticket_spot", "plc_problem", "ticket_heard"),
    DOCUMENT(Set.of("DOCUMENT_READ"), "document", "document_revision"),
    ORDER(Set.of("PURCHASE_READ"), "purchase_order", "purchase_order_line"),
    RECEIPT(Set.of("STOCK_VIEW"), "bon_livraison", "bon_livraison_line", "bon_livraison_share < bon_livraison_line", "delivery_surplus < bon_livraison_line"),
    INVOICE(Set.of("INVOICE_READ"), "facture", "facture_line", "facture_tax"),
    OPERATION(Set.of("CASH_READ"), "cash_movement", "cash_movement_document", "payment_allocation", "payment_voucher", "cost_key", "payment_withholding", "withholding_settlement"),
    CERTIFICATE(Set.of("BANK_READ"), "withholding_certificate"),
    PARTY(Set.of("CASH_READ", "PURCHASE_WRITE", "INVOICE_WRITE"), "party", "party_rib"),
    BOX(Set.of("CASH_READ"), "cash_pot"),
    BATCH(Set.of("CASH_READ"), "cash_batch", "cash_batch_line", "cash_batch_document"),
    CONTRACT(Set.of("SUBCONTRACT_READ"), "sub_contract", "sub_contract_line", "sub_amendment", "sub_attachment", "sub_charge", "sub_contract_check", "sub_contract_text", "sub_contract_clause", "sub_supply_term", "sub_guarantee", "sub_wage_word", "sub_statement_answer", "sub_dispute",
            "sub_amendment_line < sub_amendment", "sub_attachment_line < sub_attachment"),
    MARKET(Set.of("MARKET_READ"), "mkt_market", "mkt_decompte", "mkt_receipt_place", "mkt_expected_date", "mkt_retention_back", "mkt_caution", "mkt_contract_card", "mkt_service_order", "mkt_claim", "mkt_decompte_line < mkt_decompte",
            "mkt_bill_step < mkt_decompte", "mkt_signed < mkt_decompte"),
    STOP(Set.of("STOP_DECLARE", "MARKET_READ"), "mkt_stop", "mkt_stop_file"),
    EXTRA(Set.of("EXTRA_WRITE", "MARKET_READ"), "extra_work", "extra_work_file"),
    SITE_TEST(Set.of("TEST_NOTE"), "site_test", "site_test_value", "site_test_file"),
    LETTER(Set.of("LETTER_READ"), "let_letter", "let_file"),
    DATED_PAPER(Set.of("LETTER_READ"), "dated_paper"),
    SITE_ENTRY(Set.of("FIELD_CREATE", "FIELD_CHECK", "PAPER_SEND"), "site_entry", "site_media"),
    SITE_REQUEST(Set.of("FIELD_CREATE", "FIELD_CHECK", "STOCK_MOVE", "PURCHASE_WRITE", "SITE_DAY_READ"), "site_request", "site_request_act"),
    SITE_MESSAGE(Set.of("FIELD_CREATE", "VOICE_LISTEN", "STOCK_MOVE", "PURCHASE_WRITE"), "site_message", "site_message_link"),
    SITE_DAY(Set.of("SITE_DAY_READ"), "site_day", "site_day_line", "site_day_condition", "site_day_worker", "fuel_exit", "fuel_paper"),
    MACHINE(Set.of("MACHINE_READ"), "site_resource", "machine_breakdown"),
    SITE_TEAM(Set.of("SITE_DAY_READ"), "site_team", "site_team_line"),
    ITEM(Set.of("STOCK_VIEW"), "stock_item", "item_alias", "item_old_code"),
    ITEM_FAMILY(Set.of("ORG_SETTINGS"), "item_family", "item_trait"),
    USER(Set.of("USER_CREATE", "USER_UPDATE"), "app_user", "user_role"),
    ROLE(Set.of("ROLE_MANAGE"), "role", "role_permission"),
    /** The company has one row per table and no id: its tables are read whole. */
    COMPANY(Set.of("ORG_SETTINGS"), "company_profile", "list_import", "notice_setting", "notice_reader", "payment_mode_def", "payment_voucher_setting", "tax_rate", "purchase_tax", "purchase_tax_value", "mkt_delay_setting", "mkt_stop_cause", "mkt_claim_setting", "mkt_interest_rate", "extra_work_setting", "site_test_setting", "site_test_rule", "site_test_measure", "second_step_setting", "let_setting", "let_model", "sub_model", "sub_model_version < sub_model", "sub_text_setting", "control_rule", "company_start_mark", "company_list_item", "number_format", "site_resource", "site_resource_rate", "site_condition", "folder_access_default", "voice_setting", "crew_setting", "place_setting");

    /** A table read through the lines of another one. */
    record Deep(String table, String middle) { }

    private final Set<String> permissions;
    private final String table;
    private final List<String> lines;
    private final List<Deep> deep;

    RecordKind(Set<String> permissions, String table, String... children) {
        this.permissions = permissions;
        this.table = table;
        this.lines = Arrays.stream(children).filter(c -> !c.contains("<")).toList();
        this.deep = Arrays.stream(children).filter(c -> c.contains("<")).map(c -> c.split(" < ")).map(c -> new Deep(c[0], c[1])).toList();
    }

    public Set<String> permissions() { return permissions; }
    public String table() { return table; }
    List<String> lines() { return lines; }
    List<Deep> deep() { return deep; }

    /** Every table of this record. */
    List<String> tables() {
        var all = new java.util.ArrayList<>(List.of(table));
        all.addAll(lines);
        deep.forEach(d -> all.add(d.table()));
        return all;
    }
}
