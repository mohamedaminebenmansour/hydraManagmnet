package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TrenchCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T434 (docs/modules/subcontract/preuve-de-ligne.md): behind each line of his account, its paper, who and when; or the words that say there is none. Invented data only. */
class LineEvidenceTest extends TrenchCompany {

    private UUID firm;

    @BeforeEach
    void who() { firm = id("select party_id from sub_contract where id = ?", contract); }

    private String all(String session) { return ok(get(session, "/api/subcontracts/" + contract + "/evidence")); }

    private static <T> T of(String all, String key, String field) {
        List<T> found = JsonPath.read(all, "$[?(@.key == '" + key + "')]." + field);
        return found.isEmpty() ? null : found.getFirst();
    }

    @org.springframework.beans.factory.annotation.Autowired private tn.hydra.document.service.FileStorage storage;

    private UUID paper(String name, String mime) {
        UUID folder = id("insert into doc_folder (project_id, name) values (?, ?) returning id", site, "Essai " + name);
        UUID doc = id("insert into document (org_id, folder_id, title, doc_type, current_rev, status, created_by) values (?, ?, ?, 'AUTRE', 'A', 'APPROVED', ?) returning id", org, folder, name, gerantId);
        jdbc.update("insert into document_revision (document_id, rev_label, file_name, storage_key, mime_type, size_bytes, checksum_sha256, created_by) values (?, 'A', ?, ?, ?, 1, ?, ?)", doc, name, "t/" + doc, mime, "0".repeat(64), gerantId);
        return doc;
    }

    private void validated() {
        dug(500, 600);
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
    }

