package tn.hydra.cash.ledger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** D354: above the limit of the company, only the gérant sends money to the account of a partner. Several transfers of a month are one. */
class PartnerTransferTest extends WebCompany {

    private static final String SETTINGS = "/api/cash/settings";

    private String finance, second;
    private UUID partner;

    @BeforeEach
    void company() {
        jdbc.update("insert into company_profile (org_id, raison_sociale, cash_self_post_limit) values (?, 'SOC-A', 100000)", org);
        finance = member("FINANCE", site);
        second = member("FINANCE", otherSite);
        partner = current("Associé MO-A");
    }

    @Test
    void aLargeTransfer_isPostedByTheGerantOnly_andWaitsInHisActions() {
        String large = draft(finance, partner, 6000);
        refused(post(finance, "/api/cash/movements/" + large + "/post", "{}"), 409, "PARTNER_TRANSFER_LIMIT");
        refused(post(second, "/api/cash/movements/" + large + "/post", "{}"), 409, "PARTNER_TRANSFER_LIMIT");
        assertThat(ok(get(gerant, "/api/my-actions?size=100&type=MONEY_CHECK"))).contains(large);
        assertThat(ok(get(second, "/api/my-actions?size=100&type=MONEY_CHECK"))).doesNotContain(large);
        ok(post(gerant, "/api/cash/movements/" + large + "/post", "{}"));
        assertThat(status(large)).isEqualTo("POSTED");
    }

    @Test
    void upToTheLimit_financeSendsAlone_andSeveralTransfersAreCountedTogether() {
        ok(post(finance, "/api/cash/movements/" + draft(finance, partner, 3000) + "/post", "{}"));
        refused(post(finance, "/api/cash/movements/" + draft(finance, partner, 3000) + "/post", "{}"), 409, "PARTNER_TRANSFER_LIMIT");
        ok(post(finance, "/api/cash/movements/" + draft(finance, current("Associé MO-B"), 3000) + "/post", "{}"));       // another partner, his own total
        UUID box = id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse centrale') returning id", org);
        ok(post(finance, "/api/cash/movements/" + draft(finance, box, 20000) + "/post", "{}"));                         // our own box is not a partner
    }

    @Test
    void theForm_saysIt_beforeSending() {
        String said = ok(get(finance, "/api/cash/operations/check?kind=TRANSFER&amount=6000&fromPotId=" + bank + "&toPotId=" + partner + "&date=" + today));
        assertThat(said).contains("le gérant valide");
        assertThat(text(said, "$.canPost")).isEqualTo("false");
    }

    @Test
    void theLimit_isChangedByTheCompany_andOnlyForItself() {
        String other = stranger();
        assertThat(num(ok(get(gerant, SETTINGS)), "$.partnerTransferLimit")).isEqualByComparingTo("5000");
        assertThat(put(finance, SETTINGS, limit(9000)).statusCode()).isEqualTo(403);
        ok(put(gerant, SETTINGS, limit(9000)));
        assertThat(num(ok(get(finance, SETTINGS)), "$.partnerTransferLimit")).isEqualByComparingTo("9000");
        assertThat(num(ok(get(other, SETTINGS)), "$.partnerTransferLimit")).isEqualByComparingTo("5000");
        ok(post(finance, "/api/cash/movements/" + draft(finance, partner, 6000) + "/post", "{}"));
        refused(put(gerant, SETTINGS, limit(-1)), 400, "LIMIT_INVALID");
    }

    /** Taking back what a partner lent is money sent to him. */
    @Test
    void aReversal_towardsThePartner_followsTheSameLimit() {
        UUID role = id("insert into role (org_id, code, label, scope_type) values (?, 'ANNULER', 'Annule des opérations', 'ALL') returning id", org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'CASH_VOID')", role);
        UUID who = user("FINANCE", false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        String corrects = signIn(who);
        String lent = text(ok(post(gerant, "/api/cash/movements", body(partner, bank, 6000))), "$.id");
        ok(post(gerant, "/api/cash/movements/" + lent + "/post", "{}"));
        refused(post(corrects, "/api/cash/movements/" + lent + "/reverse", "{\"reason\":\"Erreur de compte\"}"), 409, "PARTNER_TRANSFER_LIMIT");
        ok(post(gerant, "/api/cash/movements/" + lent + "/reverse", "{\"reason\":\"Erreur de compte\"}"));
    }

    private String limit(int partnerLimit) { return "{\"selfPostLimit\":100000,\"bankCreateControl\":\"REVIEW\",\"partnerTransferLimit\":" + partnerLimit + "}"; }

    private UUID current(String name) { return id("insert into cash_pot (org_id, type, name, current_of) values (?, 'CURRENT', ?, 'ASSOCIATE') returning id", org, name); }

    private String draft(String who, UUID to, int amount) { return text(ok(post(who, "/api/cash/movements", body(bank, to, amount))), "$.id"); }

    private String body(UUID from, UUID to, int amount) {
        return "{\"movementType\":\"TRANSFER\",\"amount\":" + amount + ",\"movementDate\":\"" + today + "\",\"fromPotId\":\"" + from + "\",\"toPotId\":\"" + to + "\",\"label\":\"Compte courant\"}";
    }

    private String status(String id) { return jdbc.queryForObject("select status from cash_movement where id = ?::uuid", String.class, id); }
}
