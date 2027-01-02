package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.support.Addresses;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

/**
 * T188 (docs/modules/platform/mauvaise-personne.md): every address of the server, read from the server itself, tried by the wrong person. An address made tomorrow is
 * tried without a line here; when it is not in `doors.txt`, this test says so and writes the file to compare. The company has one record in every table ({@link OneOfEach}).
 * These tests connect to the database as its owner: the wall between companies of the database (TenantIsolationTest) does not help here, the code must refuse alone.
 */
class WrongPersonTest extends WebCompany {

    /** Everybody may call them: SecurityConfig. */
    private static final Set<String> OPEN = Set.of("POST /api/auth/login", "POST /api/auth/login/code", "GET /api/auth/password-policy", "GET /api/auth/mail-status", "POST /api/auth/forgot-password", "POST /api/auth/reset-password",
            "GET /api/auth/reset-password/check", "POST /api/mobile/sign-in", "POST /api/support/sign-in", "POST /api/sub/sign-in");
    /** Ends the session of who calls: the calls after it would prove nothing. */
    private static final Set<String> ENDS = Set.of("POST /api/auth/logout", "POST /api/auth/change-password", "POST /api/mobile/sign-out");

    /** Records of one table that cannot be both: a box of a chantier and a bank account, a voice typed and spoken… Their other forms are tried in the tests of their module. */
    private static final Set<String> CANNOT_OPEN = Set.of("GET /api/company/takeout/{id}/file", "GET /api/cash/advances/{partyId}", "GET /api/cash/pots/{id}/bank", "GET /api/dossiers/{kind}/{id}/proofs" /* only a paper has a list, and these tries ask for a payment: PaperProofTest tries this door */, "GET /api/field-entries/{id}/answer-voice", "GET /api/mobile/answers/{id}/voice", "GET /api/mobile/manage/papers/{step}", "GET /api/mobile/manage/photos/{id}" /* only what waits for a decision: ManageTest tries these doors */, "GET /api/places/lines/{id}/ahead" /* asks a step that exists: SiteProblemTest tries the other chantier */, "GET /api/projects/{projectId}/bordereau/compare",
            "GET /api/site-days/photos/{id}", "GET /api/site-requests/{id}/voice", "GET /api/stock/holders/{id}", "GET /api/stock/holders/{id}/papers/{documentId}", "GET /api/evidence/bills/{decompteId}/{documentId}", "GET /api/evidence/invoices/{factureId}/{documentId}" /* only a file behind a line opens: MoneyEvidenceTest */, "GET /api/subcontracts/{id}/evidence/{documentId}" /* only a file behind a line opens: LineEvidenceTest tries this door */, "GET /api/tickets/{id}/voice" /* a voice has the id of its record: MobilePlacesTest tries this door */, "GET /api/troubles/{id}/voice", "GET /api/withholdings/{month}");

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;

    private Addresses addresses;
    /** The key of the phone of each person signed in: the addresses of the app open with it, never with the session of the browser. */
    private final Map<String, String> phones = new ConcurrentHashMap<>();

