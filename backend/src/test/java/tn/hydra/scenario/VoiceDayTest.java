package tn.hydra.scenario;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T182 (docs/core/FULL-STORY.md, « The day of the voice »): one voice of WhatsApp becomes a request, an order, a delivery, an invoice and a payment, each step by the
 * person of this job. At the end the dossier of the payment reaches the voice that started it. Invented data only.
 */
class VoiceDayTest extends WebCompany {

    private String office, foreman, chef, buyer, engineer, finance;
    private UUID st, supplier, tube;

    @BeforeEach
    void people() {
        office = member("BUREAU", site);
        foreman = member("CHEF_CHANTIER", site);
        chef = member("CHEF_PROJET", site);
        buyer = member("ACHAT", site);
        engineer = member("CONDUCTEUR", site);
        finance = member("FINANCE", site);
        st = party("SUB", "ST-1");
        supplier = party("SUPPLIER", "Fournisseur A");
        tube = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T200', 'Tube DN 200', 'ML', ?) returning id", org, gerantId);
        id("insert into sub_contract (org_id, project_id, party_id, reference, title, signed_on, price_basis, vat_rate, retention_rate, supply_rule, created_by) values (?, ?, ?, 'CT-1', 'Conduite', ?, 'HT', 19, 10, 'DEDUCT', ?) returning id",
                org, site, st, today.minusDays(40), gerantId);
    }

