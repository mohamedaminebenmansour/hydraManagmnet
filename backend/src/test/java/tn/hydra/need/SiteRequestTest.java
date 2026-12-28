package tn.hydra.need;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T164 (docs/modules/field/besoin.md): « J'ai besoin de… », from the phone of the chef d'équipe to its end. Invented data only. */
class SiteRequestTest extends WebCompany {

    private static final String PATH = "/api/site-requests";

    private String lead, foreman, chef, keeper, buyer;
    private UUID leadId, keeperId, chefId, coupling, pipe, siteStore, central;

    @BeforeEach
    void people() {
        leadId = person("TEAM_LEAD", site);
        lead = signIn(leadId);
        foreman = member("CHEF_CHANTIER", site);
        chefId = person("CHEF_PROJET", site);
        chef = signIn(chefId);
        keeperId = person("MAGASIN", site);
        keeper = signIn(keeperId);
        buyer = member("ACHAT", site);
        coupling = item("Manchon 63", "u");
        pipe = item("Tube 200", "ml");
        siteStore = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        central = id("insert into stock_location (org_id, type, name, created_by) values (?, 'CENTRAL', 'Dépôt central', ?) returning id", org, gerantId);
    }

    // ── DM1, DM3: who decides, and how it ends ──

    @Test
    void twentyCouplingsInTheStore_nobodyIsAsked_theStorekeeperGivesThem() {
        stock(coupling, siteStore, 50);
        String r = need(lead, "MATERIAL", coupling, "20");
        assertThat(state(lead, r)).isEqualTo("SERVE");
        assertThat(where(lead, r)).startsWith("Accepté, à préparer au dépôt : ").contains(name(keeperId));
        assertThat(waiting(keeper, "SITE_NEED")).isEqualTo(1);
        String key = UUID.randomUUID().toString();
        ok(post(keeper, PATH + "/" + r + "/give", "{\"key\":\"" + key + "\",\"locationId\":\"" + siteStore + "\"}"));
        ok(post(keeper, PATH + "/" + r + "/give", "{\"key\":\"" + key + "\",\"locationId\":\"" + siteStore + "\"}"));   // the network sent it twice
        assertThat(where(lead, r)).isEqualTo("Donné au dépôt.");
        assertThat(balance(coupling, siteStore)).isEqualByComparingTo("30");
        assertThat(jdbc.queryForObject("select receiver from stock_exit where id = ?::uuid", String.class, key)).isEqualTo(name(leadId));
        assertThat(waiting(keeper, "SITE_NEED")).isZero();
        // The exit is taken back: the request is open again by itself, with an owner.
        UUID move = jdbc.queryForObject("select move_id from stock_exit_line where exit_id = ?::uuid", UUID.class, key);
        ok(post(keeper, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Mauvais matériel\"}"));
        assertThat(state(lead, r)).isEqualTo("SERVE");
    }

    @Test
    void sixHundredMetresOfPipe_climbByTheirValue_thenTheBuyerOrders() {
        bought(pipe, "60", "10");
        String r = need(lead, "MATERIAL", pipe, "600");                                  // 36 000 TND
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER PENDING");
        yes(foreman, r);
        yes(chef, r);
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER DONE", "CHEF_PROJET DONE", "OWNER PENDING");
        assertThat(state(lead, r)).isEqualTo("DECIDE");
        yes(gerant, r);
        assertThat(where(lead, r)).startsWith("Accepté, à commander : ");
        String key = "{\"key\":\"" + UUID.randomUUID() + "\"}";
        String order = text(ok(post(buyer, PATH + "/" + r + "/order", key)), "$.orderId");
        assertThat(text(ok(post(buyer, PATH + "/" + r + "/order", key)), "$.orderId")).isEqualTo(order);
        assertThat(jdbc.queryForObject("select count(*) from purchase_order_line where purchase_order_id = ?::uuid and qty_ordered = 600", Integer.class, order)).isEqualTo(1);
        assertThat(where(lead, r)).startsWith("Commande en préparation : ");             // a draft is not an order: it still has an owner
        jdbc.update("update purchase_order set status = 'CONFIRMED', expected_at = date '2030-03-15' where id = ?::uuid", order);
        assertThat(where(lead, r)).isEqualTo("Commandé, livraison prévue le 15/03/2030.");
        jdbc.update("update purchase_order set status = 'CANCELLED' where id = ?::uuid", order);
        assertThat(where(lead, r)).startsWith("Accepté, à commander : ");
    }