    @Override
    protected String signIn(UUID user) {
        String session = super.signIn(user);
        HttpResponse<String> r = send(HttpRequest.newBuilder(uri("/api/mobile/sign-in")).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"" + user + "@hydra.test\",\"password\":\"" + secret + "\"}")));
        if (r.statusCode() == 200) phones.put(session, JsonPath.read(r.body(), "$.token"));
        return session;
    }

    @Override
    protected HttpResponse<String> call(String session, Addresses.Call c) {
        String key = session == null || !c.pattern().startsWith("/api/mobile/") ? null : phones.get(session);
        if (key == null) return super.call(session, c);
        boolean file = c.pattern().contains("/media/");
        return send(HttpRequest.newBuilder(uri(c.path())).header("Authorization", "Bearer " + key).header("Content-Type", file ? "application/octet-stream" : "application/json")
                .method(c.method(), file ? HttpRequest.BodyPublishers.ofByteArray(PHOTO) : c.json() == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(c.json())));
    }

    @BeforeEach
    void read() { addresses = new Addresses(routes); }

    /** The phone first: « revoke-others » closes it. */
    private static List<Addresses.Call> lasting(List<Addresses.Call> calls) {
        return calls.stream().filter(c -> !ENDS.contains(c.name())).sorted(Comparator.comparing(c -> !c.pattern().startsWith("/api/mobile/"))).toList();
    }

    private List<Addresses.Call> calls(Map<String, UUID> records) { return lasting(addresses.calls(records)); }

    @Test
    void everyPartOfAnAddress_isKnown() {
        assertThat(addresses.unknown()).as("say in src/test/resources/wrong-person/ids.txt what these parts are").isEmpty();
        assertThat(calls(Map.of())).hasSizeGreaterThan(700);
    }

    @Test
    void everyTable_hasARecordForTheseTests() {
        assertThat(OneOfEach.in(jdbc, org, site, gerantId).refused()).as("say in OneOfEach.SAID what these tables ask").isEmpty();
    }

    /** The phone has no session: it is refused with 403 when it sends neither its key nor the word against forged pages. */
    @Test
    void withoutSignIn_nothingOpens() {
        assertThat(calls(Map.of()).stream().filter(c -> !OPEN.contains(c.name())).filter(c -> { int code = call(null, c).statusCode(); return code != 401 && !(code == 403 && c.pattern().startsWith("/api/mobile/")); }).map(Addresses.Call::name).toList()).isEmpty();
    }

    /** The doors: for each address, the ready roles that are not stopped by a missing permission. A role that gains or loses a door shows in the review of `doors.txt`. */
    @Test
    void eachReadyRole_opensOnlyItsDoors() throws IOException {
        Map<String, Set<String>> doors = new TreeMap<>();
        List<String> broken = java.util.Collections.synchronizedList(new ArrayList<>());
        List<Addresses.Call> calls = calls(Map.of()).stream().filter(c -> !OPEN.contains(c.name())).toList();
        calls.forEach(c -> doors.put(c.name(), java.util.Collections.synchronizedSet(new TreeSet<>())));
        List<String> roles = jdbc.queryForList("select code from role where org_id is null order by 1", String.class);
        Map<String, String> people = roles.stream().collect(Collectors.toMap(r -> r, r -> member(r, site)));
        people.entrySet().parallelStream().forEach(p -> {
            for (Addresses.Call c : calls) {
                int code = call(p.getValue(), c).statusCode();
                if (code >= 500) broken.add(c.name() + " : " + code);
                if (code != 403 && code != 401) doors.get(c.name()).add(p.getKey());
            }
            assertThat(get(p.getValue(), "/api/auth/me").statusCode()).as(p.getKey() + " is still signed in").isEqualTo(200);
        });
        String now = doors.entrySet().stream().map(e -> e.getKey() + " = " + (e.getValue().size() == roles.size() ? "everybody" : e.getValue().isEmpty() ? "nobody but the gérant" : String.join(" ", e.getValue())))
                .collect(Collectors.joining("\n", "# T188. For each address, the ready roles that get past the door (then the record itself decides). Written by WrongPersonTest: read each change.\n", "\n"));
        Path file = Path.of("src/test/resources/wrong-person/doors.txt"), made = Path.of("target/doors.txt");
        Files.writeString(made, now);
        assertThat(broken.stream().distinct().sorted().toList()).as("an id that does not exist is « not found », never a technical error").isEmpty();
        assertThat(now).as("a door changed. If it is wanted: cp backend/target/doors.txt backend/src/test/resources/wrong-person/doors.txt").isEqualTo(Files.exists(file) ? sameLines(Files.readString(file)) : "");
    }

    /** A Windows copy of the file ends its lines with CRLF: no right changed (T197, docs/core/TESTS-ON-A-PC.md). */
    private static String sameLines(String file) { return file.replace("\r\n", "\n"); }

    /** The tries below prove nothing if the record itself cannot be opened: the gérant of the company opens it, file included. */
    @Test
    void whoOwnsTheRecords_opensThem() throws IOException {
        OneOfEach his = OneOfEach.in(jdbc, org, site, gerantId);
        Files.createDirectories(Path.of("target/test-files"));
        Files.write(Path.of("target/test-files", OneOfEach.MARK), PHOTO);
        assertThat(his.refused()).isEmpty();
        List<String> closed = calls(his.ids()).stream().filter(c -> c.method().equals("GET") && !c.tables().isEmpty()).filter(c -> { var r = call(gerant, c); if (r.statusCode() >= 300) System.out.println(">> closed " + c.name() + " " + r.statusCode() + " " + r.body()); return r.statusCode() >= 300; }).map(Addresses.Call::name).toList();
        assertThat(closed).as("a record that nobody can open is not tried by the tests below: complete OneOfEach.SAID, or say why here").isSubsetOf(CANNOT_OPEN);
    }

    /** The gérant of another company passes every door. He knows every id. He must read nothing and change nothing. */
    @Test
    void anotherCompany_readsNothing_changesNothing() {
        OneOfEach theirs = OneOfEach.in(jdbc, org, site, gerantId);
        UUID victim = org;
        assertThat(tryAll(signIn(company("SOC-B")), calls(theirs.ids()), "org_id", victim, Stream.concat(Stream.of(OneOfEach.MARK, "PRJ-A", victim.toString()), theirs.ids().values().stream().map(UUID::toString)).toList())).isEmpty();
    }

    /** The same gérant opens his own records and sends the ids of the other company with them: nothing of his may be tied to a record of the other. */
    @Test
    void anotherCompany_isNeverTied() {
        OneOfEach theirs = OneOfEach.in(jdbc, org, site, gerantId);
        UUID victim = org, boss = company("SOC-B"), attacker = org;
        OneOfEach his = OneOfEach.in(jdbc, attacker, project("PRJ-C", boss), boss);
        List<String> before = tied(attacker, victim), found = tryAll(signIn(boss), lasting(addresses.calls(his.ids(), theirs.ids())), "org_id", victim, Stream.concat(Stream.of("PRJ-A", victim.toString()), theirs.ids().values().stream().map(UUID::toString)).toList());
        assertThat(before).isEmpty();
        assertSoftly(all -> {
            all.assertThat(found).isEmpty();
            all.assertThat(tied(attacker, victim)).as("records of the stranger tied to a record of the other company").isEmpty();
        });
    }

    /** All the rights there are, on chantier B only. The records of chantier A stay closed. */
    @Test
    void anotherChantier_readsNothing_changesNothing() {
        OneOfEach theirs = OneOfEach.in(jdbc, org, site, gerantId);
        UUID role = id("insert into role (org_id, code, label, scope_type) values (?, 'TOUT', 'Tout, sur ses chantiers', 'ASSIGNED') returning id", org), who = user(null, false);
        jdbc.update("insert into role_permission (role_id, permission_id) select ?, id from permission", role);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", otherSite, who);
        Map<String, String> wide = Addresses.lines("company-wide.txt");
        assertThat(wide.keySet()).as("company-wide.txt names an address that does not exist any more").isSubsetOf(calls(Map.of()).stream().map(Addresses.Call::name).toList());
        assertThat(tryAll(signIn(who), calls(theirs.ids()).stream().filter(c -> !wide.containsKey(c.name())).toList(), "project_id", site, Stream.concat(Stream.of("PRJ-A", site.toString()), theirs.ofTheChantier(jdbc).stream()).toList())).isEmpty();
    }

    // ── the words of these tests ──

    /** Each call; what its answer shows of the other, and what it changed there. column, owner: whose records must stay the same. */
    private List<String> tryAll(String who, List<Addresses.Call> calls, String column, UUID owner, List<String> marks) {
        List<String> found = new ArrayList<>();
        Map<Integer, Integer> codes = new TreeMap<>();
        Map<String, String> before = OneOfEach.print(jdbc, column, owner);
        for (Addresses.Call c : calls) {
            HttpResponse<String> r = call(who, c);
            codes.merge(r.statusCode(), 1, Integer::sum);
            if (r.statusCode() >= 500) found.add(c.name() + " : technical error");
            marks.stream().filter(m -> r.statusCode() < 300 && r.body().contains(m)).findFirst().ifPresent(m -> {
                found.add(c.name() + " shows the other");
                System.out.println(">> … " + r.body().substring(Math.max(0, r.body().indexOf(m) - 130), Math.min(r.body().length(), r.body().indexOf(m) + 60)));
            });
            if (c.method().equals("GET") || r.statusCode() >= 400) continue;
            Map<String, String> after = OneOfEach.print(jdbc, column, owner);
            changed(before, after).forEach(t -> found.add(c.name() + " changes " + t));
            before = after;
        }
        System.out.println(">> " + column + " " + codes);
        found.forEach(x -> System.out.println(">> " + x));
        assertThat(get(who, "/api/auth/me").statusCode()).as("still signed in").isEqualTo(200);
        return found;
    }

    private static List<String> changed(Map<String, String> before, Map<String, String> after) { return after.entrySet().stream().filter(e -> !e.getValue().equals(before.get(e.getKey()))).map(Map.Entry::getKey).toList(); }

    /** Each foreign key of a record of `mine` that goes to a record of `theirs`. */
    private List<String> tied(UUID mine, UUID theirs) {
        List<String> out = new ArrayList<>();
        jdbc.query("""
                select c.relname, a.attname, r.relname from pg_constraint k join pg_class c on c.oid = k.conrelid join pg_class r on r.oid = k.confrelid
                  join pg_attribute a on a.attrelid = c.oid and a.attnum = k.conkey[1] and cardinality(k.conkey) = 1
                 where k.contype = 'f' and r.relname <> 'organization'
                   and exists (select 1 from pg_attribute x where x.attrelid = c.oid and x.attname = 'org_id') and exists (select 1 from pg_attribute x where x.attrelid = r.oid and x.attname = 'org_id')
                   and exists (select 1 from pg_attribute x where x.attrelid = r.oid and x.attname = 'id')
                """, rs -> {
            String t = rs.getString(1), column = rs.getString(2), to = rs.getString(3);
            int n = jdbc.queryForObject("select count(*) from \"" + t + "\" x join \"" + to + "\" y on y.id = x.\"" + column + "\" where x.org_id = ? and y.org_id = ?", Integer.class, mine, theirs);
            if (n > 0) out.add(t + "." + column + " → " + to);
        });
        out.forEach(x -> System.out.println(">> tied " + x));
        return out;
    }
}
