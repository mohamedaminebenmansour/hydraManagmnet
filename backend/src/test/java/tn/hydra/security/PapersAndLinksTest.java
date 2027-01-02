package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.document.service.FileContent;
import tn.hydra.exception.BadRequestException;
import tn.hydra.support.WebCompany;
import tn.hydra.user.AppUserRepository;

import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T458: papers, links and addresses say what they are, and serve only who may use them. */
class PapersAndLinksTest extends WebCompany {

    @Autowired private tn.hydra.auth.PasswordTokenService links;
    @Autowired private AppUserRepository users;

    private UUID paper(UUID project, UUID by, String folder) {
        ok(post(gerant, "/api/projects/" + project + "/ensure-folders", "{}"));
        UUID f = id("select id from doc_folder where project_id = ? and code like ? order by code limit 1", project, folder + "%");
        UUID d = id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Papier', 'AUTRE', 'DRAFT', ?) returning id", org, f, "R-" + UUID.randomUUID(), by);
        return d;
    }

    private boolean opens(String link) { return Boolean.TRUE.equals(links.check(link).get("valid")); }

    @Test
    void aNewPassword_closesTheLinksAskedBefore() {
        UUID who = user("FINANCE", false);
        String link = tn.hydra.tenant.TenantContext.callAs(org, who, () -> links.create(users.findById(who).orElseThrow(), "RESET", "x"));
        assertThat(opens(link)).isTrue();
        ok(post(gerant, "/api/users/" + who + "/reset-password", "{}"));
        assertThat(opens(link)).isFalse();
        String later = tn.hydra.tenant.TenantContext.callAs(org, who, () -> links.create(users.findById(who).orElseThrow(), "INVITE", "x"));
        ok(post(gerant, "/api/users/" + who + "/deactivate", "{}"));
        assertThat(opens(later)).isFalse();
    }

    @Test
    void anOrder_takesAPaperThatThePersonMayOpen_orFiled() {
        UUID buyer = user("ACHAT", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, buyer);
        String achat = signIn(buyer);
        UUID item = id("insert into stock_item (org_id, name, uom, created_by) values (?, 'Tube', 'ML', ?) returning id", org, gerantId);
        UUID closed = paper(site, gerantId, "07"), his = paper(site, buyer, "07"), open = paper(site, gerantId, "05");
        String order = "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + party("SUPPLIER", "Fournisseur Un") + "\",\"documentId\":\"%s\",\"lines\":[{\"itemId\":\"" + item + "\",\"qtyOrdered\":2,\"uom\":\"ML\",\"unitPrice\":10}]}";
        refused(post(achat, "/api/purchase-orders", order.formatted(closed)), 404, "DOCUMENT_NOT_FOUND");
        ok(post(achat, "/api/purchase-orders", order.formatted(his)));
        ok(post(achat, "/api/purchase-orders", order.formatted(open)));
        ok(post(gerant, "/api/purchase-orders", order.formatted(closed)));
    }

    @Test
    void theProofOfADecision_isAPaperOfItsChantier() {
        String pay = ok(post(signIn(user("FINANCE", false)), "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":700,\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"paymentMode\":\"VIREMENT\",\"partyId\":\"" + party("SUB", "ST-1") + "\",\"label\":\"Avance\",\"noInvoiceReason\":\"Document à venir\"}"));
        List<Map<String, Object>> steps = JsonPath.read(ok(get(gerant, "/api/my-actions?size=100&type=CASH_MOVEMENT")), "$.items[?(@.subjectId == '" + text(pay, "$.id") + "')]");
        String door = "/api/processes/" + steps.getFirst().get("instanceId") + "/steps/" + steps.getFirst().get("stepInstanceId") + "/complete", with = "{\"documentIds\":[\"%s\"]}";
        refused(post(gerant, door, with.formatted(UUID.randomUUID())), 404, "DOCUMENT_NOT_FOUND");
        refused(post(gerant, door, with.formatted(paper(otherSite, gerantId, "05"))), 400, "PAPER_OF_ANOTHER_SITE");
        ok(post(gerant, door, with.formatted(paper(site, gerantId, "05"))));
    }

    @Test
    void aFile_isWhatItsNameSays() {
        for (String[] bad : new String[][]{{"facture.pdf", "<html><script>"}, {"facture.pdf", "MZ programme"}, {"photo.jpg", "%PDF-1.7"}, {"liste.xlsx", "#!/bin/sh"}, {"note.txt", "MZ programme"}, {"bon.pdf", "PK\u0003\u0004"}})
            assertThatThrownBy(() -> FileContent.check(bad[0], bad[1].getBytes(StandardCharsets.ISO_8859_1))).as(bad[0] + " " + bad[1]).isInstanceOf(BadRequestException.class).hasMessageContaining("mais c'est");
        for (String[] good : new String[][]{{"facture.PDF", "%PDF-1.4"}, {"photo.jpg", "\u0089PNG"}, {"liste.xlsx", "PK\u0003\u0004"}, {"mail.eml", "<html>"}, {"plan.dwg", "AC1032"}, {"ancien.pdf", "  scan sans en-tête"}})
            assertThatCode(() -> FileContent.check(good[0], good[1].getBytes(StandardCharsets.ISO_8859_1))).as(good[0]).doesNotThrowAnyException();
    }

    @Test
    void wrongPasswords_areCountedForTheRealAddress() {
        int refused = 0;
        for (int i = 0; i < 25; i++) {
            if (send(HttpRequest.newBuilder(uri("/api/mobile/sign-in")).header("Content-Type", "application/json").header("X-Forwarded-For", "203.0.113.7").header("Forwarded", "for=198.51.100." + i)
                    .POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"p" + i + "." + UUID.randomUUID() + "@essai.test\",\"password\":\"non\"}"))).statusCode() == 429) refused++;
        }
        assertThat(refused).isEqualTo(5);
    }
}
