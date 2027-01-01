package tn.hydra.subaccess;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.support.TrenchCompany;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS14 to CS20): he proposes; nothing counts before our foreman confirms; never a name. Invented data only. */
class SubProposalTest extends TrenchCompany {

    private static final String OFFICE = "/api/sub-proposals";

    @Autowired private LoginRateLimiter limiter;
    private UUID firm;
    private String token, chief;

    @BeforeEach
    void enter() {
        limiter.recordSuccess("sub-code 127.0.0.1");
        firm = id("select party_id from sub_contract where id = ?", contract);
        ok(put(gerant, "/api/sub-accounts/door", "{\"open\":true}"));
        token = person(firm, "MO-S");
        chief = phoneOf(chiefId);
    }

    private String person(UUID party, String name) {
        String code = at(post(gerant, "/api/sub-accounts", "{\"partyId\":\"" + party + "\",\"name\":\"" + name + "\"}"), "$.code");
        return at(app(null, "POST", "/api/sub/sign-in", "{\"code\":\"" + code + "\",\"phoneName\":\"T\"}"), "$.token");
    }

    /** The answer of the server for one entry: « created » or the code of the refusal. */
    private static String said(HttpResponse<String> r) {
        String body = ok(r);
        return "rejected".equals(JsonPath.read(body, "$.results[0].state")) ? JsonPath.read(body, "$.results[0].code") : JsonPath.read(body, "$.results[0].state");
    }

    private String propose(String who, UUID id, UUID contract, String kind, Instant at, String more) {
        return said(app(who, "POST", "/api/sub/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[{\"id\":\"" + id + "\",\"contractId\":\"" + contract + "\",\"projectId\":\"" + site + "\",\"kind\":\"" + kind + "\",\"capturedAt\":\"" + at + "\"," + more + "}]}"));
    }

    private UUID team(int masons) {
        UUID id = UUID.randomUUID();
        assertThat(propose(token, id, contract, "TEAM", Instant.now(), "\"team\":[{\"trade\":\"Maçon\",\"count\":" + masons + ",\"hours\":8}],\"machines\":[{\"name\":\"Pelle\",\"count\":1,\"hours\":0,\"idle\":\"BREAKDOWN\"}]")).isEqualTo("created");
        return id;
    }

    private String reply(UUID entry, UUID proposal, boolean yes, String reason) {
        return said(app(chief, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[{\"id\":\"" + entry + "\",\"projectId\":\"" + site + "\",\"kind\":\"PROPOSAL\",\"capturedAt\":\"" + Instant.now()
                + "\",\"proposal\":{\"id\":\"" + proposal + "\",\"accepted\":" + yes + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}}]}"));
    }

    private String mine(UUID id, String field) { return JsonPath.<List<String>>read(ok(app(token, "GET", "/api/sub/entries", null)), "$.items[?(@.id == '" + id + "')]." + field).getFirst(); }

    private List<String> sheet() {
        return jdbc.queryForList("""
                select r.kind || ' ' || r.name || ' ' || trim_scale(l.quantity) || ' ' || trim_scale(l.hours) || ' ' || coalesce(l.idle_reason, '-') || case when l.contract_id is null then ' ours' else ' his' end
                  from site_day_line l join site_day d on d.id = l.day_id join site_resource r on r.id = l.resource_id where d.org_id = ? order by 1
                """, String.class, org);
    }

    private String everythingThatCounts() {
        return jdbc.queryForObject("select concat_ws(' ', (select count(*) from site_day where org_id = o.id), (select count(*) from site_day_line where org_id = o.id), (select count(*) from site_entry where org_id = o.id), (select count(*) from ticket where org_id = o.id), (select count(*) from site_problem where org_id = o.id), (select count(*) from site_resource where org_id = o.id)) from organization o where o.id = ?", String.class, org)
                + ok(get(gerant, "/api/subcontracts/" + contract));
    }

