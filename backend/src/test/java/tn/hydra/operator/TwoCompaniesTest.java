package tn.hydra.operator;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T212 (docs/modules/platform/entreprises-clientes.md, CO7 to CO9): several companies live on one server and never meet. Invented data only. */
class TwoCompaniesTest extends WebCompany {

    /**
     * What may exist only once for ALL the companies, each with its reason. A new unique rule without the company in it, and without the id of a record of one company, fails here:
     * put `org_id` in the rule, or write the reason.
     */
    private static final Map<String, String> ONCE_ON_THE_SERVER = new TreeMap<>(Map.of(
            "app_user(email)", "a person signs in with an e-mail: one e-mail = one person = one company",
            "document(reference)", "the number comes from one counter of the server (doc_reference_seq): nobody types it, two companies never get the same one",
            "known_device(token_hash)", "drawn at random", "password_token(token_hash)", "drawn at random", "phone_code(code_hash)", "drawn at random", "support_access(code_hash)", "drawn at random",
            "push_device(endpoint)", "the address of one browser: it belongs to the last person who signed in there",
            "spring_session(primary_id)", "drawn at random", "spring_session(session_id)", "drawn at random"));

    @Autowired private Companies companies;

    private record Rule(String table, String columns, boolean company, boolean record) {}

    /** CO7: every unique rule of the database is read, the ones made tomorrow too. */
    @Test
    void noUniqueRule_crossesTwoCompanies() {
        List<Rule> all = jdbc.query("""
                select c.relname, string_agg(a.attname, ',' order by a.attnum), bool_or(a.attname = 'org_id'), bool_or(a.atttypid = 'uuid'::regtype),
                       exists (select 1 from pg_attribute o where o.attrelid = c.oid and o.attname = 'org_id' and not o.attisdropped)
                       or exists (select 1 from pg_constraint k where k.conrelid = c.oid and k.contype = 'f') as owned
                  from pg_index x join pg_class c on c.oid = x.indrelid join pg_namespace n on n.oid = c.relnamespace
                  join pg_depend d on d.classid = 'pg_class'::regclass and d.objid = x.indexrelid and d.refclassid = 'pg_class'::regclass and d.refobjid = c.oid and d.refobjsubid > 0
                  join pg_attribute a on a.attrelid = c.oid and a.attnum = d.refobjsubid
                 where n.nspname = 'public' and x.indisunique group by c.relname, x.indexrelid, c.oid
                union all
                select c.relname, string_agg(a.attname, ',' order by a.attnum), bool_or(a.attname = 'org_id'), bool_or(a.atttypid = 'uuid'::regtype), true
                  from pg_constraint k join pg_class c on c.oid = k.conrelid join pg_namespace n on n.oid = c.relnamespace join pg_attribute a on a.attrelid = c.oid and a.attnum = any (k.conkey)
                 where n.nspname = 'public' and k.contype in ('p', 'u') group by c.relname, k.oid
                """, (rs, i) -> new Rule(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4)));
        assertThat(all).as("the catalogue was read").hasSizeGreaterThan(200);
        TreeSet<String> crossing = new TreeSet<>();
        all.stream().filter(r -> !r.company() && !r.record()).filter(r -> ofACompany(r.table())).forEach(r -> crossing.add(r.table() + "(" + r.columns() + ")"));
        assertThat(crossing).isEqualTo(ONCE_ON_THE_SERVER.keySet());
    }

    /** A table where a company writes. The lists of HYDRA itself (rights, their pairs, the version of the database) are the same for all; the numbers of the history count lines, not records. */
    private boolean ofACompany(String table) { return !List.of("permission", "role_permission", "incompatible_role_pair", "flyway_schema_history", "event_log", "change_log", "spring_session_attributes").contains(table); }

    /** CO8: the same words and the same numbers in every table of two companies: the database refuses nothing. */
    @Test
    void theSameRecord_inEveryTable_ofTwoCompanies() {
        OneOfEach mine = OneOfEach.in(jdbc, org, site, gerantId);
        UUID first = org, other = company("SOC-B");
        UUID theirSite = project("PRJ-A", other);
        OneOfEach theirs = OneOfEach.in(jdbc, org, theirSite, other);
        assertThat(theirs.refused()).as("refused to the second company, not to the first").isEqualTo(mine.refused());
        assertThat(jdbc.queryForObject("select count(distinct org_id) from party where org_id in (?, ?)", Integer.class, first, org)).isEqualTo(2);
    }

    /** CO9: the same day on one server: the same supplier, the same numbers; one stops, takes its data and comes back; the other never knows. */
    @Test
    void theSameDay_onOneServer() throws Exception {
        String name = "SOC " + UUID.randomUUID(), email = "g-" + UUID.randomUUID() + "@hydra.test";
        Companies.Opened o = companies.open(name, "Gérant B", email);
        jdbc.update("update app_user set must_change_password = false, password_hash = (select password_hash from app_user where id = ?) where id = ?", gerantId, o.gerant());
        String b = signIn(email, secret);

        for (String who : List.of(gerant, b)) ok(post(who, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"Fournisseur Commun\",\"phone\":\"00000000\"}"));
        List<Object> numbers = new ArrayList<>();
        for (UUID company : List.of(org, o.company())) numbers.add(jdbc.queryForObject("select hydra_next_number(?, 'BC', 2026, 'BC')", Integer.class, company));
        assertThat(numbers).as("each company counts from one").containsExactly(1, 1);
        assertThat(JsonPath.<List<String>>read(ok(get(b, "/api/parties?size=200")), "$..name")).containsOnlyOnce("Fournisseur Commun");
        assertThat(ok(get(b, "/api/projects"))).doesNotContain("PRJ-A", "PRJ-B");

        companies.plan(email, "stopped", null);
        refused(post(b, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"X\"}"), 403, "COMPANY_READ_ONLY");
        ok(post(gerant, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"Pendant ce temps\"}"));
        UUID download = UUID.randomUUID();
        ok(post(b, "/api/company/takeout", "{\"id\":\"" + download + "\",\"password\":\"" + secret + "\"}"));
        HttpResponse<byte[]> file = HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri("/api/company/takeout/" + download + "/file")).header("Cookie", b).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
        assertThat(file.statusCode()).isEqualTo(200);
        assertThat(everything(file.body())).contains("Fournisseur Commun").doesNotContain("Pendant ce temps", "PRJ-A", "SOC-A");

        companies.plan(email, "active", null);
        ok(post(b, "/api/parties", "{\"type\":\"SUPPLIER\",\"name\":\"De retour\"}"));
        assertThat(ok(get(gerant, "/api/parties?size=200"))).contains("Pendant ce temps").doesNotContain("De retour");
    }

    /** Every text of the ZIP, the Excel files opened. */
    private static String everything(byte[] zip) throws Exception {
        StringBuilder all = new StringBuilder();
        try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip), java.nio.charset.StandardCharsets.UTF_8)) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                byte[] content = in.readAllBytes();
                all.append(e.getName()).append('\n').append(e.getName().endsWith(".xlsx") ? excel(content) : new String(content, java.nio.charset.StandardCharsets.UTF_8)).append('\n');
            }
        }
        return all.toString();
    }

    private static String excel(byte[] content) throws Exception {
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(content)); var text = new org.apache.poi.xssf.extractor.XSSFExcelExtractor(book)) { return text.getText(); }
    }
}
