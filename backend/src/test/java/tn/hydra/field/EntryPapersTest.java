package tn.hydra.field;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T293 (docs/modules/field/papiers.md PA9, PA10): the papers of the site follow the payment and the receipt; a cancelled receipt gives its entry back. */
class EntryPapersTest extends WebCompany {

    private static final String ENTRIES = "/api/field-entries/";

    private UUID box, place, supplier, pipe;
    private String token;

    @BeforeEach
    void site() {
        jdbc.update("update project set kind = 'CHANTIER' where org_id = ?", org);
        UUID chef = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id, can_upload) values (?, ?, true)", site, chef);
        box = id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse', ?) returning id", org, site, chef);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, label, created_by) values (?, 'IN', 5000, 'TND', current_date, ?, 'POSTED', 'Fonds', ?) returning id",
                org, box, gerantId);
        place = id("insert into stock_location (org_id, project_id, name, type, created_by) values (?, ?, 'Dépôt A', 'SITE', ?) returning id", org, site, gerantId);
        supplier = party("SUPPLIER", "F-1");
        pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tuyau', 'ml', ?) returning id", org, gerantId);
        token = phoneOf(chef);
    }

    @Test
    void theVoiceIsNeverThePaperOfThePayment_andEveryPhotoIs() throws Exception {
        UUID ticket = sent("CASH", "\"amount\":50,\"note\":\"clous\",\"files\":3");
        file(ticket, "VOICE", "\0\0\0\u0018ftypM4A voix");
        file(ticket, "PHOTO", "\u00ff\u00d8\u00ff\u00e0 recto");
        file(ticket, "PHOTO", "\u00ff\u00d8\u00ff\u00e0 verso");
        ok(pay(ticket));
        assertThat(papers(ticket)).as("two photos, no voice").hasSize(2).allMatch(t -> t.startsWith("image/"));
        assertThat(mainPaper(ticket)).as("one press from the money").startsWith("image/");
    }

    @Test
    void aPhotoThatArrivesAfterTheDecision_followsThePayment_andNeverReplacesAPaper() throws Exception {
        UUID ticket = sent("CASH", "\"amount\":50,\"note\":\"clous\",\"files\":3");
        ok(pay(ticket));
        assertThat(papers(ticket)).isEmpty();
        file(ticket, "VOICE", "\0\0\0\u0018ftypM4A voix");
        assertThat(papers(ticket)).isEmpty();
        file(ticket, "PHOTO", "\u00ff\u00d8\u00ff\u00e0 recto");
        assertThat(papers(ticket)).hasSize(1);
        UUID first = jdbc.queryForObject("select m.document_id from site_entry e join cash_movement m on m.id = e.movement_id where e.id = ?", UUID.class, ticket);
        assertThat(first).isNotNull();
        file(ticket, "PHOTO", "\u00ff\u00d8\u00ff\u00e0 verso");
        assertThat(papers(ticket)).hasSize(2);
        assertThat(jdbc.queryForObject("select m.document_id from site_entry e join cash_movement m on m.id = e.movement_id where e.id = ?", UUID.class, ticket)).isEqualTo(first);
    }

    @Test
    void aPhotoThatArrivesAfterTheDecision_followsTheReceipt() throws Exception {
        UUID truck = sent("RECEPTION", "\"note\":\"tuyaux\",\"quantity\":10,\"uom\":\"ml\",\"files\":1");
        UUID bon = receive(truck, "BL-8");
        assertThat(jdbc.queryForObject("select document_id from bon_livraison where id = ?", UUID.class, bon)).isNull();
        file(truck, "PHOTO", "\u00ff\u00d8\u00ff\u00e0 bon");
        assertThat(jdbc.queryForObject("select document_id from bon_livraison where id = ?", UUID.class, bon)).isNotNull();
    }

    @Test
    void aCancelledReceipt_givesItsEntryBack_andItIsReceivedAgain() {
        UUID truck = sent("RECEPTION", "\"note\":\"tuyaux\",\"quantity\":10,\"uom\":\"ml\"");
        UUID wrong = receive(truck, "BL-9");
        ok(post(gerant, "/api/bons-livraison/" + wrong + "/cancel", "{\"reason\":\"mauvais dépôt choisi\"}"));
        assertThat(jdbc.queryForMap("select status, bl_id, decided_by from site_entry where id = ?", truck))
                .containsEntry("status", "PENDING").containsEntry("bl_id", null).containsEntry("decided_by", null);
        assertThat(jdbc.queryForObject("select count(*) from change_log where table_name = 'site_entry' and row_id = ?::text and op = 'UPDATE'", Long.class, truck))
                .as("the first decision and its return stay in the history").isGreaterThanOrEqualTo(2);
        UUID right = receive(truck, "BL-9");
        assertThat(right).isNotEqualTo(wrong);
        assertThat(jdbc.queryForObject("select sum(case when to_location_id is null then -qty else qty end) from stock_move where item_id = ?", java.math.BigDecimal.class, pipe))
                .as("ten pipes, once").isEqualByComparingTo("10");
    }

    private UUID sent(String kind, String more) {
        UUID e = UUID.randomUUID();
        assertThat(ok(app(token, "POST", "/api/mobile/entries",
                "{\"entries\":[{\"id\":\"" + e + "\",\"projectId\":\"" + site + "\",\"kind\":\"" + kind + "\"," + more + "}]}"))).contains("created");
        return e;
    }

    private void file(UUID entry, String kind, String text) throws Exception {
        byte[] content = text.getBytes(StandardCharsets.ISO_8859_1);
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        HttpRequest sending = HttpRequest.newBuilder(uri("/api/mobile/media/" + UUID.randomUUID() + "?entryId=" + entry + "&kind=" + kind + "&sha256=" + sha))
                .header("Content-Type", "application/octet-stream").header("Authorization", "Bearer " + token)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content)).build();
        assertThat(HttpClient.newHttpClient().send(sending, HttpResponse.BodyHandlers.ofString()).statusCode()).isBetween(200, 299);
    }

    private HttpResponse<String> pay(UUID ticket) {
        return post(gerant, ENTRIES + ticket + "/accept",
                "{\"reason\":\"vu au bureau\",\"cash\":{\"potId\":\"" + box + "\",\"amount\":50,\"nature\":\"DIVERS\",\"label\":\"Clous\"}}");
    }

    private UUID receive(UUID truck, String number) {
        ok(post(gerant, ENTRIES + truck + "/accept", "{\"reason\":\"vu au bureau\",\"reception\":{\"locationId\":\"" + place + "\",\"partyId\":\"" + supplier
                + "\",\"reference\":\"" + number + "\",\"lines\":[{\"itemId\":\"" + pipe + "\",\"quantity\":10,\"uom\":\"ml\"}]}}"));
        return jdbc.queryForObject("select bl_id from site_entry where id = ?", UUID.class, truck);
    }

    private List<String> papers(UUID ticket) {
        return jdbc.queryForList("""
                select r.mime_type from site_entry e join cash_movement_document d on d.movement_id = e.movement_id
                  join document_revision r on r.document_id = d.document_id where e.id = ?
                """, String.class, ticket);
    }

    private String mainPaper(UUID ticket) {
        return jdbc.queryForObject("""
                select r.mime_type from site_entry e join cash_movement m on m.id = e.movement_id join document_revision r on r.document_id = m.document_id where e.id = ?
                """, String.class, ticket);
    }
}
