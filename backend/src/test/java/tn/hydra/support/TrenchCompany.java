package tn.hydra.support;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

/**
 * The line of the worked example (T378, T401): 100 m of trench, 96,00 m³, of which 20 m and 19,30 m³ in rock. Client: trench 10,000, rock 45,500. Subcontractor: trench 6,000, supplement for rock 20,250.
 * The rock is measured by « boss »; « other » writes the answer of the client. Invented data only.
 */
public abstract class TrenchCompany extends WebCompany {

    protected static final String PRICES = "/api/rock-prices";
    protected final UUID line = UUID.randomUUID(), rock = UUID.randomUUID();
    protected String boss, other;
    protected UUID chiefId, version, dig, hard, hardMetre, lump, market, contract, hisDig, hisRock;

    @BeforeEach
    void contracts() {
        boss = member("CONDUCTEUR", site);
        other = member("CHEF_PROJET", site);
        member("CHEF_CHANTIER", site);
        chiefId = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id join user_role r on r.user_id = u.id join role x on x.id = r.role_id where x.code = 'CHEF_CHANTIER' and m.project_id = ?", UUID.class, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        dig = article("3.1", "Fouille en tranchée", "m3", 900, "10");
        hard = article("3.2", "Fouille en rocher", "m3", 200, "45.5");
        hardMetre = article("3.3", "Plus-value rocher au mètre", "ml", 200, "30");
        lump = article("9.1", "Installation", "ff", 1, "1000");
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values (?, ?, ?, 'M-1', current_date - 60, ?) returning id", org, site, party("OTHER", "MO-1"), gerantId);
        contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Tranchée', ?, ?, ?) returning id", org, site, party("SUB", "ST-A"), gerantId);
        hisDig = his(1, "Fouille", dig, "6");
        hisRock = his(2, "Supplément rocher", hard, "20.25");
        ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"Conduite A\",\"text\":\"Point;PK;Profondeur;Diamètre\\nP1;500;1,30;160\\nP2;560;1,55;160\\nP3;600;1,675;160\",\"version\":null}"));
        ok(post(boss, "/api/places/rocks/measures", "{\"id\":\"" + rock + "\",\"lineId\":\"" + line + "\",\"from\":540,\"to\":560}"));
    }

    protected UUID article(String no, String name, String unit, int quantity, String price) {
        return id("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, ?, ?, ?, ?, ?, ?::numeric) returning article_id", org, version, no, quantity, name, unit, quantity, price);
    }

    protected UUID his(int position, String name, UUID article, String price) {
        return id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, article_id, created_by) values (?, ?, ?, ?, 'm3', 900, ?::numeric, ?, ?) returning id", org, contract, position, name, price, article, gerantId);
    }

    /** The foreman says it, the office accepts it: dug by the subcontractor. */
    protected void dug(int from, int to) {
        UUID e = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, asked_article_id) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), 'Conduite A', ?) returning id", org, site, chiefId, dig);
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, 'Tranchée', ?, ?, current_date, ?)", e, org, site, line, from, to, chiefId);
        ok(post(boss, "/api/places/stretches/" + e + "/accept", "{\"team\":\"" + contract + "\",\"lines\":[{\"articleId\":\"" + dig + "\",\"measure\":\"TRENCH\",\"quantity\":null}]}"));
    }

    protected static String say(UUID project, UUID book, UUID article, UUID dig, String way) {
        return "{\"projectId\":\"" + project + "\",\"book\":\"" + book + "\",\"articleId\":" + (article == null ? "null" : "\"" + article + "\"") + ",\"digArticleId\":" + (dig == null ? "null" : "\"" + dig + "\"") + ",\"way\":" + (way == null ? "null" : "\"" + way + "\"") + "}";
    }

    protected void client(UUID article, String way) { ok(put(gerant, PRICES, say(site, market, article, dig, way))); }

    protected String answerBody(boolean yes, String self) {
        return "{\"projectId\":\"" + site + "\",\"ids\":[\"" + rock + "\"],\"accepted\":" + yes + ",\"agent\":\"Agent du client\",\"reason\":" + (yes ? "null" : "\"Terrain dur\"") + ",\"self\":" + (self == null ? "null" : "\"" + self + "\"") + "}";
    }

    protected HttpResponse<String> send(String session, boolean yes, String self) { return form(session, "/api/places/rocks/answers", "answer", answerBody(yes, self), "paper", "image/png", 0); }

    protected void answer(boolean yes) { ok(send(other, yes, null)); }

    protected static BigDecimal figure(String json, String key, UUID id, String field) {
        Object v = JsonPath.<List<Object>>read(json, "$.lines[?(@." + key + " == '" + id + "')]." + field).getFirst();
        return v == null ? null : new BigDecimal(v.toString());
    }
}