    @Test
    void nothingCounts_beforeOurForemanConfirms_thenHisPeopleJoinTheSheet() {
        ok(app(chief, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"TEAM\",\"capturedAt\":\"" + Instant.now()
                + "\",\"team\":[{\"trade\":\"Maçon\",\"count\":4,\"hours\":8},{\"trade\":\"Maçon\",\"count\":9,\"hours\":8,\"contractId\":\"" + contract + "\"}]}]}"));
        String before = everythingThatCounts();
        UUID first = team(3), proposal = team(2);
        assertThat(everythingThatCounts()).as("a proposal is nowhere").isEqualTo(before);
        assertThat(mine(proposal, "state")).isEqualTo("PENDING");
        assertThat(mine(first, "reasonCode")).as("said again: the last one only").isEqualTo("REPLACED");

        String start = ok(app(chief, "GET", "/api/mobile/start", null));
        assertThat(JsonPath.<List<String>>read(start, "$.sites[0].proposals[*].id")).containsExactly(proposal.toString());
        assertThat(JsonPath.<String>read(start, "$.sites[0].proposals[0].company")).isEqualTo("ST-A");

        UUID answer = UUID.randomUUID();
        assertThat(reply(answer, first, true, null)).isEqualTo("PROPOSAL_ANSWERED");
        assertThat(reply(answer, proposal, true, null)).isEqualTo("created");
        assertThat(reply(answer, proposal, true, null)).as("sent twice counts once").isEqualTo("duplicate");
        assertThat(reply(UUID.randomUUID(), proposal, false, "COUNT")).isEqualTo("PROPOSAL_ANSWERED");
        assertThat(sheet()).as("our four masons stay, his nine become two").containsExactly("MACHINE Pelle 1 0 BREAKDOWN his", "PEOPLE Maçon 2 8 - his", "PEOPLE Maçon 4 8 - ours");
        assertThat(mine(proposal, "state")).isEqualTo("ACCEPTED");
        assertThat(ok(app(chief, "GET", "/api/mobile/start", null))).doesNotContain("\"proposals\"");
    }

    @Test
    void hisProblem_becomesATicket_onlyWithAYes() {
        UUID one = UUID.randomUUID(), two = UUID.randomUUID();
        for (UUID p : List.of(one, two)) assertThat(propose(token, p, contract, "PROBLEM", Instant.now(), "\"category\":\"PANNE_ENGIN\",\"note\":\"Flexible percé\"")).isEqualTo("created");
        assertThat(jdbc.queryForObject("select count(*) from ticket where org_id = ?", Integer.class, org)).isZero();
        assertThat(reply(UUID.randomUUID(), two, false, null)).isEqualTo("PROPOSAL_REASON");
        assertThat(reply(UUID.randomUUID(), two, false, "KNOWN")).isEqualTo("created");
        assertThat(mine(two, "reason")).isEqualTo("Déjà dit au bureau");
        ok(post(other, OFFICE + "/" + one + "/answer", "{\"accepted\":true}"));
        assertThat(jdbc.queryForObject("select title || ' | ' || description from ticket where org_id = ?", String.class, org)).contains("Flexible percé", "(Dit par ST-A)");
        assertThat(ok(app(token, "GET", "/api/sub/entries", null))).as("no name of our people").doesNotContain(chiefId.toString(), "decidedBy");
    }

    /** CS15: only words of a list. */
    @Test
    void neverAName_neverABadNumber() {
        Instant now = Instant.now();
        for (Map.Entry<String, String> bad : Map.of("\"team\":[{\"trade\":\"Maçon MO-9\",\"count\":1,\"hours\":8}]", "TEAM_WORD", "\"team\":[{\"trade\":\"Maçon\",\"count\":0,\"hours\":8}]", "TEAM_COUNT", "\"team\":[{\"trade\":\"Maçon\",\"count\":1,\"hours\":25}]", "TEAM_HOURS",
                "\"team\":[]", "TEAM_EMPTY", "\"machines\":[{\"name\":\"Pelle de MO-9\",\"count\":1,\"hours\":8}]", "TEAM_WORD", "\"team\":[{\"trade\":\"Maçon\",\"count\":1,\"hours\":8},{\"trade\":\"maçon\",\"count\":1,\"hours\":8}]", "TEAM_TWICE").entrySet())
            assertThat(propose(token, UUID.randomUUID(), contract, "TEAM", now, bad.getKey())).as(bad.getKey()).isEqualTo(bad.getValue());
        assertThat(propose(token, UUID.randomUUID(), contract, "TEAM", now.minusSeconds(9 * 86_400), "\"team\":[{\"trade\":\"Maçon\",\"count\":1,\"hours\":8}]")).isEqualTo("PROPOSAL_OLD");
        assertThat(propose(token, UUID.randomUUID(), contract, "PROBLEM", now, "\"category\":\"RIEN\"")).isEqualTo("PROBLEM_KIND");
        assertThat(propose(token, UUID.randomUUID(), contract, "CASH", now, "\"note\":\"x\"")).isEqualTo("ENTRY_KIND");
        assertThat(jdbc.queryForObject("select count(*) from sub_proposal where org_id = ?", Integer.class, org)).isZero();
        // a machine and a trade that the company wrote for somebody else are not shown to him
        jdbc.update("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', 'Pelle 123 TU 4567', ?), (?, 'PEOPLE', 'Équipe de MO-9', ?)", org, gerantId, org, gerantId);
        assertThat(ok(app(token, "GET", "/api/sub/start", null))).contains("Maçon").doesNotContain("123 TU", "MO-9");
    }

