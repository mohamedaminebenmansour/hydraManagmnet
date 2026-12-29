package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T361 (docs/modules/place/lignes.md LI12 to LI14): the levels pasted with the points are kept, checked, and nothing pasted disappears without a word. Invented data only. */
class LineLevelsTest extends WebCompany {

    private static final String PROFILE = "Point;PK;TN;Fil d'eau;Profondeur;Diamètre\\nP1;500;101,30;100,00;1,30;160\\nP2;560;101,40;99,85;1,55;DE 160\\nP3;620;101,45;99,70;1,75;160 mm";
    private final UUID line = UUID.randomUUID();

    @Test
    void whatIsPasted_isKept_andComesBack() {
        String boss = member("CHEF_PROJET", site);
        String read = ok(read(boss, PROFILE));
        assertThat(JsonPath.<List<String>>read(read, "$.problems")).isEmpty();
        assertThat(JsonPath.<List<String>>read(read, "$.notes")).isEmpty();
        ok(plan(boss, PROFILE, null));
        String page = ok(get(boss, "/api/places?projectId=" + site)), p = "$.lines[0].points";
        assertThat(num(page, p + "[0].ground")).isEqualByComparingTo("101.3");
        assertThat(num(page, p + "[1].pipe")).isEqualByComparingTo("99.85");
        assertThat(num(page, p + "[1].depth")).isEqualByComparingTo("1.55");
        assertThat(num(page, p + "[2].diameter")).isEqualByComparingTo("160");
        assertThat(JsonPath.<Object>read(page, p + "[0].lat")).as("a level is not a position").isNull();
        ok(plan(boss, "P1;500\\nP2;560\\nP3;620\\nP4;700", 0));
        assertThat(num(ok(get(boss, "/api/places?projectId=" + site)), p + "[1].depth")).as("points without any level: the levels known stay").isEqualByComparingTo("1.55");
        ok(plan(boss, "Point;PK;TN\\nP1;500;\\nP2;560;\\nP3;620;", 1));
        assertThat(JsonPath.<List<Object>>read(ok(get(boss, "/api/places?projectId=" + site)), "$.lines[0].points[?(@.depth)]")).as("a column left empty takes them off").isEmpty();
        assertThat(read(member("CHEF_CHANTIER", site), PROFILE).statusCode()).as("who sends does not write the plan").isEqualTo(403);
        assertThat(plan(member("CHEF_CHANTIER", site), PROFILE, 2).statusCode()).isEqualTo(403);
        assertThat(plan(stranger(), PROFILE, 2).statusCode()).as("another company").isIn(403, 404);
    }

    @Test
    void groundMinusPipe_isTheDepth() {
        String boss = member("CHEF_PROJET", site);
        String read = ok(read(boss, "Point;PK;TN;FE;Prof\\nP1;0;101,30;100,00;1,32\\nP2;50;101,30;100,00;1,60"));
        assertThat(JsonPath.<List<String>>read(read, "$.problems")).containsExactly("Ligne 3 : TN − fil d'eau = 1,30, mais la profondeur écrite est 1,60.");
        refused(plan(boss, "Point;PK;TN;FE;Prof\\nP1;0;101,30;100,00;1,30\\nP2;50;101,30;100,00;1,60", null), 400, "LINE_POINTS");
    }

    @Test
    void nothingPasted_disappearsWithoutAWord() {
        String boss = member("CHEF_PROJET", site);
        String read = ok(read(boss, "Regard;Distance;Pente;TN\\nR1;0;0,5;50,2\\nR2;40;0,5;50,1"));
        assertThat(JsonPath.<List<String>>read(read, "$.problems")).isEmpty();
        assertThat(JsonPath.<List<String>>read(read, "$.notes")).containsExactly("Colonne non gardée : « Pente ».");
        assertThat(problems(boss, "P1;0;45,20;43,90\\nP2;50;45,00;43,70")).as("levels without titles are not taken for positions").first().asString().contains("ligne des titres");
        assertThat(problems(boss, "Point;PK;TN\\nP1;0;haut\\nP2;50;45")).containsExactly("Ligne 2 : « haut » n'est pas un nombre (TN).");
        assertThat(problems(boss, "Point;PK;Diamètre\\nP1;0;0,16\\nP2;50;160")).first().asString().contains("millimètres");
    }

    private List<String> problems(String who, String text) { return JsonPath.read(ok(read(who, text)), "$.problems"); }
    private HttpResponse<String> read(String who, String text) { return post(who, "/api/places/lines/read", "{\"text\":\"" + text + "\"}"); }
    private HttpResponse<String> plan(String who, String text, Integer version) {
        return put(who, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"T1\",\"text\":\"" + text + "\",\"version\":" + version + "}");
    }
}
