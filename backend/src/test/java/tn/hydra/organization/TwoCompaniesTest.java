package tn.hydra.organization;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.support.WebCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T456 (docs/modules/platform/deux-entreprises.md): what a company chose is proposed to it alone, and a contract that exists does not move. */
class TwoCompaniesTest extends WebCompany {

    private static final String API = "/api/company/papers", LARGE = "{\"subBasis\":\"HT\",\"subRetention\":10,\"subAdvanceCap\":15,\"subSupply\":\"DEDUCT\",\"subBackDays\":365,\"marketRetention\":7.5,\"marketBase\":\"HT\"}";

    private String contract(String st) {
        return ok(post(gerant, "/api/imports/subs", "{\"fileName\":\"l.xlsx\",\"lines\":[{\"line\":2,\"values\":{\"name\":\"" + st + "\",\"site\":\"PRJ-A\",\"contract\":\"100000\",\"works\":\"0\",\"paid\":\"0\"}}]}"));
    }

    private String contractOf(String st) {
        return jdbc.queryForObject("select retention_rate::text || ' ' || advance_cap_rate || ' ' || supply_rule from sub_contract c join party p on p.id = c.party_id where c.org_id = ? and p.name = ?", String.class, org, st);
    }

    private String operation() {
        ok(post(gerant, "/api/imports/cash", "{\"fileName\":\"l.xlsx\",\"lines\":[{\"line\":2,\"values\":{\"name\":\"" + pot() + "\",\"amount\":\"10\"}}]}"));
        return jdbc.queryForObject("select number from cash_movement where org_id = ? and number is not null order by created_at desc limit 1", String.class, org);
    }

    private String pot() {
        String name = "Caisse " + UUID.randomUUID().toString().substring(0, 6);
        id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', ?, 'Banque X') returning id", org, name);
        return name;
    }

    @Test
    void usualConditions_areProposedToThisCompanyOnly_andAnOldContractStays() {
        String stranger = stranger(), first = ok(get(gerant, API + "/usual"));
        assertThat(JsonPath.<String>read(first, "$.subBasis")).isEqualTo("TTC");
        assertThat(num(first, "$.subRetention")).isEqualByComparingTo("5");
        refused(put(gerant, API + "/usual", LARGE), 409, "COMPANY_PROFILE_MISSING");
        jdbc.update("insert into company_profile (org_id, raison_sociale, matricule_fiscal, ville) values (?, 'SOC-A Travaux', '1234567/A/B/M/000', 'Ville Un')", org);
        contract("ST-1");
        ok(put(gerant, API + "/usual", LARGE));
        refused(put(gerant, API + "/usual", LARGE.replace(":15", ":80")), 400, "USUAL_INVALID");
        refused(put(gerant, API + "/usual", LARGE.replace("DEDUCT", "FREE")), 400, "USUAL_INVALID");
        contract("ST-2");
        assertThat(contractOf("ST-1")).isEqualTo("5.00 10.00 ASK");
        assertThat(contractOf("ST-2")).isEqualTo("10.00 15.00 DEDUCT");
        assertThat(num(ok(get(stranger, API + "/usual")), "$.subRetention")).isEqualByComparingTo("5");
        String finance = signIn(user("FINANCE", false));
        assertThat(num(ok(get(finance, API + "/usual")), "$.subBackDays")).isEqualByComparingTo("365");
        assertThat(put(finance, API + "/usual", LARGE).statusCode()).isEqualTo(403);
        assertThat(get(finance, API + "/numbers").statusCode()).isEqualTo(403);
    }

    @Test
    void theNumberOfEachPaper_hasItsLook_andTheCountGoesOn() {
        String year = String.valueOf(today.getYear());
        assertThat(operation()).isEqualTo("OP-" + year + "-0001");
        assertThat(JsonPath.<String>read(ok(put(gerant, API + "/numbers/OP", "{\"pattern\":\"{NUMERO}/CA/{ANNEE}\"}")), "$.example")).isEqualTo("0001/CA/" + year);
        assertThat(operation()).isEqualTo("0002/CA/" + year);
        refused(put(gerant, API + "/numbers/OP", "{\"pattern\":\"{CHANTIER}-{NUMERO}-{ANNEE}\"}"), 400, "NUMBER_PATTERN_INVALID");
        refused(put(gerant, API + "/numbers/XX", "{\"pattern\":\"{NUMERO}-{ANNEE}\"}"), 400, "NUMBER_PATTERN_INVALID");
        assertThat(JsonPath.<java.util.List<String>>read(ok(get(gerant, API + "/numbers")), "$[*].type")).containsExactly("BC", "BP", "OP", "RC", "PV");
    }

    @Test
    void theStatement_carriesTheCompany() throws Exception {
        jdbc.update("insert into company_profile (org_id, raison_sociale, matricule_fiscal, ville) values (?, 'SOC-A Travaux', '1234567/A/B/M/000', 'Ville Un')", org);
        contract("ST-1");
        UUID contract = id("select id from sub_contract where org_id = ?", org);
        PdfReader r = new PdfReader(bytes(gerant, "/api/subcontracts/" + contract + "/statement.pdf"));
        assertThat(new PdfTextExtractor(r).getTextFromPage(1)).contains("SOC-A Travaux", "MF 1234567/A/B/M/000", "Ville Un", "Relevé du sous-traitant");
    }
}