    /** T335: « Terminée » only when it is delivered or answered. The order waits for its visa, then it is ordered, then it comes, in one or two times. */
    @Test
    void anOrder_isNotTheEnd_theDeliveryIs() {
        bought(coupling, "10", "1");
        String r = need(lead, "MATERIAL", coupling, "20");
        yes(foreman, r);
        ok(post(keeper, PATH + "/" + r + "/to-buy", "{}"));
        String order = text(ok(post(buyer, PATH + "/" + r + "/order", "{\"key\":\"" + UUID.randomUUID() + "\"}")), "$.orderId");
        orderIs(order, "PENDING_APPROVAL");
        assertThat(state(lead, r)).isEqualTo("SERVE");
        assertThat(where(lead, r)).startsWith("Commande à valider");
        assertThat(waiting(buyer, "SITE_NEED")).as("the buyer has done his part").isZero();
        assertThat(num(ok(get(buyer, PATH + "?view=todo")), "$.total")).isEqualByComparingTo("0");
        assertThat(num(ok(get(lead, PATH + "?view=mine&state=OPEN")), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(lead, PATH + "?state=ORDER_VISA")), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(lead, PATH + "?state=DONE")), "$.total")).isEqualByComparingTo("0");
        refused(post(lead, PATH + "/" + r + "/cancel", "{}"), 409, "REQUEST_STARTED");
        refused(post(buyer, PATH + "/" + r + "/order", "{\"key\":\"" + UUID.randomUUID() + "\"}"), 409, "REQUEST_ORDERED");

        orderIs(order, "CONFIRMED");
        assertThat(state(lead, r)).isEqualTo("SERVE");
        assertThat(where(lead, r)).isEqualTo("Commandé, sans date de livraison.");
        delivered(order, 12);
        assertThat(state(lead, r)).isEqualTo("SERVE");
        assertThat(where(lead, r)).isEqualTo("Commandé, une partie est livrée, sans date pour le reste.");
        UUID last = delivered(order, 8);
        assertThat(state(lead, r)).isEqualTo("DONE");
        assertThat(where(lead, r)).startsWith("Livré le ");
        jdbc.update("update bon_livraison set status = 'CANCELLED' where id = ?", last);
        assertThat(state(lead, r)).as("a delivery taken back opens it again").isEqualTo("SERVE");

        orderIs(order, "CLOSED");                                                         // the rest will not come
        assertThat(where(lead, r)).startsWith("Accepté, à commander : ").contains("Déjà servi : 12 sur 20.");
        assertThat(waiting(buyer, "SITE_NEED")).isEqualTo(1);
    }

    /** What was asked in words has no quantity to compare; and who serves may say it came, when nobody writes the delivery. */
    @Test
    void anOrderInWords_waitsForItsDelivery_orForAWord() {
        List<String> two = List.of(need(lead, "OTHER", "Une cabane", null, ""), need(lead, "OTHER", "Un portail", null, ""));
        for (String r : two) {
            UUID order = order(site, coupling, "1", "10", "CONFIRMED");
            jdbc.update("update site_request set status = 'ACCEPTED', serve = 'BUY', accepted_at = now() where id = ?::uuid", r);
            jdbc.update("insert into site_request_act (id, org_id, request_id, kind, order_id, created_by) values (?, ?, ?::uuid, 'ORDER', ?, ?)", UUID.randomUUID(), org, r, order, gerantId);
            assertThat(state(lead, r)).isEqualTo("SERVE");
            assertThat(where(lead, r)).startsWith("Commandé");
            if (r.equals(two.getFirst())) delivered(order.toString(), 1);
            else ok(post(buyer, PATH + "/" + r + "/say", "{\"key\":\"" + UUID.randomUUID() + "\",\"words\":\"Arrivé ce matin\"}"));
            assertThat(state(lead, r)).isEqualTo("DONE");
        }
    }

    /** Ordered and in time is not late; its day passed is late. The voice that became this request is kept until it came. */
    @Test
    void ordered_isLateOnlyWhenItsDayHasPassed() {
        bought(coupling, "10", "1");
        String r = need(lead, "MATERIAL", coupling, "20", ",\"urgent\":true");
        jdbc.update("update site_request set status = 'ACCEPTED', serve = 'BUY', accepted_at = now() - interval '9 days', created_at = now() - interval '9 days' where id = ?::uuid", r);
        UUID order = order(site, coupling, "20", "10", "CONFIRMED");
        jdbc.update("insert into site_request_act (id, org_id, request_id, kind, quantity, order_id, created_by) values (?, ?, ?::uuid, 'ORDER', 20, ?, ?)", UUID.randomUUID(), org, r, order, gerantId);
        for (int days : new int[] {5, -1}) {
            jdbc.update("update purchase_order set expected_at = current_date + ? where id = ?", days, order);
            assertThat(JsonPath.<Boolean>read(ok(get(lead, PATH + "/" + r)), "$.row.late")).isEqualTo(days < 0);
        }
    }

    private void orderIs(String order, String status) { jdbc.update("update purchase_order set status = ? where id = ?::uuid", status, order); }

    private UUID delivered(String order, int quantity) {
        UUID paper = id("insert into bon_livraison (org_id, project_id, bc_id, location_id, status, received_at, created_by) values (?, ?, ?::uuid, ?, 'POSTED', now(), ?) returning id", org, site, order, siteStore, gerantId);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by) select org_id, ?, id, item_id, ?, uom, created_by from purchase_order_line where purchase_order_id = ?::uuid",
                paper, quantity, order);
        return paper;
    }

    @Test
    void aPartIsGiven_theRestIsSent_neverMoreThanAsked() {
        stock(coupling, siteStore, 5);
        stock(coupling, central, 100);
        bought(coupling, "10", "1");
        String r = need(lead, "MATERIAL", coupling, "20");
        yes(foreman, r);
        for (String more : new String[] {"", "&kind=MATERIAL", "&state=OPEN", "&projectId=" + site}) {
            assertThat(num(ok(get(keeper, PATH + "?view=todo" + more)), "$.total")).as("« À servir par moi »" + more).isEqualByComparingTo("1");
        }
        ok(serve(keeper, r, "give", siteStore, "5"));
        assertThat(where(lead, r)).contains("Déjà servi : 5 sur 20.");
        refused(serve(keeper, r, "move", central, "16"), 400, "MORE_THAN_ASKED");
        ok(serve(keeper, r, "move", central, "15"));
        assertThat(where(lead, r)).isEqualTo("Envoyé au dépôt du chantier.");
        assertThat(balance(coupling, siteStore)).isEqualByComparingTo("15");
        refused(serve(keeper, r, "give", siteStore, "1"), 409, "REQUEST_NOT_OPEN");
    }

    @Test
    void theStoreDoesNotHaveIt_theBuyerDoes() {
        bought(coupling, "10", "1");
        stock(coupling, central, 3);
        String r = need(lead, "MATERIAL", coupling, "20");
        yes(foreman, r);
        assertThat(waiting(buyer, "SITE_NEED")).isZero();
        ok(post(keeper, PATH + "/" + r + "/to-buy", "{}"));
        assertThat(waiting(keeper, "SITE_NEED")).isZero();
        assertThat(waiting(buyer, "SITE_NEED")).isEqualTo(1);
    }

    @Test
    void aMachine_isOrganisedByWhoDecided_andThePageOfThatDayShowsIt() {
        String r = need(lead, "MACHINE", "Pelle 20 t", null, "");
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER PENDING");
        yes(foreman, r);
        assertThat(where(lead, r)).startsWith("Accepté, à organiser : ");
        LocalDate day = today.plusDays(2);
        ok(post(foreman, PATH + "/" + r + "/plan", "{\"key\":\"" + UUID.randomUUID() + "\",\"day\":\"" + day + "\",\"words\":\"Avec son conducteur\"}"));
        assertThat(where(lead, r)).startsWith("Prévu le ").endsWith(" : Avec son conducteur");
        assertThat(JsonPath.<List<String>>read(ok(get(foreman, PATH + "/promised?projectId=" + site + "&day=" + day)), "$[*].what")).containsExactly("Pelle 20 t");
        refused(post(buyer, PATH + "/" + r + "/say", "{\"key\":\"" + UUID.randomUUID() + "\",\"words\":\"ok\"}"), 409, "REQUEST_NOT_OPEN");
    }

    @Test
    void money_isTheRequestThatExists_neverASecondOne() {
        UUID box = id("insert into cash_pot (org_id, type, name, project_id, holder_id) values (?, 'PROJECT', 'Caisse PRJ-A', ?, ?) returning id", org, site, leadId);
        String r = UUID.randomUUID().toString();
        String body = "{\"id\":\"" + r + "\",\"projectId\":\"" + site + "\",\"kind\":\"MONEY\",\"boxId\":\"" + box + "\",\"amount\":250.5,\"note\":\"Gasoil\"}";
        ok(send(lead, body));
        ok(send(lead, body));
        assertThat(jdbc.queryForObject("select count(*) from money_request where org_id = ?", Integer.class, org)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from site_request where org_id = ?", Integer.class, org)).isZero();
        String page = ok(get(lead, PATH));
        assertThat(num(page, "$.items[0].amount")).isEqualByComparingTo("250.500");
        assertThat(text(page, "$.items[0].where")).isEqualTo("Attend la décision : le bureau.");
        assertThat(num(ok(get(foreman, PATH)), "$.total")).isEqualByComparingTo("0");    // the amount of somebody else is not in this list
        refused(send(foreman, body.replace(r, UUID.randomUUID().toString())), 404, "POT_NOT_FOUND");
    }

    @Test
    void aRefusal_hasItsReason_andReachesTheAsker() {
        String r = need(lead, "PEOPLE", "Soudeur", null, "");
        assertThat(JsonPath.<Boolean>read(ok(get(foreman, PATH + "/" + r)), "$.visa.instead")).isFalse();
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, PATH + "/" + r)), "$.visa.instead")).isTrue();
        assertThat(JsonPath.<Object>read(ok(get(chef, PATH + "/" + r)), "$.visa")).isNull();
        no(foreman, r, "Pas avant lundi");
        assertThat(where(lead, r)).isEqualTo("Refusé : Pas avant lundi");
        String other = need(lead, "OTHER", "Une cabane", null, "");
        yes(foreman, other);
        refused(post(foreman, PATH + "/" + other + "/refuse", "{\"text\":\" \"}"), 400, "REASON_REQUIRED");
        ok(post(foreman, PATH + "/" + other + "/refuse", "{\"text\":\"Déjà sur place\"}"));
        assertThat(where(lead, other)).isEqualTo("Refusé : Déjà sur place");
    }

    // ── DM4: HYDRA answers first ──

    @Test
    void hydraSaysWhatItKnows_beforeAnybodyIsAsked() {
        stock(pipe, siteStore, 100);
        stock(pipe, central, 300);
        UUID far = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-B', ?) returning id", org, otherSite, gerantId);
        stock(pipe, far, 40);
        UUID order = order(site, pipe, "120", "60", "CONFIRMED");
        jdbc.update("update purchase_order set expected_at = date '2030-02-01' where id = ?", order);
        jdbc.update("insert into item_need (org_id, project_id, item_id, quantity, created_by) values (?, ?, ?, 500, ?)", org, site, pipe, gerantId);
        List<String> said = answers(lead, pipe, "600", null);
        assertThat(said).containsExactly("Au dépôt du chantier : 100 ml. Il en manque 500.", "Dépôt central : 300 ml.", "Dans un autre dépôt de l'entreprise : 40 ml.",
                "Déjà commandé pour ce chantier : 120 ml, prévu le 01/02/2030.", "Au-dessus du besoin prévu du chantier : il restait 380 ml sur 500.");
        assertThat(String.join(" ", said)).doesNotContain("PRJ-B").doesNotContain("60");      // neither a chantier he does not see, nor a price
        assertThat(answers(gerant, pipe, "100", null)).contains("Dépôt PRJ-B : 40 ml.");
    }

    @Test
    void aSubcontractor_theContractSaysWhoSupplies() {
        UUID st = party("SUB", "ST-A");
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?) returning id",
                org, site, st, gerantId);
        assertThat(answers(lead, null, null, st)).containsExactly("Son contrat ne dit pas qui fournit : à décider avant de donner.");
        jdbc.update("update sub_contract set supply_rule = 'DEDUCT' where id = ?", contract);
        assertThat(answers(lead, null, null, st)).containsExactly("Son contrat : ce que nous fournissons est déduit de son décompte.");
        stock(coupling, siteStore, 50);
        String r = need(lead, "MATERIAL", coupling, "20", ",\"partyId\":\"" + st + "\"");
        ok(serve(keeper, r, "give", siteStore, null));
        assertThat(jdbc.queryForObject("select party_id from stock_move where org_id = ? and move_type = 'OUT'", UUID.class, org)).isEqualTo(st);
        refused(send(lead, body(UUID.randomUUID().toString(), "MATERIAL", coupling, "1", ",\"partyId\":\"" + party("SUB", "ST-B") + "\"")), 400, "TEAM_UNKNOWN");
    }

    @Test
    void aDoubt_sendsItOneLevelHigher() {
        bought(coupling, "2", "1");
        jdbc.update("insert into item_need (org_id, project_id, item_id, quantity, created_by) values (?, ?, ?, 10, ?)", org, site, coupling, gerantId);
        String r = need(lead, "MATERIAL", coupling, "20");                               // 40 TND, under every limit
        yes(foreman, r);
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER DONE", "CHEF_PROJET PENDING");
        yes(chef, r);
        assertThat(state(lead, r)).isEqualTo("SERVE");                                   // a second person has seen it
    }

    @Test
    void whoMayDecide_doesNotWaitForSomebodyElse_exceptWhenSomethingIsToLookAt() {
        bought(coupling, "2", "1");
        assertThat(state(foreman, need(foreman, "MATERIAL", coupling, "20"))).isEqualTo("SERVE");
        bought(pipe, "60", "1");
        assertThat(steps(need(foreman, "MATERIAL", pipe, "600"))).containsExactly("CHEF_CHANTIER SKIPPED", "CHEF_PROJET PENDING");
        assertThat(steps(need(foreman, "MACHINE", "Pelle", null, ""))).containsExactly("CHEF_CHANTIER SKIPPED", "CHEF_PROJET PENDING");
        assertThat(state(gerant, need(gerant, "MACHINE", "Pelle", null, ""))).isEqualTo("SERVE");
    }

    // ── DM5: urgent ──

    @Test
    void urgent_theForemanActsWithinHisLimit_andSaysWhyAfter() {
        String r = need(foreman, "MACHINE", "Pompe, tranchée inondée", null, ",\"urgent\":true");
        assertThat(state(foreman, r)).isEqualTo("SERVE");
        assertThat(waiting(foreman, "NEED_WHY")).isEqualTo(1);
        refused(post(chef, PATH + "/" + r + "/explain", "{\"text\":\"Je ne suis pas le demandeur\"}"), 409, "NOTHING_TO_EXPLAIN");
        ok(post(foreman, PATH + "/" + r + "/explain", "{\"text\":\"La pluie a rempli la tranchée\"}"));
        assertThat(waiting(foreman, "NEED_WHY")).isZero();
        assertThat(text(ok(get(chef, PATH + "/" + r)), "$.explanation")).isEqualTo("La pluie a rempli la tranchée");
        // Above his limit, urgent does not decide for him.
        bought(pipe, "60", "1");
        assertThat(steps(need(foreman, "MATERIAL", pipe, "600", ",\"urgent\":true"))).containsExactly("CHEF_CHANTIER SKIPPED", "CHEF_PROJET PENDING");
        // The chef d'équipe holds no level: urgent is only seen first.
        assertThat(state(lead, need(lead, "MACHINE", "Pompe", null, ",\"urgent\":true"))).isEqualTo("DECIDE");
    }

    // ── ROAD « Done » ──

    @Test
    void aRequestSentAt8_hasAnOwnerAtEveryMinute_untilItsEnd() {
        bought(coupling, "2", "1");
        String r = need(lead, "MATERIAL", coupling, "20");
        owned(r);
        yes(foreman, r);
        owned(r);
        jdbc.update("update app_user set is_active = false where org_id = ? and id in (select user_id from user_role ur join role_permission rp on rp.role_id = ur.role_id where rp.permission_id = 'PURCHASE_WRITE') and not is_owner", org);
        owned(r);                                                                       // nobody buys any more: the gérant has it, by name
        assertThat(where(lead, r)).isEqualTo("Accepté, à commander : le gérant.");
        assertThat(waiting(gerant, "SITE_NEED")).isEqualTo(1);
        String order = text(ok(post(gerant, PATH + "/" + r + "/order", "{\"key\":\"" + UUID.randomUUID() + "\"}")), "$.orderId");
        owned(r);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?::uuid", order);
        assertThat(state(lead, r)).isEqualTo("SERVE");                                  // T335 (the owner, 28/12/2026): ordered is not finished
        delivered(order, 20);
        assertThat(state(lead, r)).isEqualTo("DONE");
    }

    @Test
    void noAnswerAfterTheDelay_isNeverInvisible() {
        bought(coupling, "2", "1");
        String waits = need(lead, "MATERIAL", coupling, "20"), served = need(lead, "OTHER", "Une cabane", null, "");
        yes(foreman, served);
        assertThat(num(ok(get(lead, PATH + "?state=LATE")), "$.total")).isEqualByComparingTo("0");
        jdbc.update("update site_request set created_at = now() - interval '25 hours' where id = ?::uuid", waits);
        jdbc.update("update site_request set accepted_at = now() - interval '49 hours' where id = ?::uuid", served);
        assertThat(num(ok(get(lead, PATH + "?state=LATE")), "$.total")).isEqualByComparingTo("2");                         // the asker sees it
        assertThat(JsonPath.<List<Boolean>>read(ok(get(foreman, "/api/my-actions")), "$.items[*].late")).containsExactly(true, true);     // who must answer sees it
        String stuck = ok(get(gerant, "/api/blockers?state=LATE"));                                                           // the gérant sees it
        assertThat(num(stuck, "$.late")).isEqualByComparingTo("2");
    }

    @Test
    void nobodyDecidesOnThisChantier_theGerantHasIt() {
        jdbc.update("update app_user set is_active = false where org_id = ? and not is_owner and id <> ?", org, leadId);
        String r = need(lead, "OTHER", "Une cabane", null, "");
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER SKIPPED", "CHEF_PROJET SKIPPED", "OWNER PENDING");
        owned(r);
        yes(gerant, r);
        owned(r);
    }

    // ── the size of the company (T163) ──

    @Test
    void theSizeOfTheCompany_choosesTheLevels() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A')", org);
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"PETITE\"}"));
        jdbc.update("update process_template set active = false where org_id = ? and subject_type = 'SITE_REQUEST'", org);      // a size chosen before the requests existed
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/size-circuit")), "$.requests[*].role")).containsExactly("CHEF_CHANTIER", "CHEF_PROJET", "OWNER");
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"PETITE\"}"));
        bought(pipe, "60", "1");
        String r = need(lead, "MATERIAL", pipe, "600");
        yes(foreman, r);
        assertThat(steps(r)).containsExactly("CHEF_CHANTIER DONE", "OWNER PENDING");
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"PETITE\",\"requests\":[{\"role\":\"CHEF_PROJET\",\"upTo\":null}]}"));
        assertThat(steps(need(lead, "MATERIAL", pipe, "600"))).containsExactly("CHEF_PROJET PENDING");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/size-circuit")), "$.requests[*].role")).containsExactly("CHEF_PROJET");
        refused(put(gerant, "/api/size-circuit", "{\"size\":\"PETITE\",\"requests\":[{\"role\":\"CHEF_PROJET\",\"upTo\":5}]}"), 400, "LEVEL_LIMIT");
    }

    // ── rights ──

    @Test
    void rights() {
        String r = need(lead, "OTHER", "Une cabane", null, "");
        String outsider = member("SOUS_TRAITANT", site), elsewhere = member("CHEF_PROJET", otherSite), colleague = member("TEAM_LEAD", site);
        for (String path : List.of(PATH, PATH + "/" + r, PATH + "/start?projectId=" + site)) assertThat(get(outsider, path).statusCode()).isEqualTo(403);
        assertThat(send(outsider, body(UUID.randomUUID().toString(), "OTHER", "Une cabane", null, "")).statusCode()).isEqualTo(403);
        for (String other : List.of(elsewhere, colleague, stranger())) {
            refused(get(other, PATH + "/" + r), 404, "REQUEST_NOT_FOUND");
            assertThat(num(ok(get(other, PATH)), "$.total")).isEqualByComparingTo("0");
        }
        refused(send(elsewhere, body(UUID.randomUUID().toString(), "OTHER", "Une cabane", null, "")), 404, "PROJECT_NOT_FOUND");
        yes(foreman, r);
        assertThat(post(lead, PATH + "/" + r + "/say", "{\"key\":\"" + UUID.randomUUID() + "\",\"words\":\"fait\"}").statusCode()).isEqualTo(403);
        assertThat(post(lead, PATH + "/" + r + "/give", "{}").statusCode()).isEqualTo(403);
        assertThat(post(keeper, PATH + "/" + r + "/order", "{}").statusCode()).isEqualTo(403);
        ok(get(lead, "/api/history/SITE_REQUEST?id=" + r));
        refused(get(colleague, "/api/history/SITE_REQUEST?id=" + r), 404, "RECORD_NOT_FOUND");
    }

    @Test
    void theAskerTakesItBack_whileNothingIsServed() {
        String r = need(lead, "OTHER", "Une cabane", null, "");
        refused(post(foreman, PATH + "/" + r + "/cancel", "{}"), 409, "NOT_YOURS");
        ok(post(lead, PATH + "/" + r + "/cancel", "{}"));
        assertThat(state(lead, r)).isEqualTo("CANCELLED");
        assertThat(waiting(foreman, "SITE_REQUEST")).isZero();
        stock(coupling, siteStore, 50);
        String half = need(lead, "MATERIAL", coupling, "20");
        ok(serve(keeper, half, "give", siteStore, "5"));
        refused(post(lead, PATH + "/" + half + "/cancel", "{}"), 409, "REQUEST_STARTED");
    }

    @Test
    void whatIsMissing_isSaidInWords() {
        refused(send(lead, body(UUID.randomUUID().toString(), "MATERIAL", coupling, null, "")), 400, "QUANTITY_REQUIRED");
        refused(send(lead, body(UUID.randomUUID().toString(), "OTHER", "", null, "")), 400, "WHAT_REQUIRED");
        refused(send(lead, body(UUID.randomUUID().toString(), "OTHER", "Une cabane", null, ",\"neededOn\":\"2020-01-01\"")), 400, "NEEDED_ON");
        // Asked in words: the storekeeper says which item it is, and one exit is the answer.
        stock(coupling, siteStore, 50);
        String r = need(lead, "MATERIAL", "Des raccords pour le regard", "4", "");
        yes(foreman, r);
        yes(chef, r);                                                                   // no price is known: two people look
        refused(serve(keeper, r, "give", siteStore, "4"), 400, "ITEM_REQUIRED");
        ok(post(keeper, PATH + "/" + r + "/give", "{\"key\":\"" + UUID.randomUUID() + "\",\"locationId\":\"" + siteStore + "\",\"quantity\":4,\"itemId\":\"" + coupling + "\"}"));
        assertThat(state(lead, r)).isEqualTo("DONE");
    }

    @Test
    void twoStorekeepersAtTheSameMoment_giveItOnce() {
        stock(coupling, siteStore, 50);
        String r = need(lead, "MATERIAL", coupling, "20"), second = member("MAGASIN", site);
        List<Integer> codes = Stream.of(keeper, second).map(p -> CompletableFuture.supplyAsync(() -> serve(p, r, "give", siteStore, null).statusCode())).toList().stream().map(CompletableFuture::join).sorted().toList();
        assertThat(codes).containsExactly(204, 409);
        assertThat(balance(coupling, siteStore)).isEqualByComparingTo("30");
    }

    // ── the words of this story ──

    private void owned(String r) {
        String line = where(lead, r);
        assertThat(line).matches(".* : .+\\..*").doesNotContain("null");
        assertThat(num(ok(get(gerant, "/api/blockers")), "$.nobody")).isEqualByComparingTo("0");
        assertThat(num(ok(get(gerant, "/api/blockers")), "$.waiting")).isEqualByComparingTo("1");
    }

    private UUID person(String role, UUID project) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", project, who);
        return who;
    }

    private UUID item(String name, String unit) { return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, ?, ?) returning id", org, name.replace(" ", "-"), name, unit, gerantId); }

    private void stock(UUID item, UUID store, int quantity) {
        jdbc.update("insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, created_by) select ?, 'IN', ?, uom, current_date, ?, id, ? from stock_item where id = ?",
                org, quantity, store, gerantId, item);
    }

    private java.math.BigDecimal balance(UUID item, UUID store) {
        return jdbc.queryForObject("select balance_qty from stock_balance where item_id = ? and location_id = ?", java.math.BigDecimal.class, item, store);
    }

    private UUID order(UUID project, UUID item, String quantity, String price, String status) {
        UUID order = id("insert into purchase_order (org_id, project_id, status, ordered_at, created_by) values (?, ?, 'DRAFT', current_date, ?) returning id", org, project, gerantId);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) select ?, ?, id, ?::numeric, uom, ?::numeric, ? from stock_item where id = ?", org, order, quantity, price, gerantId, item);
        jdbc.update("update purchase_order set status = ? where id = ?", status, order);
        return order;
    }

    /** A known price, from another chantier: nothing is coming here. */
    private void bought(UUID item, String price, String quantity) { order(otherSite, item, quantity, price, "CLOSED"); }

    private static String body(String id, String kind, Object what, String quantity, String more, UUID project) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + project + "\",\"kind\":\"" + kind + "\"," + (what instanceof UUID ? "\"itemId\"" : "\"what\"") + ":\"" + what + "\""
                + (quantity == null ? "" : ",\"quantity\":" + quantity) + more + "}";
    }

    private String body(String id, String kind, Object what, String quantity, String more) { return body(id, kind, what, quantity, more, site); }

    private String need(String who, String kind, UUID item, String quantity) { return need(who, kind, item, quantity, ""); }

    private String need(String who, String kind, Object what, String quantity, String more) {
        String id = UUID.randomUUID().toString();
        ok(send(who, body(id, kind, what, quantity, more)));
        return id;
    }

    private HttpResponse<String> send(String who, String request) { return form(who, PATH, "request", request, "files", "image/png", 0); }

    private HttpResponse<String> serve(String who, String r, String act, UUID store, String quantity) {
        return post(who, PATH + "/" + r + "/" + act, "{\"key\":\"" + UUID.randomUUID() + "\",\"locationId\":\"" + store + "\"" + (quantity == null ? "" : ",\"quantity\":" + quantity) + "}");
    }

    private List<String> answers(String who, UUID item, String quantity, UUID party) {
        return JsonPath.read(ok(post(who, PATH + "/answers", "{\"projectId\":\"" + site + "\"" + (item == null ? "" : ",\"itemId\":\"" + item + "\"") + (quantity == null ? "" : ",\"quantity\":" + quantity)
                + (party == null ? "" : ",\"partyId\":\"" + party + "\"") + "}")), "$[*].text");
    }

    private String state(String who, String r) { return text(ok(get(who, PATH + "/" + r)), "$.row.state"); }

    private String where(String who, String r) { return text(ok(get(who, PATH + "/" + r)), "$.row.where"); }

    private String name(UUID user) { return jdbc.queryForObject("select full_name from app_user where id = ?", String.class, user); }

    private int waiting(String who, String type) { return JsonPath.<Integer>read(ok(get(who, "/api/my-actions?type=" + type)), "$.todo"); }

    private List<String> steps(String r) {
        return jdbc.queryForList("select s.assignee_role || ' ' || s.status from process_step_instance s join process_instance i on i.id = s.instance_id where i.subject_id = ?::uuid order by s.step_order, s.created_at", String.class, r);
    }

    private void yes(String who, String r) { decide(who, r, "complete", "{}"); }

    private void no(String who, String r, String why) { decide(who, r, "reject", "{\"comment\":\"" + why + "\"}"); }

    private void decide(String who, String r, String act, String body) {
        List<Map<String, Object>> mine = JsonPath.read(ok(get(who, "/api/my-actions/decisions")), "$.items[?(@.subjectId == '" + r + "')]");
        assertThat(mine).hasSize(1);
        ok(post(who, "/api/processes/" + mine.getFirst().get("instanceId") + "/steps/" + mine.getFirst().get("stepInstanceId") + "/" + act, body));
    }
}
