package tn.hydra.letter;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T95 (docs/modules/letter/spec.md): the register through the real server. Fake data only. */
class LetterTest extends ServerTest {

    private static final String API = "/api/letters";

    private final LocalDate today = LetterWords.today();
    private final int year = today.getYear();
    @org.springframework.beans.factory.annotation.Autowired private LetterPdf pdf;
    @org.springframework.beans.factory.annotation.Autowired private tn.hydra.user.AppUserRepository users;
    private UUID site;
    private String owner, market;

    @BeforeEach
    void market() {
        UUID gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose PEHD DN110', 'ML', 1000, 100)", org, v);
        owner = signIn(gerant);
        market = "/api/markets/" + at(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":10}"), "$.id");
    }

    /** T346: « Entreprise » promises these mentions on the papers: they are on the letter. */
    @Test
    void theHeadOfTheLetter_carriesTheIdentityOfTheCompany() throws Exception {
        jdbc.update("update company_profile set forme_juridique = 'SARL', capital = 100000, rne = 'RNE-1', telephone = '00000000', email = 'bureau@soc-a.test' where org_id = ?", org);
        if (jdbc.queryForObject("select count(*) from company_profile where org_id = ?", Integer.class, org) == 0)
            jdbc.update("insert into company_profile (org_id, raison_sociale, forme_juridique, capital, rne, telephone, email) values (?, 'SOC-A', 'SARL', 100000, 'RNE-1', '00000000', 'bureau@soc-a.test')", org);
        String id = UUID.randomUUID().toString();
        ok(create(owner, id, "OUT", today, null, "Texte", null, null, null));
        tn.hydra.user.AppUser me = users.findById(jdbc.queryForObject("select created_by from let_letter where id = ?::uuid", UUID.class, id)).orElseThrow();
        String text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(pdf.of(me, UUID.fromString(id)))).getTextFromPage(1).replaceAll("\\s+", " ");
        assertThat(text).contains("SARL au capital de 100 000 TND", "RNE RNE-1", "Tél. 00000000", "bureau@soc-a.test");
    }

    /** Written, numbered, stamped, answered; the stop it asks for follows by itself. */
    @Test
    void aRequestForAStop_fromTheModelToTheAnswer() {
        String causes = ok(get(owner, "/api/stops/options")), stop = UUID.randomUUID().toString();
        String rain = JsonPath.<List<String>>read(causes, "$.causes[?(@.label == 'Pluie')].id").getFirst();
        ok(form(owner, "/api/stops", "stop", "{\"id\":\"" + stop + "\",\"projectId\":\"" + site + "\",\"causeId\":\"" + rain + "\",\"startedOn\":\"" + today.minusDays(4) + "\",\"rainMm\":18.5,\"version\":0}", "files", "image/png", 1));

        String d = ok(post(owner, API + "/prepare", "{\"code\":\"STOP\",\"stopId\":\"" + stop + "\"}"));
        assertThat(JsonPath.<String>read(d, "$.partyName")).isEqualTo("MO-A");
        assertThat(JsonPath.<String>read(d, "$.body")).contains("marché M-1", "« PRJ-A »", "Cause : Pluie. Pluie relevée : 18,5 mm.", "[à compléter : lieu]");
        String id = UUID.randomUUID().toString(), body = "Travaux arrêtés [à compléter : lieu]";
        ok(create(owner, id, "OUT", today.minusDays(3), null, body, 10, null, stop));
        ok(create(owner, id, "OUT", today.minusDays(3), null, body, 10, null, stop));                                                         // sent twice: one letter
        assertThat(JsonPath.<Integer>read(ok(get(owner, API)), "$.total")).isEqualTo(1);
        refused(post(owner, API + "/" + id + "/issue?version=0", ""), 409, "LETTER_HOLE");
        refused(stamp(owner, id, today, 0, 1), 409, "LETTER_NOT_ISSUED");
        ok(put(owner, API + "/" + id, json(id, "OUT", today.minusDays(3), null, "Travaux arrêtés PK 1", 10, null, stop, 0)));
        HttpResponse<String> issued = post(owner, API + "/" + id + "/issue?version=1", "");
        assertThat(JsonPath.<String>read(ok(issued), "$.number")).isEqualTo("COU-" + year(today.minusDays(3)) + "-0001");
        assertThat(JsonPath.<String>read(issued.body(), "$.state")).isEqualTo("TO_PROVE");
        assertThat(home("LETTER_CHASE")).containsExactly(1);
        refused(put(owner, API + "/" + id, json(id, "OUT", today, null, "Autre texte", 10, null, stop, 2)), 409, "LETTER_NUMBERED");
        assertThatThrownBy(() -> jdbc.update("update let_letter set body = 'x' where id = ?::uuid", id)).hasMessageContaining("LETTER_NUMBERED");
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/stops/" + stop)), "$.state")).isEqualTo("TO_REQUEST");

        refused(stamp(owner, id, today.minusDays(1), 2, 0), 400, "FILE_REQUIRED");
        refused(stamp(owner, id, today.minusDays(9), 2, 1), 400, "LETTER_STAMP_BEFORE");
        String proven = ok(stamp(owner, id, today.minusDays(1), 2, 1));
        assertThat(JsonPath.<String>read(proven, "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(proven, "$.due")).isEqualTo(today.plusDays(9).toString());
        String asked = ok(get(owner, "/api/stops/" + stop));
        assertThat(JsonPath.<String>read(asked, "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(asked, "$.requestedOn")).isEqualTo(today.minusDays(1).toString());
        assertThat(JsonPath.<String>read(asked, "$.requestRef")).startsWith("COU-");
        assertThat(JsonPath.<Object>read(asked, "$.proof")).as("the stamped letter proves the request").isNull();
        assertThat(home("LETTER_CHASE")).isEmpty();

        String answer = UUID.randomUUID().toString();
        String in = ok(create(owner, answer, "IN", today, today, null, null, id, null));
        assertThat(JsonPath.<String>read(in, "$.number")).isEqualTo("ARR-" + year + "-0001");
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + id)), "$.state")).isEqualTo("DONE");
        assertThat(ok(get(owner, API + "/" + id + "/pdf"))).startsWith("%PDF");
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, "/api/history/LETTER?id=" + id)), "$[*]")).isNotEmpty();
    }

    /** LR8: a cancelled letter asks nothing any more; another stamped letter takes its place; an answered stop keeps its story. LR6: a finished stop is written with its last day. */
    @Test
    void aCancelledLetter_isNoLongerARequest() {
        String cause = JsonPath.<List<String>>read(ok(get(owner, "/api/stops/options")), "$.causes[?(@.label == 'Ordre du client')].id").getFirst(), stop = UUID.randomUUID().toString();
        ok(form(owner, "/api/stops", "stop", "{\"id\":\"" + stop + "\",\"projectId\":\"" + site + "\",\"causeId\":\"" + cause + "\",\"startedOn\":\"" + today.minusDays(9) + "\",\"endedOn\":\"" + today.minusDays(6)
                + "\",\"version\":0}", "files", "image/png", 1));
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/prepare", "{\"code\":\"STOP\",\"stopId\":\"" + stop + "\"}")), "$.body"))
                .contains("les travaux ont été arrêtés du " + LetterWords.day(today.minusDays(9)) + " au " + LetterWords.day(today.minusDays(6)) + " (4 jours)");
        String first = stamped(stop, today.minusDays(3)), second = stamped(stop, today.minusDays(1));
        String s = ok(get(owner, "/api/stops/" + stop));
        assertThat(JsonPath.<String>read(s, "$.requestedOn")).isEqualTo(today.minusDays(3).toString());
        String why = "{\"text\":\"Mauvais texte\",\"version\":2}";
        ok(post(owner, API + "/" + first + "/cancel", why));
        s = ok(get(owner, "/api/stops/" + stop));
        assertThat(JsonPath.<String>read(s, "$.requestedOn")).as("the second letter").isEqualTo(today.minusDays(1).toString());
        assertThat(JsonPath.<String>read(s, "$.requestRef")).endsWith(today.minusDays(3).getYear() == today.minusDays(1).getYear() ? "-0002" : "-0001");   // LR: the numbers start again each year
        assertThat(JsonPath.<List<String>>read(s, "$.files[*].kind")).containsExactly("PROOF", "REQUEST");
        ok(post(owner, API + "/" + second + "/cancel", why));
        s = ok(get(owner, "/api/stops/" + stop));
        assertThat(JsonPath.<String>read(s, "$.state")).isEqualTo("TO_REQUEST");
        assertThat(JsonPath.<Object>read(s, "$.requestRef")).isNull();
        assertThat(JsonPath.<List<String>>read(s, "$.files[*].kind")).containsExactly("PROOF");

        String third = stamped(stop, today);
        int version = JsonPath.read(ok(get(owner, "/api/stops/" + stop)), "$.version");
        ok(form(owner, "/api/stops/" + stop + "/refuse", "answer", "{\"on\":\"" + today + "\",\"text\":\"Non\",\"version\":" + version + "}", "file", "image/png", 0));
        ok(post(owner, API + "/" + third + "/cancel", why));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/stops/" + stop)), "$.state")).isEqualTo("REFUSED");
    }

    private String stamped(String stop, LocalDate on) {
        String id = UUID.randomUUID().toString();
        ok(create(owner, id, "OUT", on, null, "Nous demandons l'arrêt", 10, null, stop));
        ok(post(owner, API + "/" + id + "/issue?version=0", ""));
        ok(stamp(owner, id, on, 1, 1));
        return id;
    }

    /** LR8: the company that blocks a request without proof also blocks its letter. */
    @Test
    void aRequestWithoutProof_followsTheRuleOfTheCompany() {
        String causes = ok(get(owner, "/api/stops/options")), stop = UUID.randomUUID().toString(), id = UUID.randomUUID().toString();
        String cause = JsonPath.<List<String>>read(causes, "$.causes[?(@.label == 'Ordre du client')].id").getFirst();
        ok(form(owner, "/api/stops", "stop", "{\"id\":\"" + stop + "\",\"projectId\":\"" + site + "\",\"causeId\":\"" + cause + "\",\"startedOn\":\"" + today + "\",\"version\":0}", "files", "image/png", 0));
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/prepare", "{\"code\":\"STOP\",\"stopId\":\"" + stop + "\"}")), "$.warning")).contains("Aucune preuve");
        ok(create(owner, id, "OUT", today, null, "Nous demandons l'arrêt", 10, null, stop));
        ok(put(owner, "/api/stops/settings", "{\"requestDays\":15,\"answerDays\":10,\"reserveDays\":15,\"warnDays\":30,\"urgentDays\":15,\"proofMode\":\"BLOCK\",\"penaltyRate\":1,\"penaltyCap\":5,\"startRule\":\"DAY_AFTER\",\"version\":0}"));
        refused(post(owner, API + "/" + id + "/issue?version=0", ""), 409, "STOP_NO_PROOF");
        ok(form(owner, "/api/stops/" + stop + "/files?kind=PROOF", "x", null, "file", "image/png", 1));
        ok(post(owner, API + "/" + id + "/issue?version=0", ""));
    }

    /** LR8: the stamped letter of reserves is written on the service order. */
    @Test
    void reserves_followTheServiceOrder() {
        String os = at(form(owner, market + "/orders", "order", "{\"kind\":\"START\",\"paper\":\"OS\",\"number\":\"01\",\"datedOn\":\"" + today.minusDays(5) + "\",\"receivedOn\":\"" + today.minusDays(5)
                + "\",\"effectiveOn\":\"" + today.minusDays(5) + "\"}", "file", "image/png", 0), "$.id");
        String d = ok(post(owner, API + "/prepare", "{\"code\":\"RESERVES\",\"orderId\":\"" + os + "\"}"));
        assertThat(JsonPath.<String>read(d, "$.subject")).isEqualTo("Réserves sur l'ordre de service n° 01 du " + LetterWords.day(today.minusDays(5)));
        String id = UUID.randomUUID().toString();
        ok(create(owner, id, "OUT", today.minusDays(2), null, "Nos réserves", 15, null, null, os));
        ok(post(owner, API + "/" + id + "/issue?version=0", ""));
        ok(stamp(owner, id, today.minusDays(1), 1, 1));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, market + "/delay")), "$.orders[*].reservedOn")).containsExactly(today.minusDays(1).toString());
        ok(post(owner, API + "/" + id + "/cancel", "{\"text\":\"Réserves retirées\",\"version\":2}"));
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, market + "/delay")), "$.orders[*].reservedOn")).containsExactly((Object) null);
    }

    /** LR1, LR9: the register follows the one the company keeps on paper; a cancelled letter keeps its number. */
    @Test
    void theNumbers() {
        String rules = "{\"prefix\":\"%s\",\"inPrefix\":\"ARR\",\"numberStyle\":\"NUMBER_YEAR\",\"stampDays\":3,\"answerDays\":15,\"signatory\":\"La gérance\",\"next\":%d,\"version\":%d}";
        refused(put(owner, API + "/settings", rules.formatted("c o", 21, 0)), 400, "LETTER_PREFIX");
        ok(put(owner, API + "/settings", rules.formatted("COU", 21, 0)));
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/options")), "$.settings.example")).isEqualTo("021/" + year);
        String first = letter(owner, today), second = letter(owner, today);
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/" + first + "/issue?version=0", "")), "$.number")).isEqualTo("021/" + year);
        ok(post(owner, API + "/" + first + "/cancel", "{\"text\":\"Mauvais destinataire\",\"version\":1}"));
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/" + second + "/issue?version=0", "")), "$.number")).isEqualTo("022/" + year);
        refused(put(owner, API + "/settings", rules.formatted("COU", 5, 1)), 400, "LETTER_NEXT");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API + "?state=CANCELLED")), "$.items[*].number")).containsExactly("021/" + year);
        refused(post(owner, API + "/" + first + "/issue?version=2", ""), 409, "LETTER_CANCELLED");
        ok(post(owner, API + "/" + second + "/close", "{\"text\":\"Réglé par téléphone\",\"version\":1}"));
        assertThat(JsonPath.<String>read(ok(get(owner, API + "/" + second)), "$.state")).isEqualTo("DONE");
    }

    /** LR6: the company changes a model; the letters already written keep their text. */
    @Test
    void theModels() {
        String all = ok(get(owner, API + "/options"));
        String id = JsonPath.<List<String>>read(all, "$.models[?(@.code == 'ADVANCE')].id").getFirst();
        ok(put(owner, API + "/models/" + id, "{\"label\":\"Avance\",\"subject\":\"Avance {marché}\",\"body\":\"Pour {chantier}.\",\"answerDays\":20,\"active\":true}"));
        String d = ok(post(owner, API + "/prepare", "{\"modelId\":\"" + id + "\",\"projectId\":\"" + site + "\"}"));
        assertThat(JsonPath.<String>read(d, "$.subject")).isEqualTo("Avance M-1");
        assertThat(JsonPath.<String>read(d, "$.body")).isEqualTo("Pour PRJ-A.");
        refused(post(owner, API + "/models", "{\"label\":\"avance\",\"subject\":\"xx\",\"body\":\"yy\",\"answerDays\":null,\"active\":true}"), 409, "LETTER_MODEL_EXISTS");
        ok(post(owner, API + "/models", "{\"label\":\"Convocation\",\"subject\":\"Réunion\",\"body\":\"Réunion le…\",\"answerDays\":null,\"active\":true}"));
    }

    @Test
    void whoReadsAndWhoWrites_andAnotherCompany() {
        String id = letter(owner, today);
        String office = member("BUREAU", site), engineer = member("INGENIEUR", site), foreman = member("CHEF_CHANTIER", site);
        assertThat(JsonPath.<Integer>read(ok(get(office, API)), "$.total")).isEqualTo(1);
        ok(post(office, API + "/" + id + "/issue?version=0", ""));
        assertThat(JsonPath.<Boolean>read(ok(get(engineer, API + "/" + id)), "$.canWrite")).isFalse();
        assertThat(post(engineer, API + "/" + id + "/cancel", "{\"text\":\"Non non\",\"version\":1}").statusCode()).isEqualTo(403);
        assertThat(get(foreman, API).statusCode()).isEqualTo(403);
        assertThat(put(office, API + "/settings", "{\"prefix\":\"X\",\"stampDays\":3,\"answerDays\":3,\"next\":1,\"version\":0}").statusCode()).isEqualTo(403);
        String elsewhere = member("INGENIEUR", project("PRJ-B", user(null, true)));
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, API)), "$.total")).isZero();
        assertThat(get(elsewhere, API + "/" + id).statusCode()).isEqualTo(404);
        String other = signIn(company("SOC-B"));
        assertThat(get(other, API + "/" + id).statusCode()).isEqualTo(404);
        assertThat(JsonPath.<Integer>read(ok(get(other, API)), "$.total")).isZero();
    }

    private static int year(LocalDate d) { return d.getYear(); }

    private String letter(String who, LocalDate day) {
        String id = UUID.randomUUID().toString();
        ok(create(who, id, "OUT", day, null, "Bonjour", null, null, null));
        return id;
    }

    private HttpResponse<String> create(String who, String id, String direction, LocalDate day, LocalDate received, String body, Integer days, String replyTo, String stop) {
        return form(who, API, "letter", json(id, direction, day, received, body, days, replyTo, stop, 0), "files", "image/png", 0);
    }

    private HttpResponse<String> create(String who, String id, String direction, LocalDate day, LocalDate received, String body, Integer days, String replyTo, String stop, String order) {
        return form(who, API, "letter", json(id, direction, day, received, body, days, replyTo, stop, 0).replace("\"version\"", "\"orderId\":\"" + order + "\",\"version\""), "files", "image/png", 0);
    }

    private String json(String id, String direction, LocalDate day, LocalDate received, String body, Integer days, String replyTo, String stop, int version) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"direction\":\"" + direction + "\",\"datedOn\":\"" + day + "\",\"partyName\":\"MO-A\",\"subject\":\"Objet du courrier\",\"channel\":\"HAND\""
                + ",\"body\":" + text(body) + ",\"receivedOn\":" + text(received) + ",\"answerDays\":" + days + ",\"replyToId\":" + text(replyTo) + ",\"stopId\":" + text(stop) + ",\"version\":" + version + "}";
    }

    private static String text(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private HttpResponse<String> stamp(String who, String id, LocalDate on, int version, int files) {
        return form(who, API + "/" + id + "/stamp", "stamp", "{\"on\":\"" + on + "\",\"version\":" + version + "}", "file", "image/png", files);
    }

    private List<Integer> home(String code) { return JsonPath.read(ok(get(owner, "/api/home")), "$.lines[?(@.code == '" + code + "')].count"); }
}
