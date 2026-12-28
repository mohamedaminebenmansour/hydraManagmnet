package tn.hydra.notice.push;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tn.hydra.support.WebCompany;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T339 (docs/modules/platform/prevenu.md, PT3): « C'est à vous » and « Votre demande a une réponse », for a request, an order, a payment and a signalement. Invented data only. */
class TurnNoticeTest extends WebCompany {

    private static final String PATH = "/api/notices/push", NEEDS = "/api/site-requests";
    private static final String TURN = "C'est à vous : une demande ou un signalement vous attend.", REPLY = "Votre demande a une réponse.", NO = "Une de vos demandes a été refusée.";
    private static final FalsePushService SERVICE = new FalsePushService();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry r) {
        r.add("hydra.jobs", () -> "false");
        r.add("hydra.push.key", () -> "invented secret of the tests");
        r.add("hydra.push.instead", SERVICE::url);
    }

    @Autowired private PushJob job;

    private UUID foremanId, pipe;
    private String foreman, buyer;

    @BeforeEach
    void people() {
        SERVICE.notices.clear();
        SERVICE.answers.clear();
        SERVICE.answer = 201;
        SERVICE.sendsTo = null;
        jdbc.update("delete from push_device");
        foreman = signIn(foremanId = person("CHEF_CHANTIER"));
        buyer = signIn(person("ACHAT"));
        pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T-200', 'Tube 200', 'ml', ?) returning id", org, gerantId);
        ok(put(gerant, PATH + "/settings", "{\"on\":true,\"from\":\"00:00\",\"to\":\"23:59\",\"sunday\":true}"));
    }

    @Test
    void aRequest_toWhoDecides_thenToWhoAsked_yes_andOrdered() {
        String lead = signIn(person("TEAM_LEAD"));
        FalsePushService.Browser asks = yes(lead), decides = yes(foreman), buys = yes(buyer), elsewhere = yes(stranger());
        String r = need(lead);
        look();
        look();
        assertThat(texts(decides)).containsExactly(TURN);
        assertThat(texts(asks)).as("what I just asked is not news for me").isEmpty();
        approve(r, "SITE_REQUEST", foreman, gerant);
        look();
        assertThat(texts(asks)).containsExactly(REPLY);
        assertThat(texts(buys)).as("the accepted request waits for the buyer").containsExactly(TURN);
        assertThat(texts(decides)).as("never twice").hasSize(1);

        String order = text(ok(post(buyer, NEEDS + "/" + r + "/order", "{\"key\":\"" + UUID.randomUUID() + "\"}")), "$.orderId");
        tenMinutes();
        look();
        assertThat(texts(asks)).as("a draft is not an answer").hasSize(1);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?::uuid", order);
        look();
        look();
        assertThat(texts(asks)).containsExactly(REPLY, REPLY);
        assertThat(texts(elsewhere)).isEmpty();
        assertThat(SERVICE.to(asks).toString() + SERVICE.to(decides) + SERVICE.to(buys)).doesNotContain("Tube", "PRJ", "30");
    }

    @Test
    void anOrder_toWhoValidates_thenToWhoWroteIt() {
        String chef = signIn(person("CHEF_PROJET")), head = signIn(person("DIRECTION"));
        FalsePushService.Browser first = yes(chef), boss = yes(head), mine = yes(buyer);
        String order = order();
        ok(post(buyer, "/api/purchase-orders/" + order + "/confirm", "{\"reason\":\"Essai\"}"));
        look();
        assertThat(texts(first)).containsExactly(TURN);
        assertThat(texts(boss)).as("not his turn yet").isEmpty();
        approve(order, "PURCHASE_ORDER", chef);
        look();
        assertThat(texts(boss)).containsExactly(TURN);
        assertThat(texts(mine)).as("not finished: no answer yet").isEmpty();
        approve(order, "PURCHASE_ORDER", head);
        look();
        assertThat(texts(first)).hasSize(1);
        assertThat(texts(mine)).containsExactly(REPLY);
    }

    @Test
    void aSignalement_toWhoReceivesIt_thenBackToWhoSaidIt() {
        FalsePushService.Browser boss = yes(gerant), chef = yes(foreman), other;
        UUID second = person("CONDUCTEUR");
        String repairs = signIn(second);
        other = yes(repairs);
        String t = problem(gerant, foremanId);
        look();
        assertThat(texts(chef)).containsExactly(TURN);
        assertThat(texts(boss)).isEmpty();

        // Given again five days later: it is new for the person who receives it.
        jdbc.update("update ticket set created_at = now() - interval '5 days' where id = ?::uuid", t);
        jdbc.update("update ticket_comment set created_at = now() - interval '5 days' where ticket_id = ?::uuid", t);
        ok(put(gerant, "/api/tickets/" + t, "{\"assignedToId\":\"" + second + "\"}"));
        look();
        assertThat(texts(other)).containsExactly(TURN);
        assertThat(texts(chef)).hasSize(1);

        ok(post(repairs, "/api/tickets/" + t + "/resolve", "{\"note\":\"Réparé\"}"));
        look();
        assertThat(texts(boss)).as("repaired: who said it looks").containsExactly(TURN);
        assertThat(texts(other)).hasSize(1);
    }

    @Test
    void aStepGivenLater_isNewForWhoReceivesIt() {
        String lead = signIn(person("TEAM_LEAD"));
        UUID second = person("CHEF_CHANTIER");
        String r = need(lead);
        FalsePushService.Browser new_ = yes(signIn(second));
        jdbc.update("update process_step_instance s set started_at = now() - interval '5 days', assignee_user_id = ? from process_instance i where i.id = s.instance_id and i.subject_id = ?::uuid and s.status = 'PENDING'", foremanId, r);
        look();
        assertThat(texts(new_)).isEmpty();
        UUID step = id("select s.id from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.status = 'PENDING'", r);
        UUID instance = id("select instance_id from process_step_instance where id = ?", step);
        ok(post(gerant, "/api/processes/" + instance + "/steps/" + step + "/reassign", "{\"userId\":\"" + second + "\"}"));
        look();
        look();
        assertThat(texts(new_)).containsExactly(TURN);
    }

    @Test
    void aPayment_approved_isToldToWhoAskedIt() {
        String money = signIn(person("FINANCE"));
        UUID supplier = party("SUPPLIER", "ST-1");
        FalsePushService.Browser desk = yes(money);
        ok(post(money, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"fromPotId\":\"" + bank + "\",\"amount\":900,\"date\":\"" + today + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + supplier + "\",\"label\":\"Travaux\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}"));
        String payment = id("select id from cash_movement where org_id = ? and amount = 900", org).toString();
        approve(payment, "CASH_MOVEMENT", money, gerant);
        assertThat(jdbc.queryForObject("select status from process_instance where subject_id = ?::uuid", String.class, payment)).isEqualTo("COMPLETED");
        jdbc.update("update process_step_instance s set completed_by = ? from process_instance i where i.id = s.instance_id and i.subject_id = ?::uuid and s.step_key = 'POST'", gerantId, payment);
        look();
        assertThat(texts(desk)).containsExactly(REPLY);
    }

    @Test
    void aRefusal_isSaidOnce() {
        String lead = signIn(person("TEAM_LEAD"));
        FalsePushService.Browser asks = yes(lead);
        String r = need(lead);
        UUID step = id("select s.id from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid and s.status = 'PENDING'", r);
        ok(post(foreman, "/api/processes/" + id("select instance_id from process_step_instance where id = ?", step) + "/steps/" + step + "/reject", "{\"comment\":\"Pas besoin\"}"));
        look();
        tenMinutes();
        look();
        assertThat(texts(asks)).containsExactly(NO);
    }

    // ── the words of this story ──

    private UUID person(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private String need(String who) {
        String id = UUID.randomUUID().toString();
        ok(form(who, NEEDS, "request", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"MATERIAL\",\"itemId\":\"" + pipe + "\",\"quantity\":30}", "files", "image/png", 0));
        return id;
    }

    private String order() {
        return text(ok(post(buyer, "/api/purchase-orders", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + party("SUPPLIER", "Fournisseur A") + "\",\"lines\":[{\"itemId\":\"" + pipe
                + "\",\"qtyOrdered\":6000,\"uom\":\"ml\",\"unitPrice\":100}]}")), "$.id");
    }

    private String problem(String who, UUID to) {
        return text(ok(post(who, "/api/tickets", "{\"title\":\"Clôture ouverte\",\"type\":\"PROBLEME\",\"category\":\"AUTRE\",\"projectId\":\"" + site + "\",\"assignedToId\":\"" + to + "\"}")), "$.id");
    }

    private FalsePushService.Browser yes(String session) {
        FalsePushService.Browser b = SERVICE.browser();
        ok(post(session, PATH + "/devices", b.json()));
        return b;
    }

    private void look() { job.turn(Instant.now()); }

    private void tenMinutes() { jdbc.update("update notice_sent set last_try = last_try - interval '10 minutes' where org_id = ?", org); }

    private List<String> texts(FalsePushService.Browser b) { return SERVICE.to(b).stream().map(n -> JsonPath.<String>read(n, "$.text")).toList(); }
}
