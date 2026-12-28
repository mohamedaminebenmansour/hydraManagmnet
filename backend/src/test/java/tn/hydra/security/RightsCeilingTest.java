package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** People and roles managed by somebody who is not the gérant: inside their own rights, and what is taken away stops at once. */
class RightsCeilingTest extends WebCompany {

    private UUID role(String label, String scope, String... rights) {
        String list = rights.length == 0 ? "" : "\"" + String.join("\",\"", rights) + "\"";
        return UUID.fromString(text(ok(post(gerant, "/api/roles", "{\"label\":\"" + label + "\",\"permissionCodes\":[" + list + "],\"scope\":\"" + scope + "\"}")), "$.id"));
    }

    private UUID holder(UUID role) {
        UUID person = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", person, role);
        return person;
    }

    private UUID holder(String systemRole) { return holder(id("select id from role where org_id is null and code = ?", systemRole)); }

    private String newPerson(String... codes) {
        return "{\"fullName\":\"MO-N\",\"email\":\"" + UUID.randomUUID() + "@hydra.test\",\"roleCodes\":[\"" + String.join("\",\"", codes) + "\"]}";
    }

    @Test
    void aPersonWhoCreatesAccounts_givesOnlyWhatTheyHold() {
        role("Lecteur", "ASSIGNED", "PROJECT_READ");
        role("Lecteur partout", "ALL", "PROJECT_READ");
        String helper = signIn(holder(role("Accueil", "ASSIGNED", "USER_CREATE", "PROJECT_READ")));
        refused(post(helper, "/api/users", newPerson("OWNER")), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/users", newPerson("FINANCE")), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/users", newPerson("LECTEUR", "FINANCE")), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/users", newPerson("LECTEUR_PARTOUT")), 409, "MORE_THAN_YOURS");
        ok(post(helper, "/api/users", newPerson("LECTEUR")));
        ok(post(gerant, "/api/users", newPerson("OWNER")));
    }

    @Test
    void theRoleOfTheGerant_isGivenOnlyByWhoHasIt() {
        List<String> all = jdbc.queryForList("select id from permission", String.class);
        String equal = signIn(holder(role("Tout", "ALL", all.toArray(String[]::new))));
        refused(post(equal, "/api/users", newPerson("OWNER")), 409, "MORE_THAN_YOURS");
        ok(post(equal, "/api/users", newPerson("FINANCE")));
        ok(post(signIn(holder("OWNER")), "/api/users", newPerson("OWNER")));
    }

    @Test
    void rolesOfAPerson_changeOnlyInsideMyRights_beforeAndAfter() {
        role("Lecteur", "ASSIGNED", "PROJECT_READ");
        UUID finance = holder("FINANCE");
        UUID small = holder(role("Petit", "ASSIGNED", "PROJECT_READ"));
        String helper = signIn(holder(role("Droits", "ASSIGNED", "ROLE_ASSIGN", "PROJECT_READ")));
        refused(put(helper, "/api/users/" + finance + "/roles", "{\"roleCodes\":[\"LECTEUR\"]}"), 409, "MORE_THAN_YOURS");
        refused(put(helper, "/api/users/" + small + "/roles", "{\"roleCodes\":[\"FINANCE\"]}"), 409, "MORE_THAN_YOURS");
        ok(put(helper, "/api/users/" + small + "/roles", "{\"roleCodes\":[\"LECTEUR\"]}"));
    }

    @Test
    void aRole_isWrittenInsideMyRights_andNeverMyOwn() {
        UUID mine = role("Metiers", "ASSIGNED", "ROLE_MANAGE", "PROJECT_READ");
        UUID small = role("Petit", "ASSIGNED", "PROJECT_READ");
        UUID big = role("Grand", "ASSIGNED", "CASH_POST");
        UUID finance = id("select id from role where org_id is null and code = 'FINANCE'");
        String helper = signIn(holder(mine));
        refused(put(helper, "/api/roles/" + mine, "{\"label\":\"Metiers\",\"permissionCodes\":[\"PROJECT_READ\"],\"confirm\":true}"), 409, "OWN_ROLE");
        refused(put(helper, "/api/roles/" + small, "{\"label\":\"Petit\",\"permissionCodes\":[\"PROJECT_READ\",\"CASH_POST\"]}"), 409, "MORE_THAN_YOURS");
        refused(put(helper, "/api/roles/" + small, "{\"label\":\"Petit\",\"permissionCodes\":[\"PROJECT_READ\"],\"scope\":\"ALL\"}"), 409, "MORE_THAN_YOURS");
        refused(put(helper, "/api/roles/" + big, "{\"label\":\"Grand\",\"permissionCodes\":[]}"), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/roles", "{\"label\":\"Neuf\",\"permissionCodes\":[\"CASH_POST\"]}"), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/roles/" + finance + "/duplicate", "{\"label\":\"Copie\"}"), 409, "MORE_THAN_YOURS");
        ok(put(helper, "/api/roles/" + small, "{\"label\":\"Petit bis\",\"permissionCodes\":[\"PROJECT_READ\"]}"));
        ok(post(helper, "/api/roles", "{\"label\":\"Neuf\",\"permissionCodes\":[\"PROJECT_READ\"]}"));
    }

