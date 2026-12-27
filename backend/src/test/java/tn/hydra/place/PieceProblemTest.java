package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T277 (docs/modules/place/pieces.md PC7 to PC9) and T276 (voix-carte.md): a problem and a difficult place on a piece of a reservoir, a voice left on the map. Invented data only. */
class PieceProblemTest extends WebCompany {

    private static final byte[] SOUND = "OggS0000sound-of-a-person".getBytes();

    private final UUID base = UUID.randomUUID(), wall = UUID.randomUUID(), plan = UUID.randomUUID();
    private UUID res;
    private String boss, chief;

    @BeforeEach
    void reservoir() {
        boss = member("CHEF_PROJET", site);
        chief = member("CHEF_CHANTIER", site);
        res = id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'RESERVOIR', 'Réservoir essai') returning id", org, site);
        ok(put(boss, "/api/places/pieces", write("null", true)));
    }

    private String write(String version, boolean withWall) {
        return "{\"id\":\"" + plan + "\",\"ouvrageId\":\"" + res + "\",\"shape\":\"ROUND\",\"version\":" + version + ",\"pieces\":[{\"id\":\"" + base + "\",\"label\":\"Radier\",\"kind\":\"BASE\",\"level\":0}"
                + (withWall ? ",{\"id\":\"" + wall + "\",\"label\":\"Voile 1\",\"kind\":\"WALL\",\"level\":1}" : "") + "]}";
    }

    private String page() { return ok(get(chief, "/api/places?projectId=" + site)); }

    private static List<Object> all(String json, String path) { return JsonPath.read(json, path); }

    private String problem(UUID id, UUID piece, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"Autre\",\"text\":\"Eau sous le béton\",\"pieceId\":\"" + piece + "\"" + more + ",\"urgent\":false}";
    }

    private HttpResponse<String> done(UUID piece, String step) {
        return form(chief, "/api/places/pieces/" + piece + "/steps", "done", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"" + step + "\"}", "photo", "image/png", 1);
    }

    @Test
    void aProblem_onAPiece_isSaid_found_solved_andStaysInItsStory() {
        UUID id = UUID.randomUUID();
        ok(post(chief, "/api/places/problems", problem(id, wall, "")));
        ok(post(chief, "/api/places/problems", problem(id, wall, "")));
        refused(post(chief, "/api/places/problems", problem(UUID.randomUUID(), wall, ",\"lineId\":\"" + UUID.randomUUID() + "\",\"fromPk\":1")), 400, "PROBLEM_PLACE");
        refused(post(chief, "/api/places/problems", problem(UUID.randomUUID(), UUID.randomUUID(), "")), 400, "PIECE_NOT_FOUND");
        assertThat(num(page(), "$.stuck['" + wall + "']")).isEqualByComparingTo("1");
        String list = ok(get(chief, "/api/places/problems?pieceId=" + wall));
        assertThat(num(list, "$.total")).as("sent twice, written once").isEqualByComparingTo("1");
        assertThat(text(list, "$.items[0].piece")).isEqualTo("Réservoir essai — Voile 1");
        assertThat(num(ok(get(chief, "/api/places/problems?pieceId=" + base)), "$.total")).isZero();
        ok(post(chief, "/api/places/problems/" + id + "/solve", "{\"solution\":\"Pompe la nuit\"}"));
        assertThat(JsonPath.<java.util.Map<String, Object>>read(page(), "$.stuck")).as("solved: nothing stops the piece any more").isEmpty();
        ok(done(wall, "STEEL"));
        String story = ok(get(chief, "/api/places/pieces/" + wall + "/story"));
        assertThat(all(story, "$.events[*].kind")).containsExactlyInAnyOrder("PROBLEM", "SOLVED", "SEEN");
        assertThat(text(story, "$.where")).isEqualTo("Voile 1");
        for (String other : List.of(member("CHEF_CHANTIER", otherSite), stranger())) assertThat(get(other, "/api/places/pieces/" + wall + "/story").statusCode()).isEqualTo(404);
        assertThat(get(gerant, "/api/places/problems/export?pieceId=" + wall).statusCode()).isEqualTo(200);
    }

    @Test
    void aPieceThatHasAHistory_isNotRemoved() {
        ok(post(chief, "/api/places/problems", problem(UUID.randomUUID(), wall, "")));
        refused(put(boss, "/api/places/pieces", write("0", false)), 409, "PIECE_USED");
        assertThat(all(page(), "$.structures[0].pieces[*].label")).containsExactly("Radier", "Voile 1");
    }

    @Test
    void aDifficultPiece_warnsWhenTheLevelUnderItStarts() {
        String path = "/api/places/pieces/" + wall + "/specials", body = "{\"id\":\"" + UUID.randomUUID() + "\",\"kind\":\"Eau dans le sol\",\"needs\":[\"Pompe\",\"Blindage\"]}";
        refused(put(chief, path, body), 403, "FORBIDDEN");
        assertThat(put(member("CHEF_PROJET", otherSite), path, body).statusCode()).isEqualTo(404);
        ok(put(boss, path, body));
        ok(put(boss, path, body));
        assertThat(all(page(), "$.specials[*].state")).containsExactly("FAR");
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')]")).as("nothing under it has started").isEmpty();
        ok(done(base, "STEEL"));
        String p = page();
        assertThat(all(p, "$.specials[*].state")).containsExactly("SOON");
        assertThat(all(p, "$.specials[*].where")).containsExactly("Réservoir essai — Voile 1");
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')].what")).containsExactly("Eau dans le sol, Réservoir essai — Voile 1 : 2 choses à préparer");
        ok(done(wall, "FORM"));
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')].late")).as("the work is there").containsExactly(true);
        for (Object need : all(p, "$.specials[0].needs[*].id")) ok(put(chief, "/api/places/needs/" + need, "{\"ready\":true}"));
        assertThat(all(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'SPECIAL')]")).isEmpty();
        assertThat(all(ok(get(chief, "/api/places/pieces/" + wall + "/story")), "$.events[?(@.kind == 'READY')]")).hasSize(2);
    }

    // ---- T276 ----

    private String message(UUID id, String text, byte[] voice, UUID to) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"lat\":36.8,\"lng\":10.18,\"text\":" + (text == null ? "null" : "\"" + text + "\"") + ",\"assignedToId\":" + (to == null ? "null" : "\"" + to + "\"")
                + ",\"problem\":false,\"urgent\":false,\"voice\":" + (voice == null ? "null" : "\"" + Base64.getEncoder().encodeToString(voice) + "\"") + "}";
    }

    private UUID person(String token) { return UUID.fromString(text(ok(get(token, "/api/auth/me")), "$.id")); }

    @Test
    void aVoice_isLeftOnAPlace_playedByWhoMayReadIt_andTheOwnerSeesWhoHeardIt() {
        UUID id = UUID.randomUUID();
        refused(post(gerant, "/api/places/messages", message(UUID.randomUUID(), null, null, null)), 400, "SPOT_TEXT");
        UUID bad = UUID.randomUUID();
        refused(post(gerant, "/api/places/messages", message(bad, null, "un texte, pas un son".getBytes(), null)), 400, "VOICE_TYPE");
        assertThat(get(gerant, "/api/tickets/" + bad).statusCode()).as("the message and its voice, or neither").isEqualTo(404);
        ok(post(gerant, "/api/places/messages", message(id, null, SOUND, person(chief))));
        ok(post(gerant, "/api/places/messages", message(id, null, SOUND, person(chief))));
        String p = page();
        assertThat(all(p, "$.spots[*].title")).containsExactly("Message vocal");
        assertThat(all(p, "$.spots[0].voice.heard")).isEmpty();
        HttpResponse<String> sound = get(chief, "/api/tickets/" + id + "/voice");
        assertThat(sound.statusCode()).isEqualTo(200);
        assertThat(sound.headers().firstValue("content-type")).contains("audio/ogg");
        assertThat(all(page(), "$.spots[0].voice.heard")).as("a download is not a person who listened").isEmpty();
        ok(post(chief, "/api/tickets/" + id + "/heard", "{}"));
        ok(post(chief, "/api/tickets/" + id + "/heard", "{}"));
        ok(post(gerant, "/api/tickets/" + id + "/heard", "{}"));
        assertThat(all(ok(get(gerant, "/api/places?projectId=" + site)), "$.spots[0].voice.heard")).as("not the one who spoke").hasSize(1);
        for (String other : List.of(member("CHEF_CHANTIER", otherSite), stranger())) assertThat(get(other, "/api/tickets/" + id + "/voice").statusCode()).isEqualTo(404);
        assertThat(all(ok(get(chief, "/api/tickets/" + id + "/photos")), "$[?(@.phase == 'VOICE')].downloadUrl")).containsExactly("/api/tickets/" + id + "/voice");
    }

    @Test
    void aVoiceWithWords_keepsBoth_andFollowsTheDelayOfTheCompany() {
        UUID id = UUID.randomUUID(), open = UUID.randomUUID();
        ok(post(gerant, "/api/places/messages", message(id, "Reprendre la clôture", SOUND, null)));
        ok(post(gerant, "/api/places/messages", message(open, null, SOUND, null)));
        assertThat(all(page(), "$.spots[*].title")).containsExactlyInAnyOrder("Reprendre la clôture", "Message vocal");
        jdbc.update("update ticket set status = 'CLOSED', closed_at = now() - interval '13 months' where id = ?", id);
        jdbc.update("update ticket set created_at = now() - interval '13 months' where id = ?", open);
        jdbc.update("update answer_voice set created_at = now() - interval '13 months' where org_id = ?", org);
        assertThat(jdbc.queryForList("select voice_id from hydra_old_answers(?, 12)", UUID.class, org)).as("finished for a year; the open one stays").containsExactly(id);
    }
}