    @Test
    void oneVoice_untilTheBank_andTheDossierReachesIt() {
        String voice = whatsApp(office, st, "a");
        String request = request(voice, false);
        String ticket = UUID.randomUUID().toString();
        ok(post(office, "/api/voices/" + voice + "/problems", "{\"id\":\"" + ticket + "\",\"category\":\"PANNE_ENGIN\",\"title\":\"La pelle\"}"));
        assertThat(text(ok(get(office, "/api/voices/" + voice)), "$.row.became")).isEqualTo("40 ML Tube DN 200 ; Panne d'engin : La pelle");

        approve(request, "SITE_REQUEST", foreman, chef, gerant);
        String order = text(ok(post(buyer, "/api/site-requests/" + request + "/order", "{\"key\":\"" + UUID.randomUUID() + "\"}")), "$.orderId"), draft = ok(get(buyer, "/api/purchase-orders/" + order));
        ok(put(buyer, "/api/purchase-orders/" + order + "/draft", "{\"updatedAt\":\"" + text(draft, "$.updatedAt") + "\",\"supplierPartyId\":\"" + supplier + "\",\"orderedAt\":\"" + today
                + "\",\"lines\":[{\"id\":\"" + text(draft, "$.lines[0].id") + "\",\"itemId\":\"" + tube + "\",\"qtyOrdered\":40,\"uom\":\"ML\",\"unitPrice\":50}]}"));
        ok(post(buyer, "/api/purchase-orders/" + order + "/confirm", "{}"));
        approve(order, "PURCHASE_ORDER", finance, chef, gerant);
        assertThat(text(ok(get(buyer, "/api/purchase-orders/" + order)), "$.status")).isEqualTo("CONFIRMED");
        String line = text(ok(get(buyer, "/api/purchase-orders/" + order)), "$.lines[0].id");

        // The truck goes straight to him, he signs; one of ours confirms.
        String delivery = text(ok(form(foreman, "/api/receptions", "delivery", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"bcId\":\"" + order + "\",\"partyId\":\"" + st + "\",\"day\":\"" + today
                + "\",\"reference\":\"BL-1\",\"signer\":\"SUB\",\"signerPartyId\":\"" + st + "\",\"lines\":[{\"bcLineId\":\"" + line + "\",\"itemId\":\"" + tube + "\",\"onPaper\":40,\"counted\":40}]}", "paper", "application/pdf", 0)), "$.id");
        ok(post(engineer, "/api/receptions/" + delivery + "/confirm", "{}"));
        assertThat(text(ok(get(office, "/api/voices/" + voice)), "$.links[?(@.kind == 'NEED')].state")).contains("DONE");

        String invoice = text(ok(post(buyer, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + supplier + "\",\"bcId\":\"" + order + "\",\"reference\":\"F-1\",\"invoiceDate\":\"" + today
                + "\",\"amountHt\":2000,\"amountTva\":380,\"amountTtc\":2380,\"lines\":[{\"itemId\":\"" + tube + "\",\"bcLineId\":\"" + line + "\",\"description\":\"Tube\",\"qty\":40,\"uom\":\"ML\",\"unitPrice\":50,\"lineHt\":2000}]}")), "$.id");
        ok(post(buyer, "/api/factures/" + invoice + "/validate", "{}"));
        String payment = text(ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":2380,\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"paymentMode\":\"VIREMENT\",\"partyId\":\"" + supplier + "\",\"factureId\":\"" + invoice + "\",\"label\":\"Facture F-1\"}")), "$.id");
        approve(payment, "CASH_MOVEMENT", finance, chef, gerant);
        assertThat(num(ok(get(finance, "/api/cash/pots/" + bank + "/balance")), "$.balance")).isEqualByComparingTo("497620");

        // DO10: from the payment to the voice, and the same story from the voice.
        List<String> story = List.of("Message du chantier", "Demande du chantier", "Commande", "Livraison", "Facture", "Paiement");
        String all = dossier(gerant, "PAYMENT", payment);
        assertThat(titles(all)).containsExactlyElementsOf(story);
        assertThat(text(all, "$.steps[0].party")).isEqualTo("ST-1");
        assertThat(JsonPath.<List<String>>read(all, "$.steps[0].acts[*].what")).containsExactly("Dit", "Ajouté dans HYDRA", "Pris en main", "Terminé");
        assertThat(JsonPath.<List<String>>read(all, "$.steps[1].acts[*].what")).startsWith("Demandé").contains("Commande préparée");
        String sound = JsonPath.read(all, "$.steps[0].sounds[0]");
        assertThat(get(gerant, "/api/voices/" + voice + "/parts/" + sound).statusCode()).isEqualTo(200);
        for (String[] from : new String[][] {{"MESSAGE", voice}, {"NEED", request}, {"ORDER", order}, {"INVOICE", invoice}, {"DELIVERY", delivery}}) assertThat(titles(dossier(gerant, from[0], from[1]))).as(from[0]).containsExactlyElementsOf(story);

        // Without the right to hear it, the step is absent and the page says that something is missing (CH5).
        String accountant = member("COMPTABLE_EXT", site), his = dossier(accountant, "PAYMENT", payment);
        assertThat(titles(his)).contains("Paiement").doesNotContain("Message du chantier");
        assertThat(his).doesNotContain(sound);
        assertThat(JsonPath.<Boolean>read(his, "$.hidden")).isTrue();
        assertThat(get(accountant, "/api/dossiers/MESSAGE/" + voice).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), "/api/dossiers/MESSAGE/" + voice).statusCode()).isEqualTo(404);
        assertThat(get(member("BUREAU", otherSite), "/api/dossiers/NEED/" + request).statusCode()).isEqualTo(404);
        assertThat(get(gerant, "/api/dossiers/PAYMENT/" + payment + "/pdf").statusCode()).isEqualTo(200);
    }

    // ── the words of this story ──

    private String whatsApp(String who, UUID from, String noise) {
        String id = UUID.randomUUID().toString();
        byte[] sound = Arrays.copyOf(new byte[] {'O', 'g', 'g', 'S', 0, 2}, 64), said = noise.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(said, 0, sound, 40, said.length);
        ok(form(who, "/api/voices", "message", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"source\":\"WHATSAPP\",\"partyId\":\"" + from + "\"}", "files", List.of(new Sent("PTT.opus", "audio/ogg", sound))));
        return id;
    }

    private String request(String voice, boolean finish) {
        String id = UUID.randomUUID().toString();
        ok(post(office, "/api/voices/" + voice + "/needs?finish=" + finish, "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"MATERIAL\",\"itemId\":\"" + tube + "\",\"quantity\":40,\"partyId\":\"" + st + "\"}"));
        return id;
    }

    private String dossier(String who, String kind, String id) { return ok(get(who, "/api/dossiers/" + kind + "/" + id)); }

    private static List<String> titles(String json) { return JsonPath.read(json, "$.steps[*].title"); }
}
