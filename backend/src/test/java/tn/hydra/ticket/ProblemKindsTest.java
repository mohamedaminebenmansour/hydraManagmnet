package tn.hydra.ticket;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T344 (PB3): one list of problem kinds for the tickets, the map, the voices and the phone; the company edits it, the old tickets keep their word. Fake data only. */
class ProblemKindsTest extends WebCompany {

    private static final String LISTS = "/api/controls/lists/PROBLEM_KIND";
    private UUID chiefId;
    private String chief, office, phone;

    @BeforeEach
    void people() {
        chiefId = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id, can_upload) values (?, ?, true)", site, chiefId);
        chief = signIn(chiefId);
        office = member("CHEF_PROJET", site);
        phone = phoneOf(chiefId);
    }

    private List<String> tickets(String field) { return JsonPath.read(ok(get(chief, "/api/tickets/catalog")), "$[?(@.code == 'PROBLEME')].categories[*]." + field); }

    private List<String> map() { return JsonPath.read(ok(get(chief, "/api/places?projectId=" + site)), "$.words.problems"); }

    private List<String> phone(String field) { return JsonPath.read(ok(app(phone, "GET", "/api/mobile/start", null)), "$.problems[*]." + field); }

    private String item(String label) { return JsonPath.<List<String>>read(ok(get(gerant, "/api/controls")), "$.problemKinds[?(@.label == '" + label.replace("'", "\\'") + "')].id").getFirst(); }

    private void change(String label, String to, boolean stopped) { ok(put(gerant, LISTS + "/" + item(label), "{\"label\":\"" + to + "\",\"stopped\":" + stopped + "}")); }

    private String code(String label) { return tickets("code").get(tickets("label").indexOf(label)); }

    private String ticket(String category) {
        return text(ok(post(chief, "/api/tickets", "{\"title\":\"Au regard R1\",\"projectId\":\"" + site + "\",\"type\":\"PROBLEME\",\"category\":\"" + category + "\"}")), "$.id");
    }

    private String word(String ticket) { return text(ok(get(chief, "/api/tickets/" + ticket)), "$.categoryLabel"); }

    private UUID fromPhone(String category) {
        UUID id = UUID.randomUUID();
        ok(app(phone, "POST", "/api/mobile/entries", "{\"entries\":[{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"PROBLEM\",\"category\":\"" + category + "\"}]}"));
        return jdbc.queryForObject("select ticket_id from site_problem where id = ?", UUID.class, id);
    }

    @Test
    void theSameList_everywhere_withFuite_andTheCompanyEditsIt() {
        assertThat(tickets("label")).contains("Fuite", "Rocher", "Météo").isEqualTo(map()).isEqualTo(phone("label"));
        assertThat(tickets("code")).contains("FUITE", "METEO").isEqualTo(phone("code"));
        ok(post(gerant, LISTS, "{\"label\":\"Vol de câble\"}"));
        change("Fuite", "Fuite d'eau", false);
        change("Rocher", "Rocher", true);
        assertThat(tickets("label")).contains("Vol de câble", "Fuite d'eau").doesNotContain("Fuite", "Rocher").isEqualTo(map()).isEqualTo(phone("label"));
    }

    @Test
    void everyDoor_writesTheWordOfTheCompany_andTheyCountTogether() {
        ok(post(gerant, LISTS, "{\"label\":\"Vol de câble\"}"));
        String own = code("Vol de câble"), voice = UUID.randomUUID().toString(), said = UUID.randomUUID().toString();
        assertThat(word(ticket(own))).isEqualTo("Vol de câble");
        assertThat(word(fromPhone(own).toString())).isEqualTo("Vol de câble");
        ok(post(chief, "/api/places/problems", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"Vol de câble\",\"urgent\":false}"));
        byte[] sound = "OggS\0\2 voix".getBytes(StandardCharsets.ISO_8859_1);
        ok(form(chief, "/api/voices", "message", "{\"id\":\"" + voice + "\",\"projectId\":\"" + site + "\",\"source\":\"SAID\"}", "files", List.of(new Sent("voix.ogg", "audio/ogg", sound))));
        ok(post(office, "/api/voices/" + voice + "/problems?finish=true", "{\"id\":\"" + said + "\",\"category\":\"" + own + "\",\"title\":\"la nuit\",\"blocking\":false}"));
        assertThat(word(said)).isEqualTo("Vol de câble");
        String page = ok(get(office, "/api/places/problems?projectId=" + site));
        assertThat(JsonPath.<List<Integer>>read(page, "$.counts[?(@.kind == 'Vol de câble')].all")).containsExactly(4);
        assertThat(ok(get(office, "/api/history/TICKET?id=" + said))).contains("Vol de câble").doesNotContain(own);
    }

    @Test
    void anOldTicket_keepsItsWord_andAnOldPhone_isStillUnderstood() {
        String old = ticket("METEO"), before = ticket("METEO");
        jdbc.update("update ticket set category_word = null where id = ?::uuid", old);      // written before T344
        change("Météo", "Pluie ou vent", false);
        assertThat(word(old)).isEqualTo("Météo");
        assertThat(word(before)).as("the word of that day").isEqualTo("Météo");
        assertThat(word(ticket("METEO"))).isEqualTo("Pluie ou vent");
        assertThat(word(fromPhone("METEO").toString())).as("the old app sends the old code").isEqualTo("Pluie ou vent");
        change("Panne d'engin", "Panne d'engin", true);
        assertThat(word(fromPhone("PANNE_ENGIN").toString())).as("taken off while the phone had no network").isEqualTo("Panne d'engin");
        refused(post(chief, "/api/tickets", "{\"title\":\"X\",\"projectId\":\"" + site + "\",\"type\":\"PROBLEME\",\"category\":\"INVENTE\"}"), 409, "INVALID_CATEGORY");
    }

    @Test
    void theLastKind_stays() {
        List<String> all = tickets("label");
        for (String label : all.subList(1, all.size())) change(label, label, true);
        refused(put(gerant, LISTS + "/" + item(all.getFirst()), "{\"label\":\"" + all.getFirst().replace("\"", "") + "\",\"stopped\":true}"), 409, "LIST_LAST_ITEM");
        assertThat(tickets("label")).containsExactly(all.getFirst());
    }
}