    /** 403, the wrong person, another subcontractor, another company. */
    @Test
    void onlyHisContract_onlyOurForemanOfThisChantier() {
        UUID second = party("SUB", "ST-B");
        UUID theirs = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-B', 'Autre', ?, ?, ?) returning id", org, site, second, gerantId);
        assertThat(propose(token, UUID.randomUUID(), theirs, "TEAM", Instant.now(), "\"team\":[{\"trade\":\"Maçon\",\"count\":1,\"hours\":8}]")).isEqualTo("CONTRACT_REQUIRED");
        UUID proposal = team(2);
        String neighbour = person(second, "MO-T");
        assertThat(propose(neighbour, proposal, theirs, "TEAM", Instant.now(), "\"team\":[{\"trade\":\"Maçon\",\"count\":1,\"hours\":8}]")).isEqualTo("ENTRY_ID_USED");
        assertThat(ok(app(neighbour, "GET", "/api/sub/entries", null))).doesNotContain(proposal.toString());
        assertThat(app(token, "GET", OFFICE, null).statusCode()).isEqualTo(401);

        UUID elsewhere = project("CH-9", gerantId);
        String stranger = member("CHEF_CHANTIER", elsewhere);
        assertThat(ok(get(stranger, OFFICE))).isEqualTo("[]");
        refused(post(stranger, OFFICE + "/" + proposal + "/answer", "{\"accepted\":true}"), 404, "PROPOSAL_NOT_FOUND");
        assertThat(post(member("COMPTABLE", site), OFFICE + "/" + proposal + "/answer", "{\"accepted\":true}").statusCode()).isEqualTo(403);
        assertThat(mine(proposal, "state")).isEqualTo("PENDING");
        ok(post(gerant, OFFICE + "/" + proposal + "/answer", "{\"accepted\":false,\"reason\":\"ABSENT\"}"));
        assertThat(mine(proposal, "state")).isEqualTo("REFUSED");
    }

    /** CS18: after seven days nobody is asked any more, and he knows it. */
    @Test
    void withoutAnswer_heIsTold() {
        UUID proposal = team(2);
        jdbc.update("update sub_proposal set day = ? where id = ?", LocalDate.now().minusDays(9), proposal);
        assertThat(mine(proposal, "reasonCode")).isEqualTo("SILENT");
        assertThat(ok(get(gerant, OFFICE))).isEqualTo("[]");
    }

    /** The same files are in hydra_v0. */
    @Test
    void theExamples_areWhatTheServerReadsAndSays() throws Exception {
        String sent = Files.readString(Path.of("../contract/mobile/examples/sub-entries-request.json")).replace("00000000-0000-4000-8000-0000000000f3", contract.toString())
                .replaceAll("2026-12-24T07:5", LocalDate.now().minusDays(1) + "T07:5");
        assertThat(JsonPath.<List<String>>read(ok(app(token, "POST", "/api/sub/entries", sent)), "$.results[*].state")).containsExactly("created", "created");
        String given = Files.readString(Path.of("../contract/mobile/examples/sub-entries-response.json")), said = ok(app(token, "GET", "/api/sub/entries", null));
        assertThat(JsonPath.<Map<String, Object>>read(said, "$.items[0]").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$.items[0]").keySet());
        String start = Files.readString(Path.of("../contract/mobile/examples/sub-start-response.json")), read = ok(app(token, "GET", "/api/sub/start", null));
        for (String at : List.of("$", "$.contracts[0]", "$.words", "$.words.trades[0]", "$.words.problems[0]"))
            assertThat(JsonPath.<Map<String, Object>>read(read, at).keySet()).as(at).isEqualTo(JsonPath.<Map<String, Object>>read(start, at).keySet());
        String chiefs = ok(app(chief, "GET", "/api/mobile/start", null)), example = Files.readString(Path.of("../contract/mobile/examples/proposal-start-response.json"));
        for (int i : List.of(0, 1)) assertThat(JsonPath.<Map<String, Object>>read(chiefs, "$.sites[0].proposals[" + i + "]").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(example, "$.sites[0].proposals[" + i + "]").keySet());
        UUID proposal = UUID.fromString(JsonPath.<List<String>>read(chiefs, "$.sites[0].proposals[?(@.kind == 'TEAM')].id").getFirst());
        String answer = Files.readString(Path.of("../contract/mobile/examples/proposal-entries-request.json")).replace("00000000-0000-4000-8000-000000000041", proposal.toString()).replace("00000000-0000-4000-8000-0000000000a1", site.toString());
        assertThat(JsonPath.<List<String>>read(ok(app(chief, "POST", "/api/mobile/entries", answer)), "$.results[*].state")).first().isEqualTo("created");
    }
}
