package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T59, T114, T115 (docs/modules/field/feuille-du-jour.md, docs/modules/project/page-article.md): one sheet, read everywhere. Fake data only. */
class SiteDayTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID gerant, site, pipe, trench, contract;
    private String chef;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        pipe = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        trench = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        line(v, "101", "Pose PEHD", "ML", "400", "20", pipe);
        line(v, "102", "Tranchée", "M3", "900", "5", trench);
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerant);
        id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by, article_id) values (?, ?, 1, 'Pose PEHD', 'ml', 300, 12, ?, ?) returning id",
                org, contract, gerant, pipe);
        chef = member("CHEF_CHANTIER", site);
    }

    private void line(UUID version, String no, String name, String unit, String quantity, String price, UUID article) {
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], ?, ?::int, ?, ?, ?, ?::numeric, ?::numeric, ?)
                """, org, version, no, no, name, unit, unit, quantity, price, article);
    }

    private String sheet(UUID id, LocalDate day, Integer version, String lines, String works) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"day\":\"" + day + "\",\"version\":" + version + ",\"lines\":[" + lines + "],\"works\":[" + works + "]}";
    }

    private static String worked(String kind, String name, String quantity, String hours, UUID article) {
        return "{\"kind\":\"" + kind + "\",\"name\":\"" + name + "\",\"quantity\":" + quantity + ",\"hours\":" + hours + ",\"articleId\":" + (article == null ? null : "\"" + article + "\"")
                + (hours.equals("0") ? ",\"idleReason\":\"BREAKDOWN\"" : "") + "}";
    }

    private static String done(UUID id, UUID article, String quantity) {
        return "{\"id\":\"" + id + "\",\"articleId\":\"" + article + "\",\"quantity\":" + quantity + "}";
    }

    private HttpResponse<String> send(String who, String json, int photos) { return form(who, "/api/site-days", "sheet", json, "files", "image/png", photos); }

    @Test
    void oneSheet_sentTwice_isOneSheet_andOneQuantity() {
        UUID id = UUID.randomUUID(), work = UUID.randomUUID();
        String body = sheet(id, today, null, worked("PEOPLE", "Maçon", "4", "8", pipe) + "," + worked("MACHINE", "Pelle 1", "1", "6", trench) + "," + worked("MACHINE", "Camion", "1", "0", null),
                done(work, pipe, "120"));
        String first = ok(send(chef, body, 1));
        assertThat(JsonPath.<String>read(first, "$.said[0]")).isEqualTo("101 — Pose PEHD : 120 ML envoyés à vérifier. Déjà acceptés : 0 sur 400 ML.");
        ok(send(chef, body, 1));
        assertThat(jdbc.queryForObject("select count(*) from site_day_line where day_id = ?", Integer.class, id)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ?", Integer.class, org)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from site_media where org_id = ?", Integer.class, org)).isEqualTo(1);

        String list = ok(get(chef, "/api/site-days?projectId=" + site));
        assertThat(JsonPath.<Number>read(list, "$.peopleHours").doubleValue()).isEqualTo(32);
        assertThat(JsonPath.<Number>read(list, "$.machineHours").doubleValue()).isEqualTo(6);
        assertThat(JsonPath.<Integer>read(list, "$.items[0].idle")).isEqualTo(1);
        assertThat(JsonPath.<String>read(list, "$.items[0].articles")).isEqualTo("101, 102");
        assertThat(JsonPath.<List<String>>read(ok(get(chef, "/api/site-days/" + id)), "$.works[*].status")).containsExactly("PENDING");
        assertThat(get(chef, "/api/site-days/export").statusCode()).isEqualTo(200);

        String day = "/api/site-days/day?projectId=" + site + "&day=";
        String seen = ok(get(chef, day + today));
        assertThat(JsonPath.<Integer>read(seen, "$.photos.length()")).isEqualTo(1);
        assertThat(get(chef, JsonPath.read(seen, "$.photos[0].url")).statusCode()).isEqualTo(200);
        assertThat(JsonPath.<List<Object>>read(seen, "$.deliveries")).isEmpty();
        // Reading is its own right: safety reads the day of its chantier and its photos, and writes no sheet; a subcontractor reads nothing.
        String safety = member("HSE", site), subcontractor = member("SOUS_TRAITANT", site);
        assertThat(JsonPath.<Integer>read(ok(get(safety, day + today)), "$.photos.length()")).isEqualTo(1);
        assertThat(JsonPath.<Object>read(ok(get(safety, day + today)), "$.deliveries")).isNull();
        assertThat(get(safety, JsonPath.read(seen, "$.photos[0].url")).statusCode()).isEqualTo(200);
        assertThat(get(safety, "/api/site-days/start?projectId=" + site + "&day=" + today).statusCode()).isEqualTo(403);
        assertThat(get(subcontractor, day + today).statusCode()).isEqualTo(403);
        refused(get(member("HSE", project("PRJ-C", gerant)), JsonPath.read(seen, "$.photos[0].url")), 404, "PHOTO_NOT_FOUND");
        assertThat(JsonPath.<Object>read(ok(get(chef, day + today.minusDays(1))), "$.sheet")).isNull();
        refused(get(member("CHEF_CHANTIER", project("PRJ-B", gerant)), day + today), 404, "PROJECT_NOT_FOUND");

        // The next day: the names and the sheet before are there to copy.
        String start = ok(get(chef, "/api/site-days/start?projectId=" + site + "&day=" + today.plusDays(1)));
        assertThat(JsonPath.<Object>read(start, "$.today")).isNull();
        assertThat(JsonPath.<List<String>>read(start, "$.before.lines[*].name")).containsExactly("Maçon", "Pelle 1", "Camion");
        assertThat(JsonPath.<List<String>>read(start, "$.resources[*].name")).containsExactlyInAnyOrder("Maçon", "Pelle 1", "Camion");
    }

    @Test
    void oneSheetPerDay_changedByWhoWroteIt_orWhoChecks() {
        UUID id = UUID.randomUUID();
        ok(send(chef, sheet(id, today, null, worked("PEOPLE", "Maçon", "4", "8", null), ""), 0));
        String other = member("CHEF_CHANTIER", site);
        refused(send(other, sheet(UUID.randomUUID(), today, null, worked("PEOPLE", "Maçon", "2", "8", null), ""), 0), 409, "DAY_EXISTS");
        refused(send(other, sheet(id, today, 0, worked("PEOPLE", "Maçon", "2", "8", null), ""), 0), 403, "");
        ok(send(member("CONDUCTEUR", site), sheet(id, today, 0, worked("PEOPLE", "maçon", "5", "8", null), ""), 0));
        refused(send(chef, sheet(id, today, 0, worked("PEOPLE", "Maçon", "2", "8", null), ""), 0), 409, "DAY_CHANGED");
        assertThat(JsonPath.<Number>read(ok(get(chef, "/api/site-days/" + id)), "$.day.peopleHours").doubleValue()).isEqualTo(40);
        assertThat(jdbc.queryForObject("select count(*) from site_resource where org_id = ?", Integer.class, org)).isEqualTo(1);
        assertThat(JsonPath.<List<Object>>read(ok(get(chef, "/api/history/SITE_DAY?id=" + id)), "$..*")).isNotEmpty();
    }

    @Test
    void aBadSheet_isRefused_andAnotherSiteIsNotSeen() {
        refused(send(chef, sheet(UUID.randomUUID(), today.plusDays(1), null, worked("PEOPLE", "Maçon", "4", "8", null), ""), 0), 400, "DAY_INVALID");
        refused(send(chef, sheet(UUID.randomUUID(), today, null, "", ""), 0), 400, "DAY_EMPTY");
        refused(send(chef, sheet(UUID.randomUUID(), today, null, worked("PEOPLE", "Maçon", "4", "25", null), ""), 0), 400, "LINE_HOURS");
        refused(send(chef, sheet(UUID.randomUUID(), today, null, worked("MACHINE", "Pelle 1", "1", "0", null).replace(",\"idleReason\":\"BREAKDOWN\"", ""), ""), 0), 400, "LINE_IDLE");
        refused(send(chef, sheet(UUID.randomUUID(), today, null, worked("PEOPLE", "Maçon", "4", "8", UUID.randomUUID()), ""), 0), 400, "ARTICLE_UNKNOWN");
        assertThat(jdbc.queryForObject("select count(*) from site_day where org_id = ?", Integer.class, org)).isZero();
        UUID id = UUID.randomUUID();
        ok(send(chef, sheet(id, today, null, worked("PEOPLE", "Maçon", "4", "8", null), ""), 0));
        String elsewhere = member("CHEF_CHANTIER", project("PRJ-B", gerant));
        refused(get(elsewhere, "/api/site-days/" + id), 404, "DAY_NOT_FOUND");
        assertThat(JsonPath.<Integer>read(ok(get(elsewhere, "/api/site-days")), "$.total")).isZero();
        refused(get(member("COMPTABLE_EXT", site), "/api/site-days"), 403, "");
        refused(get(chef, "/api/site-days/resources"), 403, "");
        company("SOC-B");
        refused(get(signIn(user(null, true)), "/api/site-days/" + id), 404, "DAY_NOT_FOUND");
    }

    /** QT1 to QT4: accepted once on site, proposed in the client bill and in the attachement of the subcontractor who did it. */
    @Test
    void theQuantityOfTheSite_isProposed_neverTypedTwice() {
        UUID ours = UUID.randomUUID(), his = UUID.randomUUID();
        ok(send(chef, sheet(UUID.randomUUID(), today, null, worked("PEOPLE", "Maçon", "4", "8", pipe), done(ours, pipe, "50") + "," + done(his, pipe, "120")), 0));
        String boss = member("CONDUCTEUR", site), owner = signIn(gerant);
        String options = ok(get(boss, "/api/field-entries/" + his + "/options"));
        assertThat(JsonPath.<List<String>>read(options, "$.contracts[*].label")).containsExactly("ST-1");
        assertThat(JsonPath.<String>read(ok(get(boss, "/api/field-entries/" + his)), "$.entry.askedArticleKey")).isEqualTo(pipe.toString());
        refused(post(boss, "/api/field-entries/" + his + "/accept", "{\"work\":{\"articleKey\":\"" + trench + "\",\"quantity\":120,\"contractId\":\"" + contract + "\"}}"), 400, "CONTRACT_UNKNOWN");
        ok(post(boss, "/api/field-entries/" + his + "/accept", "{\"work\":{\"articleKey\":\"" + pipe + "\",\"quantity\":120,\"contractId\":\"" + contract + "\"}}"));
        ok(post(boss, "/api/field-entries/" + ours + "/accept", "{\"work\":{\"articleKey\":\"" + pipe + "\",\"quantity\":50}}"));
        assertThat(JsonPath.<String>read(ok(get(boss, "/api/field-entries/" + his)), "$.entry.madeBy")).isEqualTo("ST-1");

        String att = ok(post(owner, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today, "[]"));
        assertThat(JsonPath.<Number>read(att, "$.lines[0].onSite").doubleValue()).isEqualTo(120);
        assertThat(JsonPath.<Number>read(att, "$.lines[0].unnamed").doubleValue()).isEqualTo(50);
        String before = ok(post(owner, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today.minusDays(1), "[]"));
        assertThat(JsonPath.<Object>read(before, "$.lines[0].onSite")).isNull();

        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID market = id("insert into mkt_market (org_id, project_id, party_id, reference, vat_rate, retention_rate, retention_base, rs_rate, vat_withholding_rate, advance_amount, advance_recovery_rate, created_by)"
                + " values (?, ?, ?, 'M-1', 19, 10, 'TTC', 1, 25, 0, 0, ?) returning id", org, site, client, gerant);
        String bill = ok(post(owner, "/api/markets/" + market + "/decomptes/preview?end=" + today, "[]"));
        assertThat(JsonPath.<List<Number>>read(bill, "$.lines[?(@.articleNo == '101')].onSite").getFirst().doubleValue()).isEqualTo(170);
        assertThat(JsonPath.<List<Object>>read(bill, "$.lines[?(@.articleNo == '102')].onSite")).containsOnlyNulls();
    }

    /** PA1 to PA9: one page, each part with the right of its own page. */
    @Test
    void theArticlePage_saysEverything_toWhoMaySee() {
        UUID work = UUID.randomUUID();
        ok(send(chef, sheet(UUID.randomUUID(), today, null, worked("PEOPLE", "Maçon", "4", "8", pipe) + "," + worked("MACHINE", "Pelle 1", "1", "6", pipe), done(work, pipe, "100")), 0));
        String page = "/api/projects/" + site + "/articles/" + pipe;
        assertThat(JsonPath.<Number>read(ok(get(chef, page)), "$.laid.waiting").doubleValue()).isEqualTo(100);
        String owner = signIn(gerant);
        ok(post(owner, "/api/field-entries/" + work + "/accept", "{\"work\":{\"articleKey\":\"" + pipe + "\",\"quantity\":100,\"contractId\":\"" + contract + "\"}}"));
        String mason = JsonPath.<List<String>>read(ok(get(owner, "/api/site-days/resources")), "$[?(@.name == 'Maçon')].id").getFirst();
        ok(put(owner, "/api/site-days/resources/" + mason, "{\"name\":\"Maçon\",\"hourCost\":7.5,\"archived\":false}"));
        // A new cost from tomorrow is refused; a cost of the past does not change the hours after the next one.
        refused(put(owner, "/api/site-days/resources/" + mason, "{\"name\":\"Maçon\",\"hourCost\":9,\"from\":\"" + today.plusDays(1) + "\",\"archived\":false}"), 400, "RESOURCE_COST_DAY");
        ok(put(owner, "/api/site-days/resources/" + mason, "{\"name\":\"Maçon\",\"hourCost\":5,\"from\":\"" + today.minusDays(30) + "\",\"archived\":false}"));
        assertThat(JsonPath.<List<Double>>read(ok(get(owner, "/api/site-days/resources")), "$[?(@.name == 'Maçon')].hourCost")).containsExactly(7.5);
        assertThat(jdbc.queryForObject("select hydra_hour_cost(?, ?::uuid, ?) = 5 and hydra_hour_cost(?, ?::uuid, ?) = 5", Boolean.class,
                org, mason, java.sql.Date.valueOf(today.minusDays(1)), org, mason, java.sql.Date.valueOf(today.minusDays(90)))).isTrue();
        UUID attachment = id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, 1, ?, ?) returning id",
                org, contract, today, gerant);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) select ?, ?, id, 100 from sub_contract_line where contract_id = ?", org, attachment, contract);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerant, attachment);

        String all = ok(get(owner, page));
        assertThat(JsonPath.<Number>read(all, "$.head.amount").doubleValue()).isEqualTo(8000);
        assertThat(JsonPath.<Number>read(all, "$.laid.quantity").doubleValue()).isEqualTo(100);
        assertThat(JsonPath.<List<String>>read(all, "$.laid.teams[*].name")).containsExactly("ST-1");
        assertThat(JsonPath.<Number>read(all, "$.time.peopleHours").doubleValue()).isEqualTo(32);
        assertThat(JsonPath.<Number>read(all, "$.time.perUnit").doubleValue()).isEqualTo(0.32);
        assertThat(JsonPath.<Number>read(all, "$.time.amount").doubleValue()).isEqualTo(240);
        assertThat(JsonPath.<Integer>read(all, "$.time.withoutCost")).isEqualTo(1);
        assertThat(JsonPath.<Number>read(all, "$.contracts[0].done").doubleValue()).isEqualTo(100);
        assertThat(JsonPath.<List<String>>read(all, "$.cost.natures[*].label")).containsExactly("Sous-traitance");
        double cost = JsonPath.<Number>read(all, "$.cost.cost").doubleValue();
        assertThat(cost).isPositive();
        assertThat(JsonPath.<Number>read(all, "$.cost.perUnit").doubleValue()).isEqualTo(Math.round(cost * 10) / 1000.0);
        assertThat(JsonPath.<Object>read(all, "$.billed")).isNull();

        String site1 = ok(get(chef, page));
        for (String part : List.of("billed", "cost", "contracts", "result")) assertThat(JsonPath.<Object>read(site1, "$." + part)).as(part).isNull();
        assertThat(JsonPath.<Object>read(site1, "$.head.unitPrice")).isNull();
        assertThat(JsonPath.<Object>read(site1, "$.time.amount")).isNull();
        assertThat(JsonPath.<Number>read(site1, "$.time.peopleHours").doubleValue()).isEqualTo(32);
        refused(get(member("CHEF_CHANTIER", project("PRJ-B", gerant)), page), 409, "PROJECT_NOT_FOUND");
        refused(get(owner, "/api/projects/" + site + "/articles/" + UUID.randomUUID()), 404, "ARTICLE_NOT_FOUND");
    }
}
