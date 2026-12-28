package tn.hydra.cash.movement;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D354: an operation uses the boxes and the chantiers of the person who writes it, sends it or posts it. */
class DraftOfMyChantierTest extends WebCompany {

    private static final String DRAFTS = "/api/cash/movements", FORM = "/api/cash/operations";

    private String chef;
    private UUID box, otherBox;

    @BeforeEach
    void twoChantiers() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        chef = member("CHEF_PROJET", site);
        box = box(site, "Caisse PRJ-A");
        otherBox = box(otherSite, "Caisse PRJ-B");
    }

    @Test
    void aDraft_isWritten_onlyOnMyChantierAndMyBox() {
        ok(post(chef, DRAFTS, out(box, site, 100)));
        ok(post(chef, DRAFTS, out(bank, site, 100)));                       // an account of the company: its name is offered in the form
        refused(post(chef, DRAFTS, out(otherBox, site, 100)), 404, "POT_NOT_FOUND");
        refused(post(chef, DRAFTS, out(box, otherSite, 100)), 404, "PROJECT_NOT_FOUND");
        refused(post(chef, DRAFTS, transfer(box, otherBox, 100)), 404, "POT_NOT_FOUND");
        refused(post(chef, FORM, form("OUT", false, otherBox, null, site, null)), 404, "POT_NOT_FOUND");
        assertThat(count(otherBox)).isEqualTo(1);                           // its opening only
    }

    @Test
    void aDraft_ofAnotherChantier_isNotChanged() {
        String theirs = text(ok(post(gerant, DRAFTS, out(otherBox, otherSite, 100))), "$.id");
        refused(put(chef, DRAFTS + "/" + theirs, out(box, site, 900)), 404, "MOVEMENT_NOT_FOUND");
        refused(post(chef, FORM, form("OUT", false, box, null, site, theirs)), 404, "MOVEMENT_NOT_FOUND");
        assertThat(jdbc.queryForObject("select amount from cash_movement where id = ?::uuid", java.math.BigDecimal.class, theirs)).isEqualByComparingTo("100");

        String mine = text(ok(post(chef, DRAFTS, out(box, site, 100))), "$.id");
        refused(put(chef, DRAFTS + "/" + mine, out(otherBox, site, 100)), 404, "POT_NOT_FOUND");
        refused(put(chef, DRAFTS + "/" + mine, out(box, otherSite, 100)), 404, "PROJECT_NOT_FOUND");
        ok(put(chef, DRAFTS + "/" + mine, out(box, site, 120)));
    }

    @Test
    void aPayment_isSent_onlyFromMyChantierAndMyBox() {
        ok(post(chef, FORM, form("OUT", true, box, null, site, null)));
        refused(post(chef, FORM, form("OUT", true, otherBox, null, site, null)), 404, "POT_NOT_FOUND");
        refused(post(chef, FORM, form("OUT", true, box, null, otherSite, null)), 404, "PROJECT_NOT_FOUND");
    }

    /** Who posts for one chantier: the right to post is asked on the chantier of the operation. */
    @Test
    void anOperation_isPosted_onlyOnMyChantierAndMyBox() {
        UUID role = id("insert into role (org_id, code, label, scope_type) values (?, 'CAISSIER', 'Caissier du chantier', 'ASSIGNED') returning id", org);
        for (String p : new String[] {"CASH_READ", "CASH_DRAFT", "CASH_POST"}) jdbc.update("insert into role_permission (role_id, permission_id) values (?, ?)", role, p);
        UUID who = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        String cashier = signIn(who);

        String theirs = text(ok(post(gerant, DRAFTS, in(otherBox, otherSite, 100))), "$.id");
        refused(post(cashier, DRAFTS + "/" + theirs + "/post", "{}"), 404, "MOVEMENT_NOT_FOUND");
        String toThem = text(ok(post(gerant, DRAFTS, "{\"movementType\":\"TRANSFER\",\"amount\":50,\"movementDate\":\"" + today + "\",\"projectId\":\"" + site + "\",\"fromPotId\":\"" + box + "\",\"toPotId\":\"" + otherBox + "\"}")), "$.id");
        refused(post(cashier, DRAFTS + "/" + toThem + "/post", "{}"), 404, "POT_NOT_FOUND");
        String mine = text(ok(post(gerant, DRAFTS, in(box, site, 100))), "$.id");
        ok(post(cashier, DRAFTS + "/" + mine + "/post", "{}"));
        assertThat(jdbc.queryForObject("select status from cash_movement where id = ?::uuid", String.class, theirs)).isEqualTo("DRAFT");
    }

    /** A person who reads every chantier writes only where a role gives the right to write. */
    @Test
    void readingEveryChantier_isNotWritingEverywhere() {
        UUID who = user("CHEF_PROJET", false);
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = 'COMPTABLE_EXT'", who);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        String both = signIn(who);
        ok(post(both, DRAFTS, out(box, site, 100)));
        refused(post(both, DRAFTS, out(box, otherSite, 100)), 404, "PROJECT_NOT_FOUND");
        refused(post(both, DRAFTS, out(otherBox, site, 100)), 404, "POT_NOT_FOUND");
    }

    @Test
    void anotherCompany_isUnknown_evenToItsGerant() {
        String stranger = stranger();
        UUID mine = org;
        String draft = text(ok(post(gerant, DRAFTS, out(box, site, 100))), "$.id");
        refused(put(stranger, DRAFTS + "/" + draft, out(box, site, 200)), 404, "MOVEMENT_NOT_FOUND");
        refused(post(stranger, DRAFTS + "/" + draft + "/post", "{}"), 404, "MOVEMENT_NOT_FOUND");
        UUID theirOrg = jdbc.queryForObject("select id from organization where name like 'SOC-B%' order by created_at desc limit 1", UUID.class);
        UUID theirBank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-9', 'Banque Y') returning id", theirOrg);
        refused(post(stranger, DRAFTS, out(theirBank, site, 100)), 404, "PROJECT_NOT_FOUND");
        assertThat(post(stranger, DRAFTS, out(box, null, 100)).statusCode()).isBetween(400, 404);
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ?", Integer.class, theirOrg)).isZero();
        assertThat(org).isEqualTo(mine);
    }

    private UUID box(UUID project, String name) {
        UUID pot = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, ?) returning id", org, project, name);
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, created_by) values (?, 'IN', 5000, 'TND', current_date, ?, ?, 'POSTED', ?) returning id",
                org, pot, project, gerantId);
        return pot;
    }

    private int count(UUID pot) { return jdbc.queryForObject("select count(*) from cash_movement where from_pot_id = ? or to_pot_id = ?", Integer.class, pot, pot); }

    private String out(UUID from, UUID project, int amount) { return body("OUT", "\"fromPotId\":\"" + from + "\"", project, amount); }

    private String in(UUID to, UUID project, int amount) { return body("IN", "\"toPotId\":\"" + to + "\"", project, amount); }

    private String transfer(UUID from, UUID to, int amount) { return body("TRANSFER", "\"fromPotId\":\"" + from + "\",\"toPotId\":\"" + to + "\"", null, amount); }

    private String body(String type, String pots, UUID project, int amount) {
        return "{\"movementType\":\"" + type + "\",\"amount\":" + amount + ",\"movementDate\":\"" + today + "\"," + pots + (project == null ? "" : ",\"projectId\":\"" + project + "\"") + ",\"label\":\"X\"}";
    }

    private String form(String kind, boolean send, UUID from, UUID to, UUID project, String replaces) {
        return "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"" + kind + "\",\"send\":" + send + ",\"amount\":100,\"date\":\"" + today + "\",\"fromPotId\":\"" + from + "\"" + (to == null ? "" : ",\"toPotId\":\"" + to + "\"")
                + ",\"projectId\":\"" + project + "\"" + (replaces == null ? "" : ",\"replaces\":\"" + replaces + "\"") + ",\"label\":\"Gants\",\"paymentMode\":\"ESPECE\",\"noInvoiceReason\":\"Ticket\"}";
    }
}
