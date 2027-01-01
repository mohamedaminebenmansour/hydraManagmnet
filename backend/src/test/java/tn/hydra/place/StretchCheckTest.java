package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T379 (docs/modules/line/verifier.md): a stretch said by the site, all its articles, one decision. The line of the worked example. Invented data only. */
class StretchCheckTest extends WebCompany {

    private static final String AT = "/api/places/stretches/";
    private final UUID line = UUID.randomUUID();
    private String boss, chief;
    private UUID chiefId, version, dig, fill, sand, pipe;

    @BeforeEach
    void line() {
        boss = member("CONDUCTEUR", site);
        chief = member("CHEF_CHANTIER", site);
        chiefId = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id join user_role r on r.user_id = u.id join role x on x.id = r.role_id where x.code = 'CHEF_CHANTIER' and m.project_id = ?", UUID.class, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        dig = article("3.1", "Fouille en tranchée", "m3", 900);
        fill = article("3.2", "Remblai", "m3", 800);
        sand = article("3.3", "Lit de sable", "m³", 300);
        pipe = article("4.1", "Conduite DE 160", "ml", 900);
        ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"Conduite A\",\"text\":\"Point;PK;Profondeur;Diamètre\\nP1;500;1,30;160\\nP2;560;1,55;160\\nP3;600;1,675;160\",\"version\":null}"));
        ok(post(boss, "/api/places/rocks/measures", "{\"id\":\"" + UUID.randomUUID() + "\",\"lineId\":\"" + line + "\",\"from\":540,\"to\":560}"));
    }

    private UUID article(String no, String name, String unit, int quantity) {
        return id("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, ?, ?, ?, ?, ?, 10) returning article_id", org, version, no, quantity, name, unit, quantity);
    }

    /** What the phone of the foreman writes: an entry and its stretch. */
    private UUID said(UUID author, UUID article, Integer quantity, String unit, String step, int from, int to, UUID corrects) { return said(author, article, quantity, unit, step, from, to, corrects, "Conduite A"); }

    private UUID said(UUID author, UUID article, Integer quantity, String unit, String step, int from, int to, UUID corrects, String note) {
        UUID e = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, quantity, uom, asked_article_id, corrects_id) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), ?, ?, ?, ?, ?) returning id", org, site, author, note, quantity, unit, article, corrects);
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, ?, ?, ?, current_date, ?)", e, org, site, line, step, from, to, author);
        return e;
    }

    private static String line(UUID article, String measure, String quantity) { return "{\"articleId\":\"" + article + "\",\"measure\":\"" + measure + "\",\"quantity\":" + quantity + "}"; }

    private static String ask(String more, String... lines) { return "{\"lines\":[" + String.join(",", lines) + "]" + more + "}"; }

    private String look(String who, UUID entry, String body) { return ok(post(who, AT + entry + "/look", body)); }

    private static BigDecimal of(String json, UUID article, String field) {
        Object v = JsonPath.<List<Object>>read(json, "$.rows[?(@.articleId == '" + article + "')]." + field).getFirst();
        return v == null ? null : new BigDecimal(v.toString());
    }

    private Map<String, BigDecimal> done() {
        Map<String, BigDecimal> out = new java.util.TreeMap<>();
        jdbc.query("select article_label, sum(done_quantity) from site_work_done where project_id = ? group by 1", rs -> { out.put(rs.getString(1).substring(0, 3), rs.getBigDecimal(2).stripTrailingZeros()); }, site);
        return out;
    }

    private static BigDecimal n(String v) { return new BigDecimal(v).stripTrailingZeros(); }

    @Test
    void allItsArticles_atOnce_andHydraRemembersThem() {
        UUID first = said(chiefId, dig, null, null, "Tranchée", 500, 560, null);
        String s = look(boss, first, "{}");
        assertThat(of(s, dig, "quantity")).as("all the trench, rock included: 0,60 × (1,40 + 1,65) / 2 × 60").isEqualByComparingTo("54.90");
        assertThat(num(s, "$.rock.metres")).isEqualByComparingTo("20");
        assertThat(JsonPath.<List<String>>read(s, "$.kinds[*].key")).as("the rock has its own door").containsExactly("TRENCH", "PIPE", "SAND", "FILL");
        s = look(boss, first, ask("", line(dig, "TRENCH", "null"), line(fill, "FILL", "null"), line(sand, "SAND", "null")));
        assertThat(of(s, dig, "quantity")).isEqualByComparingTo("54.90");
        assertThat(of(s, fill, "quantity")).as("54,90 - 1,21 - 3,92").isEqualByComparingTo("49.78");
        assertThat(of(s, sand, "quantity")).isEqualByComparingTo("3.92");
        assertThat(JsonPath.<List<Object>>read(s, "$.controls")).isEmpty();
        assertThat(s).doesNotContain("amount", "price");

        UUID then = said(chiefId, dig, null, null, "Tranchée", 560, 600, null);
        String next = ok(post(boss, AT + first + "/accept", ask("", line(dig, "TRENCH", "null"), line(fill, "FILL", "null"), line(sand, "SAND", "null"))));
        assertThat(text(next, "$.next")).isEqualTo(then.toString());
        assertThat(done()).isEqualTo(Map.of("3.1", n("54.9"), "3.2", n("49.78"), "3.3", n("3.92")));
        assertThat(jdbc.queryForList("select distinct author_id from site_entry where id = ? or beside_id = ?", UUID.class, first, first)).as("the site said it, not who accepts").containsExactly(chiefId);

        // the second stretch: nothing to choose again, one press
        s = look(boss, then, "{}");
        assertThat(of(s, dig, "quantity")).isEqualByComparingTo("41.10");
        assertThat(JsonPath.<List<Object>>read(s, "$.rows")).hasSize(3);
        assertThat(JsonPath.<List<Object>>read(s, "$.rows[?(@.articleId == '" + sand + "')].quantity")).as("no rock, so no sand here").containsExactly((Object) null);

        String page = ok(get(boss, AT.substring(0, AT.length() - 1) + "?projectId=" + site));
        assertThat(JsonPath.<List<String>>read(page, "$.waiting[*].entryId")).containsExactly(then.toString());
        assertThat(JsonPath.<List<Object>>read(page, "$.done[0].articles")).hasSize(3);
        assertThat(post(boss, AT + first + "/accept", ask("", line(dig, "TRENCH", "null"))).statusCode()).as("decided once").isEqualTo(409);

        ok(post(boss, AT + then + "/accept", ask("", line(dig, "TRENCH", "null"), line(fill, "FILL", "null"), line(sand, "SAND", "null"))));
        assertThat(done()).as("only what is there").isEqualTo(Map.of("3.1", n("96"), "3.2", n("90.08"), "3.3", n("3.92")));
        ok(post(boss, AT + then + "/cancel", "{\"reason\":\"Mauvaise ligne\"}"));

        // the whole stretch goes back, all or nothing
        assertThat(post(boss, AT + first + "/cancel", "{\"reason\":\"\"}").statusCode()).isEqualTo(400);
        ok(post(boss, AT + first + "/cancel", "{\"reason\":\"Mauvaise ligne\"}"));
        assertThat(done()).isEmpty();
        assertThat(post(boss, AT + first + "/cancel", "{\"reason\":\"Mauvaise ligne\"}").statusCode()).isEqualTo(409);
    }

    @Test
    void theOfficeCorrects_bothFiguresAndTheReasonStay() {
        UUID e = said(chiefId, pipe, 60, "ml", "Pose", 500, 560, null);
        assertThat(of(look(boss, e, "{}"), pipe, "quantity")).isEqualByComparingTo("60");
        String shorter = ask(",\"fromPk\":500,\"toPk\":550", line(pipe, "PIPE", "null"));
        String s = look(boss, e, shorter);
        assertThat(of(s, pipe, "quantity")).as("the metres of the new place").isEqualByComparingTo("50");
        assertThat(JsonPath.<List<String>>read(s, "$.controls[*].code")).contains("SITE_STRETCH");
        assertThat(post(boss, AT + e + "/accept", shorter).statusCode()).as("more than 5 %: why?").isEqualTo(409);
        assertThat(done()).as("nothing is half written").isEmpty();
        ok(post(boss, AT + e + "/accept", shorter.replace("\"lines\"", "\"reason\":\"Mesuré avec le chef\",\"lines\"")));
        assertThat(done()).isEqualTo(Map.of("4.1", n("50")));
        Map<String, Object> kept = jdbc.queryForMap("select c.said_to, c.to_pk, c.reason, a.said, a.planned, a.quantity, c.sizes->>'widthMin' as width, c.measures->'ROCK'->>'m' as rock from lin_check c join lin_check_article a on a.check_id = c.id where c.entry_id = ?", e);
        assertThat(kept.toString()).contains("said_to=560.00", "to_pk=550.00", "Mesuré avec le chef", "said=60.000", "planned=50.000", "quantity=50.000", "width=0.60", "rock=10.00");
        assertThat(jdbc.queryForObject("select to_pk from lin_seen where id = ?", BigDecimal.class, e)).as("what the site said never changes").isEqualByComparingTo("560");

        // the same metres once: another stretch goes over ten of them
        UUID over = said(chiefId, pipe, 30, "ml", "Pose", 540, 570, null);
        s = look(boss, over, "{}");
        assertThat(of(s, pipe, "held")).isEqualByComparingTo("10");
        assertThat(of(s, pipe, "quantity")).isEqualByComparingTo("20");
        ok(post(boss, AT + over + "/accept", ask("", line(pipe, "PIPE", "null"))));
        assertThat(done()).isEqualTo(Map.of("4.1", n("70")));
        UUID again = said(chiefId, pipe, 20, "ml", "Pose", 550, 570, null);
        assertThat(JsonPath.<List<Boolean>>read(look(boss, again, "{}"), "$.rows[*].full")).containsExactly(true);
        assertThat(post(boss, AT + again + "/accept", ask("", line(pipe, "PIPE", "null"))).statusCode()).isEqualTo(409);
    }

    /** The site corrects a stretch already accepted: its new articles replace the old ones, one that is no longer there goes back. */
    @Test
    void aCorrectionOfTheSite_replacesAllTheArticles() {
        UUID e = said(chiefId, dig, null, null, "Tranchée", 540, 560, null);
        ok(post(boss, AT + e + "/accept", ask("", line(dig, "TRENCH", "null"), line(fill, "FILL", "null"), line(sand, "SAND", "null"))));
        UUID fix = said(chiefId, dig, null, null, "Tranchée", 540, 550, e);
        String s = look(boss, fix, "{}");
        assertThat(JsonPath.<List<Object>>read(s, "$.rows[*].held")).as("what it replaces is not in its way").containsOnlyNulls();
        ok(post(boss, AT + fix + "/accept", ask("", line(dig, "TRENCH", "null"), line(fill, "FILL", "null"))));
        assertThat(done().get("3.1")).isEqualByComparingTo("9.53");
        assertThat(done().get("3.2")).isEqualByComparingTo("7.37");
        assertThat(done()).doesNotContainKey("3.3");
    }

    @Test
    void theTeam_isSaid_thenProposedAgain() {
        UUID st = party("SUB", "ST-A");
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerantId);
        jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, article_id, created_by) values (?, ?, 1, 'Pose', 'ml', 900, 10, ?, ?)", org, contract, pipe, gerantId);
        UUID e = said(chiefId, pipe, 60, "ml", "Pose", 500, 560, null);
        String s = look(boss, e, "{}");
        assertThat(JsonPath.<Object>read(s, "$.team")).as("nobody guesses").isNull();
        assertThat(JsonPath.<List<String>>read(s, "$.teams[*].name")).containsExactly("Notre équipe", "ST-A");
        assertThat(post(boss, AT + e + "/accept", ask("", line(pipe, "PIPE", "null"))).statusCode()).isEqualTo(400);
        String his = ask(",\"team\":\"" + contract + "\"", line(pipe, "PIPE", "null"), line(sand, "SAND", "null"));
        assertThat(JsonPath.<List<Boolean>>read(look(boss, e, his), "$.rows[?(@.articleId == '" + sand + "')].outside")).as("the sand is not in his contract").containsExactly(true);
        ok(post(boss, AT + e + "/accept", his));
        assertThat(jdbc.queryForList("select article_label from site_work_done where contract_id = ?", String.class, contract)).hasSize(1);
        s = look(boss, said(chiefId, pipe, 40, "ml", "Pose", 560, 600, null), "{}");
        assertThat(text(s, "$.team")).isEqualTo(contract.toString());
        assertThat(JsonPath.<Boolean>read(s, "$.teamAgain")).isTrue();
    }

    @Test
    void whoMay() {
        UUID bossId = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id join user_role r on r.user_id = u.id join role x on x.id = r.role_id where x.code = 'CONDUCTEUR' and m.project_id = ?", UUID.class, site);
        UUID his = said(bossId, pipe, 60, "ml", "Pose", 500, 560, null);
        String one = ask("", line(pipe, "PIPE", "null"));
        assertThat(JsonPath.<List<String>>read(look(boss, his, "{}"), "$.controls[*].mode")).contains("BLOCK");
        assertThat(post(boss, AT + his + "/accept", one).statusCode()).as("who sent it does not accept it").isEqualTo(409);
        assertThat(post(chief, AT + his + "/look", "{}").statusCode()).isEqualTo(403);
        assertThat(post(chief, AT + his + "/accept", one).statusCode()).isEqualTo(403);
        assertThat(get(chief, "/api/places/stretches?projectId=" + site).statusCode()).as("the site sees what waits").isEqualTo(200);
        for (String other : List.of(member("CONDUCTEUR", otherSite), stranger())) {
            assertThat(get(other, "/api/places/stretches?projectId=" + site).statusCode()).isEqualTo(404);
            assertThat(post(other, AT + his + "/look", "{}").statusCode()).isEqualTo(404);
            assertThat(post(other, AT + his + "/accept", one).statusCode()).isIn(403, 404);
            assertThat(post(other, AT + his + "/cancel", "{\"reason\":\"Non\"}").statusCode()).isEqualTo(404);
        }
        assertThat(done()).isEmpty();
        ok(post(gerant, AT + his + "/accept", one));
        assertThat(done()).isEqualTo(Map.of("4.1", n("60")));
    }

    /** T436: the simple ones together; a difference, a remark, no photo or metres already counted stay apart, with the word that says why. */
    @Test
    void severalSimpleOnes_onePress_aDifferenceStaysApart() {
        UUID first = pictured(said(chiefId, pipe, 10, "ml", "Pose", 500, 510, null));
        assertThat(why(group(), first)).as("nobody chose the articles of this step yet").contains("Première fois");
        ok(post(boss, AT + first + "/accept", ask("", line(pipe, "PIPE", "null"))));

        UUID one = pictured(said(chiefId, pipe, 10, "ml", "Pose", 510, 520, null)), two = pictured(said(chiefId, pipe, 20, "ml", "Pose", 520, 540, null));
        UUID bare = said(chiefId, pipe, 5, "ml", "Pose", 540, 545, null);
        UUID far = pictured(said(chiefId, pipe, 9, "ml", "Pose", 545, 550, null));
        UUID over = pictured(said(chiefId, pipe, 6, "ml", "Pose", 504, 510, null));
        UUID noted = pictured(said(chiefId, pipe, 10, "ml", "Pose", 560, 570, null, "Conduite A\nle tuyau est fendu"));
        String g = group();
        assertThat(JsonPath.<List<String>>read(g, "$.simple[*].entryId")).as(g).containsExactly(one.toString(), two.toString());
        assertThat(JsonPath.<List<List<String>>>read(g, "$.simple[*].photos")).allSatisfy(p -> assertThat(p).hasSize(1));
        assertThat(why(g, bare)).contains("Pas de photo");
        assertThat(why(g, far)).contains("le plan donne 5 ml, vous acceptez 9");
        assertThat(why(g, over)).contains("déjà comptés");
        assertThat(why(g, noted)).contains("remarque");

        // the press: what was on the screen, or nothing
        String r = ok(post(boss, AT + "group", "{\"seen\":[" + seen(one, "10") + "," + seen(two, "19") + "," + seen(far, "9") + "]}"));
        assertThat(num(r, "$.accepted")).isEqualByComparingTo("1");
        assertThat(why(r, two)).contains("a changé depuis");
        assertThat(why(r, far)).contains("le plan donne");
        assertThat(done()).isEqualTo(Map.of("4.1", n("20")));
        assertThat(why(ok(post(boss, AT + "group", "{\"seen\":[" + seen(one, "10") + "]}")), one)).as("once").contains("déjà été vérifié");
        ok(post(boss, AT + "group", "{\"seen\":[" + seen(two, "20") + "]}"));
        assertThat(done()).isEqualTo(Map.of("4.1", n("40")));
        assertThat(jdbc.queryForObject("select count(*) from lin_check where project_id = ? and decided_by is not null", Integer.class, site)).as("one decision for each, with a name").isEqualTo(3);

        assertThat(post(chief, AT + "group", "{\"seen\":[" + seen(far, "9") + "]}").statusCode()).isEqualTo(403);
        assertThat(get(member("CONDUCTEUR", otherSite), AT + "group?projectId=" + site).statusCode()).isEqualTo(404);
        assertThat(num(ok(post(member("CONDUCTEUR", otherSite), AT + "group", "{\"seen\":[" + seen(far, "9") + "]}")), "$.accepted")).isEqualByComparingTo("0");
    }

    private UUID pictured(UUID entry) {
        UUID folder = id("insert into doc_folder (project_id, name) values (?, 'Photos') returning id", site);
        UUID doc = id("insert into document (org_id, folder_id, title, doc_type, status, created_by) values (?, ?, 'Photo', 'PHOTO', 'APPROVED', ?) returning id", org, folder, chiefId);
        jdbc.update("insert into document_revision (document_id, rev_label, file_name, mime_type, storage_key, created_by) values (?, 'A', 'p.png', 'image/png', ?, ?)", doc, doc.toString(), chiefId);
        jdbc.update("insert into site_media (id, org_id, entry_id, document_id, imported, sha256) values (gen_random_uuid(), ?, ?, ?, false, ?)", org, entry, doc, entry.toString().replace("-", ""));
        return entry;
    }

    private String group() { return ok(get(boss, AT + "group?projectId=" + site)); }

    private static String why(String json, UUID entry) { return JsonPath.<List<String>>read(json, "$.apart[?(@.entryId == '" + entry + "')].why").stream().findFirst().orElse(""); }

    private String seen(UUID entry, String quantity) { return "{\"entryId\":\"" + entry + "\",\"team\":\"OURS\",\"lines\":[" + line(pipe, "PIPE", quantity) + "]}"; }

    /** Two people press at the same moment: one decision. */
    @Test
    void twoPeople_oneDecision() {
        UUID e = said(chiefId, pipe, 60, "ml", "Pose", 500, 560, null);
        String one = ask("", line(pipe, "PIPE", "null"), line(sand, "SAND", "null"));
        List<Integer> codes = IntStream.range(0, 4).mapToObj(i -> CompletableFuture.supplyAsync(() -> post(i % 2 == 0 ? boss : gerant, AT + e + "/accept", one).statusCode())).toList().stream().map(CompletableFuture::join).toList();
        assertThat(codes.stream().filter(c -> c == 200)).hasSize(1);
        assertThat(done()).isEqualTo(Map.of("4.1", n("60"), "3.3", n("3.92")));
        assertThat(Stream.of(jdbc.queryForObject("select count(*) from lin_check where entry_id = ?", Long.class, e))).containsExactly(1L);
    }
}
