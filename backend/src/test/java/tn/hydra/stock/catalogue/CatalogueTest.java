package tn.hydra.stock.catalogue;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.ServerTest;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** T136 (docs/modules/stock/catalogue.md), through the real server. Invented data only. */
class CatalogueTest extends ServerTest {

    private static final String API = "/api/items", SETTINGS = "/api/item-settings/families";
    private final ObjectMapper json = new ObjectMapper();
    private List<Map<String, Object>> families;

    @BeforeEach
    void start() {
        company("SOC-A");
        families = JsonPath.read(ok(get(owner, SETTINGS)), "$");
    }

    @Test
    void anArticle_getsItsNameAndItsCode_andTheSameOneIsNotEnteredTwice() {
        String a = ok(post(owner, API, valve("100", "16")));
        assertThat(this.<String>at(a, "$.name")).isEqualTo("Robinet-vanne DN 100 PN 16 court (F4)");
        assertThat(this.<String>at(a, "$.code")).isEqualTo("RVA-100-01");
        assertThat(this.<String>at(a, "$.unit")).isEqualTo("U");
        assertThat(this.<Boolean>at(a, "$.toComplete")).isFalse();

        refused(post(owner, API, valve("100,0", "16")), 409, "ITEM_EXISTS");
        String look = ok(post(owner, API + "/preview", valve("100", "16")));
        assertThat(this.<String>at(look, "$.same.id")).isEqualTo(id(a));

        // Without its PN it is another article, to complete, and the first one is shown as perhaps the same.
        look = ok(post(owner, API + "/preview", valve("100", null)));
        assertThat(this.<Object>at(look, "$.same")).isNull();
        assertThat(this.<List<String>>at(look, "$.near[*].code")).containsExactly("RVA-100-01");
        assertThat(this.<List<String>>at(look, "$.missing")).containsExactly("PN");
        String b = ok(post(owner, API, valve("100", null)));
        assertThat(this.<String>at(b, "$.code")).isEqualTo("RVA-100-02");
        assertThat(this.<Boolean>at(b, "$.toComplete")).isTrue();
        assertThat(codes("?state=TO_COMPLETE")).containsExactly("RVA-100-02");
        refused(put(owner, API + "/" + id(b), with(valve("100", "16"), "version", at(b, "$.version"))), 409, "ITEM_EXISTS");
    }

    @Test
    void twoPeopleAtTheSameMoment_getTwoCodes_andNeverTheSameArticle() {
        List<CompletableFuture<HttpResponse<String>>> all = new ArrayList<>();
        for (String pn : List.of("6", "10", "16", "25", "16", "25")) all.add(CompletableFuture.supplyAsync(() -> post(owner, API, valve("80", pn))));
        List<Integer> statuses = all.stream().map(c -> c.join().statusCode()).sorted().toList();
        assertThat(statuses).containsExactly(200, 200, 200, 200, 409, 409);
        assertThat(codes("")).containsExactlyInAnyOrder("RVA-80-01", "RVA-80-02", "RVA-80-03", "RVA-80-04");
    }

    @Test
    void aCodeReplaced_stillFindsItsArticle_andIsNeverGivenAgain() {
        String a = ok(post(owner, API, valve("100", "16")));
        ok(put(owner, API + "/" + id(a) + "/code", "{\"code\":\"VANNE-A\"}"));
        assertThat(codes("?q=rva-100-01")).containsExactly("VANNE-A");
        assertThat(this.<List<String>>at(ok(get(owner, API + "/" + id(a))), "$.oldCodes")).containsExactly("RVA-100-01");
        String b = ok(post(owner, API, valve("100", "10")));
        assertThat(this.<String>at(b, "$.code")).isEqualTo("RVA-100-02");
        refused(put(owner, API + "/" + id(b) + "/code", "{\"code\":\"rva-100-01\"}"), 409, "ITEM_CODE_EXISTS");
        refused(post(owner, "/api/stock/items", "{\"code\":\"RVA-100-01\",\"name\":\"Autre\",\"uom\":\"U\"}"), 409, "ITEM_CODE_EXISTS");
        ok(put(owner, API + "/" + id(a) + "/code", "{\"code\":\"RVA-100-01\"}"));                                          // its own code of before

        // The size was wrong: the code of HYDRA follows, the old one still finds it.
        String c = ok(put(owner, API + "/" + id(b), with(valve("80", "10"), "version", at(ok(get(owner, API + "/" + id(b))), "$.version"))));
        assertThat(this.<String>at(c, "$.code")).isEqualTo("RVA-80-01");
        assertThat(codes("?q=RVA-100-02")).containsExactly("RVA-80-01");
    }

