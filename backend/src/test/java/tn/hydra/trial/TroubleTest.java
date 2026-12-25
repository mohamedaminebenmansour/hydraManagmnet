package tn.hydra.trial;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T189 (docs/modules/trial/spec.md TR6 to TR9): « Un souci ? ». Invented data only. */
class TroubleTest extends WebCompany {

    private static final byte[] SOUND = "OggS0000sound-of-a-person".getBytes();

    @Test
    void aSouci_isKeptOnce_withoutTheNumbersOfThePage() {
        String chef = member("CHEF_CHANTIER", site), id = UUID.randomUUID().toString();
        String body = body(id, "/sous-traitants/3f2b8c1e-aaaa-4444-8888-123456789012?onglet=contrat&q=Untel", "Le bouton ne répond pas", null);
        ok(post(chef, "/api/troubles", body));
        ok(post(chef, "/api/troubles", body));
        String list = ok(get(gerant, "/api/troubles"));
        assertThat(num(list, "$.total")).isEqualByComparingTo("1");
        assertThat(text(list, "$.items[0].page")).isEqualTo("/sous-traitants/…");
        assertThat(text(list, "$.items[0].server")).startsWith("V");
        assertThat(home()).isEqualTo(1);
    }

    @Test
    void theGerantAnswers_andThePersonReadsIt() {
        String chef = member("CHEF_CHANTIER", site), id = UUID.randomUUID().toString();
        ok(post(chef, "/api/troubles", body(id, "/fiches", null, SOUND)));
        assertThat(get(gerant, "/api/troubles/" + id + "/voice").statusCode()).isEqualTo(200);
        assertThat(get(chef, "/api/troubles/" + id + "/voice").statusCode()).isEqualTo(200);
        ok(put(gerant, "/api/troubles/" + id, "{\"kind\":\"STOPS\",\"answer\":\"Corrigé ce matin\",\"done\":true}"));
        assertThat(text(ok(get(chef, "/api/troubles/mine")), "$[0].answer")).isEqualTo("Corrigé ce matin");
        assertThat(home()).isZero();
        assertThat(num(ok(get(gerant, "/api/troubles")), "$.total")).as("the open ones first").isEqualByComparingTo("0");
        assertThat(num(ok(get(gerant, "/api/troubles?state=DONE")), "$.total")).isEqualByComparingTo("1");
        ok(put(gerant, "/api/troubles/" + id, "{\"kind\":\"STOPS\",\"answer\":\"Pas encore\",\"done\":false}"));
        assertThat(home()).isEqualTo(1);
    }

    @Test
    void whatIsRefused() {
        String chef = member("CHEF_CHANTIER", site), other = member("CONDUCTEUR", site), id = UUID.randomUUID().toString();
        refused(post(chef, "/api/troubles", body(id, "/fiches", " ", null)), 400, "TROUBLE_EMPTY");
        refused(post(chef, "/api/troubles", body(id, "/fiches", null, "MZ not a sound at all".getBytes())), 400, "VOICE_TYPE");
        ok(post(chef, "/api/troubles", body(id, "/fiches", "Lent", null)));
        assertThat(get(chef, "/api/troubles").statusCode()).isEqualTo(403);
        assertThat(get(chef, "/api/troubles/support").statusCode()).isEqualTo(403);
        assertThat(put(other, "/api/troubles/" + id, "{\"done\":true}").statusCode()).isEqualTo(403);
        assertThat(get(other, "/api/troubles/" + id + "/voice").statusCode()).isEqualTo(404);
        assertThat(JsonPath.<List<Object>>read(ok(get(other, "/api/troubles/mine")), "$")).isEmpty();
        String away = stranger();
        assertThat(put(away, "/api/troubles/" + id, "{\"done\":true}").statusCode()).isIn(403, 404);
        // The same id by another person: nothing of the first is changed, and it is said.
        refused(post(other, "/api/troubles", body(id, "/fiches", "Autre chose", null)), 409, "TROUBLE_KNOWN");
    }

    @Test
    void thirtyADay_noMore() {
        String chef = member("CHEF_CHANTIER", site);
        for (int i = 0; i < 30; i++) ok(post(chef, "/api/troubles", body(UUID.randomUUID().toString(), "/fiches", "Souci " + i, null)));
        refused(post(chef, "/api/troubles", body(UUID.randomUUID().toString(), "/fiches", "Encore", null)), 409, "TROUBLE_MANY");
    }

    @Test
    void theTextForTheSupport_hasNoFigureAndNoName() {
        party("SUB", "Établissements Zitouna");
        jdbc.update("update app_user set full_name = 'Salem Ferjani' where id = ?", gerantId);
        ok(post(gerant, "/api/troubles", body(UUID.randomUUID().toString(), "/a-payer", "ZITOUNA doit avoir 12 450,500 TND et ferjani voit 1.200 sur PRJ-A", null)));
        ok(post(gerant, "/api/troubles", body(UUID.randomUUID().toString(), "/fiches", null, SOUND)));
        jdbc.update("insert into party (org_id, type, name) select org_id, 'SUPPLIER', 'Finance Un' from app_user where id = ?", gerantId);
        ok(post(gerant, "/api/troubles", body(UUID.randomUUID().toString(), "/fiches", "J'ai demandé à finance un, puis à la finance", null)));
        String s = text(ok(get(gerant, "/api/troubles/support")), "$.text");
        assertThat(s).as("a name made of usual words goes whole, the word alone stays").contains("J'ai demandé à [nom], puis à la finance");
        assertThat(s).contains("/a-payer", "[nom] doit avoir # TND et [nom] voit # sur", "une voix").doesNotContain("450", "1.200").doesNotContainIgnoringCase("zitouna").doesNotContainIgnoringCase("ferjani");
    }

    private int home() { return JsonPath.<List<Integer>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'TROUBLE')].count").stream().findFirst().orElse(0); }

    private static String body(String id, String page, String words, byte[] sound) {
        return "{\"id\":\"" + id + "\",\"page\":\"" + page + "\",\"pageName\":\"Page\",\"width\":390,\"front\":\"main-AB12\",\"words\":" + (words == null ? "null" : "\"" + words + "\"")
                + ",\"voice\":" + (sound == null ? "null" : "\"" + Base64.getEncoder().encodeToString(sound) + "\"") + "}";
    }
}