    private UUID paid(String amount, UUID to, UUID forWhom, String nature) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, party_id, for_party_id, project_id, status, label, nature, payment_mode, payment_ref, created_by)
                values (?, 'OUT', ?::numeric, 'TND', current_date, ?, ?, ?, ?, 'POSTED', 'Mot du bureau', ?, 'VIREMENT', 'V-77', ?) returning id
                """, org, amount, bank, to, forWhom, site, nature, gerantId);
    }

    /** PL1, PL2: the work opens the attachement and the photo of the site, with who sent it and who accepted it. */
    @Test
    void work_opensThePhotoOfTheSite() {
        assertThat(LineEvidenceTest.<Integer>of(all(gerant), "WORK:" + hisDig, "papers")).as("nothing validated yet").isZero();
        assertThat(LineEvidenceTest.<String>of(all(gerant), "WORK:" + hisDig, "missing")).contains("rien n'est encore validé");
        validated();
        String none = all(gerant), key = "WORK:" + hisDig;
        assertThat(JsonPath.<List<String>>read(none, "$[?(@.key == '" + key + "')].items[*].what")).hasSize(2).first().asString().isEqualTo("Attachement n° 1 : 96 m3");
        assertThat(LineEvidenceTest.<String>of(none, key, "missing")).contains("photo");
        UUID photo = paper("trou.png", "image/png"), entry = id("select id from site_entry where org_id = ? and kind = 'WORK'", org);
        jdbc.update("insert into site_media (id, org_id, entry_id, kind, document_id, imported, sha256) values (gen_random_uuid(), ?, ?, 'PHOTO', ?, false, repeat('0', 64))", org, entry, photo);
        String all = all(gerant);
        assertThat(LineEvidenceTest.<String>of(all, key, "missing")).isNull();
        assertThat(JsonPath.<List<Boolean>>read(all, "$[?(@.key == '" + key + "')].items[1].files[0].image")).containsExactly(true);
        assertThat(JsonPath.<List<String>>read(all, "$[?(@.key == '" + key + "')].items[1].note")).singleElement().asString().startsWith("accepté par ");
        assertThat(JsonPath.<List<String>>read(all, "$[?(@.key == '" + key + "')].items[1].who")).singleElement().asString().isNotBlank();
    }

    /** PL3: a payment without a paper says so; with its invoice, the line opens it. */
    @Test
    void payment_opensItsPaper_orSaysThereIsNone() {
        UUID bare = paid("50", firm, null, "SOUS_TRAITANCE"), with = paid("60", firm, null, "SOUS_TRAITANCE"), receipt = paper("recu.pdf", "application/pdf");
        jdbc.update("update cash_movement set document_id = ? where id = ?", receipt, with);
        String all = all(gerant);
        assertThat(LineEvidenceTest.<Integer>of(all, "PAYMENT:" + bare, "papers")).isZero();
        assertThat(LineEvidenceTest.<String>of(all, "PAYMENT:" + bare, "missing")).isEqualTo("ni bon signé, ni facture, ni reçu");
        assertThat(LineEvidenceTest.<String>of(all, "PAYMENT:" + with, "missing")).isNull();
        assertThat(JsonPath.<List<String>>read(all, "$[?(@.key == 'PAYMENT:" + with + "')].items[0].files[0].url")).containsExactly("/api/subcontracts/" + contract + "/evidence/" + receipt);
        assertThat(LineEvidenceTest.<String>of(all, "TAX", "missing")).isEqualTo("sa facture n'est pas arrivée");
        assertThat(LineEvidenceTest.<String>of(all, "GUARANTEE", "missing")).isEqualTo("le contrat signé n'est pas scanné");
        jdbc.update("insert into payment_voucher (org_id, movement_id, number, mode_label, proof, document_id, created_by) values (?, ?, 'BP-2027-0001', 'Chèque', 'SIGNED', ?, ?)", org, bare, paper("bon.pdf", "application/pdf"), gerantId);
        assertThat(LineEvidenceTest.<String>of(all(gerant), "PAYMENT:" + bare, "missing")).as("the page that HYDRA drew proves nothing was received").isEqualTo("le bon signé par lui");
    }

    /** What was paid in his place opens the paper of that payment. */
    @Test
    void deduction_opensThePaperOfThePaymentMadeForHim() {
        UUID payment = paid("200", party("SUPPLIER", "FOURNISSEUR-Z"), firm, "LOCATION"), bill = paper("pompe.jpg", "image/jpeg");
        jdbc.update("insert into cash_movement_document (movement_id, document_id) values (?, ?)", payment, bill);
        String link = text(ok(post(gerant, "/api/subcontracts/" + contract + "/charges", "{\"source\":\"PAYMENT\",\"refId\":\"" + payment + "\"}")), "$.id");
        assertThat(LineEvidenceTest.<Integer>of(all(gerant), "CHARGE:" + link, "papers")).isEqualTo(1);
    }

    /** PL4, PL5: no right, no paper and the line says why; a file of another story, another site and another company open nothing. */
    @Test
    void onlyWhoReadsTheMoney_opensItsPapers() {
        UUID payment = paid("50", firm, null, "SOUS_TRAITANCE"), receipt = paper("recu.pdf", "application/pdf"), alone = paper("autre.pdf", "application/pdf");
        jdbc.update("update cash_movement set document_id = ? where id = ?", receipt, payment);
        String surveyor = member("METREUR", site), seen = all(surveyor), url = "/api/subcontracts/" + contract + "/evidence/";
        assertThat(seen).doesNotContain(receipt.toString());
        assertThat(get(surveyor, url + receipt).statusCode()).isEqualTo(404);
        assertThat(get(gerant, url + alone).statusCode()).as("a paper of another story").isEqualTo(404);
        assertThat(get(member("CHEF_CHANTIER", site), "/api/subcontracts/" + contract + "/evidence").statusCode()).isEqualTo(403);
        assertThat(get(stranger(), "/api/subcontracts/" + contract + "/evidence").statusCode()).isEqualTo(404);
    }

    /** T445: « Achats » closed for the company takes the right from everybody; the tax line still opens his invoice for whom the role reads invoices, and for nobody else. */
    @Test
    void purchasesClosed_theTaxLineStillOpensHisInvoice() {
        UUID bill = paper("facture.pdf", "application/pdf");
        storage.save("t/" + bill, new byte[]{1}, "application/pdf");
        id("insert into facture (org_id, project_id, supplier_party_id, sub_contract_id, reference, invoice_date, document_id, created_by) values (?, ?, ?, ?, 'F-9', current_date, ?, ?) returning id", org, site, firm, contract, bill, gerantId);
        String surveyor = member("METREUR", site);
        ok(put(gerant, "/api/modules/PURCHASE", "{\"enabled\":false}"));
        String seen = all(gerant);
        assertThat(JsonPath.<List<String>>read(seen, "$[?(@.key == 'TAX')].items[0].files[0].url")).containsExactly("/api/subcontracts/" + contract + "/evidence/" + bill);
        assertThat(get(gerant, "/api/subcontracts/" + contract + "/evidence/" + bill).statusCode()).isEqualTo(200);
        assertThat(LineEvidenceTest.<String>of(all(surveyor), "TAX", "missing")).isEqualTo("les factures : vous n'avez pas ce droit");
    }

    /** DO13 (docs/modules/cash/dossier.md): from the delivery note to who took the same pipe; taken back, it is not said any more. */
    @Test
    void aDelivery_goesOnToWhoTookThePipe() {
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TU-1', 'Tube DN 200', 'ML', ?) returning id", org, gerantId);
        UUID store = id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt', 'SITE', ?) returning id", org, site, gerantId);
        UUID note = id("insert into bon_livraison (org_id, project_id, supplier_party_id, location_id, reference, delivered_on, received_at, status, created_by) values (?, ?, ?, ?, 'BL-71', current_date - 1, now(), 'POSTED', ?) returning id", org, site, party("SUPPLIER", "FOURNISSEUR-T"), store, gerantId);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, item_id, qty_received, uom, created_by) values (?, ?, ?, 120, 'ML', ?)", org, note, item, gerantId);
        String before = ok(get(gerant, "/api/dossiers/DELIVERY/" + note));
        assertThat(JsonPath.<List<String>>read(before, "$.steps[*].kind")).doesNotContain("CONTRACT");
        UUID move = id("insert into stock_move (org_id, project_id, item_id, qty, uom, move_type, from_location_id, party_id, move_date, created_by) values (?, ?, ?, 108, 'ML', 'OUT', ?, ?, current_date, ?) returning id", org, site, item, store, firm, gerantId);
        String after = ok(get(gerant, "/api/dossiers/DELIVERY/" + note));
        assertThat(JsonPath.<List<String>>read(after, "$.steps[*].kind")).contains("CONTRACT");
        assertThat(after).contains("ST-A : 108 ML Tube DN 200");
        jdbc.update("insert into stock_move (org_id, project_id, item_id, qty, uom, move_type, to_location_id, party_id, move_date, reverses_id, created_by) values (?, ?, ?, 108, 'ML', 'IN', ?, ?, current_date, ?, ?)", org, site, item, store, firm, move, gerantId);
        assertThat(ok(get(gerant, "/api/dossiers/DELIVERY/" + note))).doesNotContain("ST-A : 108");
        UUID his = id("insert into stock_location (org_id, project_id, party_id, name, type, created_by) values (?, ?, ?, 'Chez ST-A', 'HOLDER', ?) returning id", org, site, firm, gerantId);
        for (UUID[] way : List.of(new UUID[] {store, his}, new UUID[] {his, store})) jdbc.update("insert into stock_move (org_id, project_id, item_id, qty, uom, move_type, from_location_id, to_location_id, party_id, move_date, created_by) values (?, ?, ?, 12, 'ML', 'TRANSFER', ?, ?, ?, current_date, ?)",
                org, site, item, way[0], way[1], firm, gerantId);
        String told = ok(get(gerant, "/api/dossiers/DELIVERY/" + note));
        assertThat(told).as("what he holds, and what he brought back").contains("Même article donné depuis").contains("Même article rendu depuis");
        assertThat(JsonPath.<List<String>>read(told, "$.steps[*].kind")).contains("CONTRACT");
    }
}