    @Test
    void nobodyOpensTheAccount_ofAPersonWithMoreRights() {
        UUID finance = holder("FINANCE");
        UUID small = holder(role("Petit", "ASSIGNED", "PROJECT_READ"));
        String helper = signIn(holder(role("Comptes", "ASSIGNED", "USER_UPDATE", "PROJECT_READ")));
        refused(post(helper, "/api/users/" + finance + "/reset-password", "{}"), 409, "MORE_THAN_YOURS");
        refused(put(helper, "/api/users/" + finance, "{\"fullName\":\"MO-F\",\"password\":\"une longue phrase de passe 7\"}"), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/phones/codes", "{\"person\":\"" + finance + "\"}"), 409, "MORE_THAN_YOURS");
        refused(post(helper, "/api/second-step/people/" + finance + "/reset", "{}"), 409, "MORE_THAN_YOURS");
        ok(put(helper, "/api/users/" + finance, "{\"fullName\":\"MO-F\"}"));
        assertThat(text(ok(post(helper, "/api/users/" + small + "/reset-password", "{}")), "$.temporaryPassword")).isNotBlank();
        ok(post(helper, "/api/phones/codes", "{\"person\":\"" + small + "\"}"));
        assertThat(text(ok(post(gerant, "/api/users/" + finance + "/reset-password", "{}")), "$.temporaryPassword")).isNotBlank();
    }

    @Test
    void aRightTakenFromARole_stopsInTheOpenSession() {
        UUID caisse = role("Caisse", "ALL", "CASH_READ", "PROJECT_READ");
        UUID other = role("Autre", "ALL", "PROJECT_READ");
        String person = signIn(holder(caisse)), bystander = signIn(holder(other));
        ok(get(person, "/api/cash/movements"));
        ok(put(gerant, "/api/roles/" + caisse, "{\"label\":\"Caisse bis\",\"permissionCodes\":[\"CASH_READ\",\"PROJECT_READ\"],\"confirm\":true}"));
        ok(get(person, "/api/cash/movements"));                      // only the name changed
        ok(put(gerant, "/api/roles/" + caisse, "{\"label\":\"Caisse bis\",\"permissionCodes\":[\"PROJECT_READ\"],\"confirm\":true}"));
        assertThat(get(person, "/api/cash/movements").statusCode()).isEqualTo(401);
        ok(get(bystander, "/api/projects"));
        ok(get(gerant, "/api/roles"));
        ok(put(gerant, "/api/roles/" + other, "{\"label\":\"Autre\",\"permissionCodes\":[\"PROJECT_READ\"],\"scope\":\"ASSIGNED\",\"confirm\":true}"));
        ok(get(bystander, "/api/projects"));                         // the chantiers are read at each call: nobody is signed out
    }

    @Test
    void copiesOfTwoIncompatibleRoles_askTheSameReason() {
        String finance = text(ok(post(gerant, "/api/roles/" + id("select id from role where org_id is null and code = 'FINANCE'") + "/duplicate", "{\"label\":\"Argent\"}")), "$.code");
        String buyer = text(ok(post(gerant, "/api/roles/" + id("select id from role where org_id is null and code = 'ACHAT'") + "/duplicate", "{\"label\":\"Commandes\"}")), "$.code");
        role("Lecteur", "ASSIGNED", "PROJECT_READ");
        refused(post(gerant, "/api/users", newPerson(finance, buyer)), 409, "TOXIC_PAIR");
        refused(post(gerant, "/api/users", newPerson("FINANCE", buyer)), 409, "TOXIC_PAIR");
        ok(post(gerant, "/api/users", newPerson(finance, "LECTEUR")));
        ok(post(gerant, "/api/users", newPerson(finance, buyer).replace("}", ",\"overrideReason\":\"Bureau de deux personnes\"}")));
    }

    @Test
    void theBankOfTheCompany_isReadByWhoManagesIt() {
        jdbc.update("insert into company_profile (org_id, pays, raison_sociale, banque, rib, capital) values (?, 'TN', 'SOC-A', 'Banque X', '00000000000000000000', 1000)", org);
        String manager = ok(get(gerant, "/api/company")), worker = ok(get(signIn(holder("SOUS_TRAITANT")), "/api/company"));
        assertThat(text(manager, "$.banque")).isEqualTo("Banque X");
        assertThat(text(worker, "$.raisonSociale")).isEqualTo("SOC-A");
        for (String field : List.of("banque", "rib", "ribFormate", "iban", "capital")) assertThat(text(worker, "$." + field)).as(field).isNull();
        assertThat(JsonPath.<List<?>>read(worker, "$.manquants")).isEmpty();
    }

    @Test
    void anAddressOfAnotherCompany_isNotSaidToExist() {
        UUID mine = org;
        String theirs = jdbc.queryForObject("select email from app_user where id = ?", String.class, company("SOC-B"));
        org = mine;
        var r = post(gerant, "/api/users", newPerson("MAGASIN").replaceAll("\"email\":\"[^\"]+\"", "\"email\":\"" + theirs + "\""));
        refused(r, 409, "EMAIL_EXISTS");
        assertThat(r.body()).doesNotContain("existe déjà");
    }
}