    @Test
    void anArticleOfBefore_getsAFamily_keepsItsCode_andItsOldNameStillFindsIt() {
        UUID old = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'V1', 'Vanne méplate cent', 'pièce', ?) returning id", org, gerant);
        assertThat(codes("?state=NO_FAMILY")).containsExactly("V1");
        refused(put(owner, API + "/" + old, valve("100", "16")), 409, "ITEM_CHANGED");
        String a = ok(put(owner, API + "/" + old, with(valve("100", "16"), "version", 0)));
        assertThat(this.<String>at(a, "$.code")).isEqualTo("V1");
        assertThat(this.<String>at(a, "$.unit")).isEqualTo("pièce");
        assertThat(codes("?q=meplate")).containsExactly("V1");
        assertThat(codes("?q=100 vanne court")).containsExactly("V1");
        assertThat(this.<List<String>>at(ok(get(owner, "/api/stock/items?q=méplate")), "$[*].code")).containsExactly("V1");
    }

    @Test
    void theUnit_doesNotChange_onceQuantitiesAreWritten() {
        String a = ok(post(owner, API, valve("100", "16")));
        a = ok(put(owner, API + "/" + id(a), with(with(valve("100", "16"), "unit", "pièce"), "version", at(a, "$.version"))));
        assertThat(this.<String>at(a, "$.unit")).isEqualTo("pièce");
        UUID need = id("insert into price_request (org_id, project_id, object, created_by) values (?, ?, 'Besoin', ?) returning id", org, site, gerant);
        jdbc.update("insert into price_request_line (org_id, request_id, position, item_id, quantity) values (?, ?, 1, ?, 5)", org, need, UUID.fromString(id(a)));
        refused(put(owner, API + "/" + id(a), with(with(valve("100", "16"), "unit", "kg"), "version", at(a, "$.version"))), 409, "ITEM_UNIT_USED");
        ok(put(owner, API + "/" + id(a), with(valve("100", "25"), "version", at(a, "$.version"))));                       // the rest may
    }

    @Test
    void anImposedBrand_asksWhy_andMakesAnotherArticle() {
        ok(post(owner, API, valve("100", "16")));
        refused(post(owner, API, with(valve("100", "16"), "brand", "Marque X")), 400, "ITEM_BRAND_REASON");
        String why = at(ok(get(owner, API + "/form")), "$.brandReasons[0].id");
        String b = ok(post(owner, API, with(with(valve("100", "16"), "brand", "Marque X"), "brandReasonId", why)));
        assertThat(this.<String>at(b, "$.name")).endsWith("marque Marque X");
        assertThat(this.<String>at(b, "$.brandReason")).contains("cahier des charges");
    }

    @Test
    void whoDoesWhat() {
        String a = ok(post(signIn(user("ACHAT")), API, valve("100", "16")));
        String keeper = signIn(user("MAGASIN"));
        assertThat(this.<String>at(ok(get(keeper, API + "/" + id(a))), "$.code")).isEqualTo("RVA-100-01");
        assertThat(this.<Object>at(ok(get(keeper, API + "/" + id(a))), "$.supplierNames")).isNull();
        ok(get(keeper, API + "/form"));
        refused(post(keeper, API, valve("200", "16")), 403, "FORBIDDEN");
        refused(post(keeper, "/api/stock/items", "{\"name\":\"Autre\",\"uom\":\"U\"}"), 403, "FORBIDDEN");
        refused(put(keeper, API + "/" + id(a) + "/active", "{\"active\":false}"), 403, "FORBIDDEN");
        refused(put(signIn(user("ACHAT")), SETTINGS + "/" + family("RVA").get("id"), body(family("RVA"))), 403, "FORBIDDEN");
        assertThat(get(signIn(user("HSE")), API).statusCode()).isEqualTo(403);

        String first = owner;
        company("SOC-B");
        assertThat(this.<Integer>at(ok(get(owner, API)), "$.total")).isZero();
        refused(get(owner, API + "/" + id(a)), 404, "ITEM_NOT_FOUND");
        refused(put(owner, SETTINGS + "/" + family("RVA").get("id"), body(family("RVA"))), 404, "FAMILY_NOT_FOUND");
        ok(get(first, API + "/" + id(a)));
    }

    @Test
    void aStoppedArticle_leavesTheList_andComesBack_unlessAnotherTookItsPlace() {
        String a = ok(post(owner, API, valve("100", "16")));
        ok(put(owner, API + "/" + id(a) + "/active", "{\"active\":false}"));
        assertThat(codes("")).isEmpty();
        assertThat(codes("?state=STOPPED")).containsExactly("RVA-100-01");
        ok(post(owner, API, valve("100", "16")));
        refused(put(owner, API + "/" + id(a) + "/active", "{\"active\":true}"), 409, "ITEM_EXISTS");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
    }

    @Test
    void theCompanyChangesItsFamily_andSeesWhatItTouchesFirst() {
        String a = ok(post(owner, API, valve("100", "16")));
        Map<String, Object> f = family("RVA");
        f.put("name", "Vanne à opercule");
        trait(f, "Corps").put("required", false);
        choices(f, "Corps").getFirst().put("label", "méplat (F4)");
        choices(f, "Corps").add(map("key", null, "label", "très long", "stopped", false));
        traits(f).add(map("id", null, "label", "Couleur", "kind", "TEXT", "before", "", "after", "", "choices", List.of(), "required", true, "identity", false, "mainSize", false, "inName", false, "stopped", false));

        String look = ok(post(owner, SETTINGS + "/" + f.get("id") + "/look", body(f)));
        assertThat(this.<Integer>at(look, "$.renamed")).isEqualTo(1);
        assertThat(this.<Integer>at(look, "$.nowToComplete")).isEqualTo(1);
        assertThat(this.<String>at(ok(get(owner, API + "/" + id(a))), "$.name")).as("a look writes nothing").startsWith("Robinet-vanne");

        ok(put(owner, SETTINGS + "/" + f.get("id"), body(f)));
        String now = ok(get(owner, API + "/" + id(a)));
        assertThat(this.<String>at(now, "$.name")).isEqualTo("Vanne à opercule DN 100 PN 16 méplat (F4)");
        assertThat(this.<String>at(now, "$.code")).isEqualTo("RVA-100-01");
        assertThat(this.<Boolean>at(now, "$.toComplete")).isTrue();
        refused(put(owner, SETTINGS + "/" + f.get("id"), body(f)), 409, "FAMILY_CHANGED");
        refused(post(owner, API, valve("100", "16")), 409, "ITEM_EXISTS");                                                // still recognised
        assertThat(ok(get(owner, "/api/history/ITEM_FAMILY?id=" + f.get("id")))).contains("Vanne à opercule");
    }

    @Test
    void aChangeThatMakesTwoArticlesOne_isRefused_andNothingMoves() {
        ok(post(owner, API, valve("100", "10")));
        ok(post(owner, API, valve("100", "16")));
        Map<String, Object> f = family("RVA");
        trait(f, "PN").put("identity", false);
        String look = ok(post(owner, SETTINGS + "/" + f.get("id") + "/look", body(f)));
        assertThat(this.<Integer>at(look, "$.clashCount")).isEqualTo(1);
        refused(put(owner, SETTINGS + "/" + f.get("id"), body(f)), 409, "FAMILY_CLASH");
        assertThat(jdbc.queryForObject("select version from item_family where id = ?::uuid", Integer.class, f.get("id"))).isZero();

        // Making it count, the other way, is free.
        f = family("RVA");
        trait(f, "Sens de fermeture").put("identity", true);
        ok(put(owner, SETTINGS + "/" + f.get("id"), body(f)));
        refused(post(owner, API, valve("100", "16")), 409, "ITEM_EXISTS");
    }

    @Test
    void aFamilyOfTheCompany_andWhatIsRefused() {
        Map<String, Object> f = map("prefix", "GEO", "name", "Géotextile", "unit", "m²", "named", true, "stopped", false, "version", null, "traits", new ArrayList<>(List.of(
                map("id", null, "label", "Grammage", "kind", "NUMBER", "before", "", "after", " g/m²", "choices", List.of(), "required", true, "identity", true, "mainSize", true, "inName", true, "stopped", false))));
        families = JsonPath.read(ok(post(owner, SETTINGS, body(f))), "$");
        refused(post(owner, SETTINGS, body(f)), 409, "FAMILY_TAKEN");
        Map<String, Object> geo = family("GEO");
        String a = ok(post(owner, API, item(geo, "Grammage", "300")));
        assertThat(this.<String>at(a, "$.name")).isEqualTo("Géotextile 300 g/m²");
        assertThat(this.<String>at(a, "$.code")).isEqualTo("GEO-300-01");

        List<Map<String, Object>> kept = new ArrayList<>(traits(geo));
        geo.put("traits", new ArrayList<>());
        refused(put(owner, SETTINGS + "/" + geo.get("id"), body(geo)), 400, "TRAIT_LEFT_OUT");
        geo.put("traits", kept);
        kept.getFirst().put("stopped", true);
        refused(put(owner, SETTINGS + "/" + geo.get("id"), body(geo)), 400, "FAMILY_NO_IDENTITY");
        kept.getFirst().put("stopped", false);
        geo.put("stopped", true);
        ok(put(owner, SETTINGS + "/" + geo.get("id"), body(geo)));
        refused(post(owner, API, item(geo, "Grammage", "200")), 400, "ITEM_FAMILY");
        ok(put(owner, API + "/" + id(a), with(item(geo, "Grammage", "350"), "version", at(a, "$.version"))));               // its articles are still corrected
        assertThat(this.<Boolean>at(ok(get(owner, API + "/" + id(a))), "$.active")).isTrue();
    }

    private String valve(String dn, String pn) { return pn == null ? item(family("RVA"), "DN", dn, "Corps", "court (F4)") : item(family("RVA"), "DN", dn, "PN", pn, "Corps", "court (F4)"); }

    private String item(Map<String, Object> f, String... said) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < said.length; i += 2) {
            String v = said[i + 1];
            Map<String, Object> t = trait(f, said[i]);
            values.put((String) t.get("id"), "CHOICE".equals(t.get("kind")) ? choices(f, said[i]).stream().filter(c -> v.equals(c.get("label"))).findFirst().orElseThrow().get("key") : v);
        }
        return body(map("familyId", f.get("id"), "traits", values));
    }

    private String with(String body, String key, Object value) {
        Map<String, Object> m = JsonPath.read(body, "$");
        m.put(key, value);
        return body(m);
    }

    /** A copy: a test may change it before sending it. */
    private Map<String, Object> family(String prefix) { return JsonPath.read(body(families.stream().filter(f -> prefix.equals(f.get("prefix"))).findFirst().orElseThrow()), "$"); }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> traits(Map<String, Object> f) { return (List<Map<String, Object>>) f.get("traits"); }

    private static Map<String, Object> trait(Map<String, Object> f, String label) { return traits(f).stream().filter(t -> label.equals(t.get("label"))).findFirst().orElseThrow(); }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> choices(Map<String, Object> f, String label) { return (List<Map<String, Object>>) trait(f, label).get("choices"); }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put((String) pairs[i], pairs[i + 1]);
        return m;
    }

    private String body(Object o) { return json.writeValueAsString(o); }

    private List<String> codes(String query) { return at(ok(get(owner, API + query.replace(" ", "%20"))), "$.items[*].code"); }

    private <T> T at(String body, String path) { return JsonPath.read(body, path); }

    private String id(String body) { return at(body, "$.id"); }
}
