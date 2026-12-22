package tn.hydra.cash.batch;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.batch.BatchService.Change;
import tn.hydra.cash.batch.BatchService.Create;
import tn.hydra.cash.batch.BatchService.NewLine;
import tn.hydra.cash.batch.BatchValidation.Validate;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.ledger.BankPotService.HolderRequest;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.field.SiteEntryService;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * T25 (docs/modules/cash/caisse-chantier.md CB1–CB12, D164): tickets of a box checked as one batch, refill of the same amount, open advance per
 * person. Runs as hydra_app under RLS and the triggers (CI only). Invented data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + CashBatchTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class CashBatchTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private BankPotService pots;
    @Autowired private TransitService transit;
    @Autowired private SiteEntryService entries;
    @Autowired private PaymentFacade payments;
    @Autowired private BatchService batches;
    @Autowired private BatchQuery query;
    @Autowired private BatchValidation validation;
    @Autowired private AdvanceQuery advances;
    @Autowired private tn.hydra.cash.operation.DeliveryRefs deliveries;
    @Autowired private tn.hydra.check.CheckQuery checks;

    @BeforeAll
    static void appRoleCanLogIn() {
        String password = System.getenv("HYDRA_APP_TEST_PASSWORD");
        assumeTrue(password != null && !password.isBlank() && System.getenv("DB_PASSWORD") != null,
                "HYDRA_APP_TEST_PASSWORD / DB_PASSWORD not set (CI only): skipped");
        boolean ok;
        try (Connection c = DriverManager.getConnection(URL, APP_USER, password)) {
            ok = c.isValid(2);
        } catch (SQLException e) {
            ok = false;
        }
        assumeTrue(ok, "hydra_app cannot log in on this database (created by CI only): skipped");
    }

    private record Person(UUID id, String email) {}

    private UUID org;
    private UUID project;
    private Person gerant;
    private Person finance1;
    private Person finance2;
    private Person chef;
    private UUID office;
    private UUID box;

    /** Office box 10 000 (no holder); chantier box held by the chef, 1 000 received: its fixed float. */
    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class, "T25 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        office = as(gerant, auth -> cash.ensureCompanyPot(auth).id());
        box = as(gerant, auth -> cash.ensureProjectPot(auth, project).id());
        as(gerant, auth -> pots.setHolder(auth, box, new HolderRequest(chef.id())));
        posted("IN", "10000", null, office, null);
        UUID t = posted("TRANSFER", "1000", office, box, null);
        as(chef, auth -> transit.confirm(auth, t, null));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    @Test
    void aWeekOfTickets_isValidatedOnce_andTheBoxIsRefilledToItsFloat() {
        UUID gasoil = ticket("Station ST-2", "80");
        UUID tools = ticket("Quincaillerie", "150");
        UUID meal = ticket("Repas équipe", "30");
        UUID pump = ticket("Pompe", "620");

        BatchService.Created c = as(finance1, auth -> batches.create(auth, new Create("BOX", box, null, null)));
        assertThat(c.added()).as("the ticket above the cap stays in the terrain (CB4)").isEqualTo(3);
        BatchQuery.Detail d = as(finance1, auth -> query.detail(auth, c.id()));
        assertThat(d.aboveCap()).isEqualTo(1);
        assertThat(d.ticketTotal()).isEqualByComparingTo("260");
        assertThat(failed(d)).contains("NATURE");
        assertThat(as(finance1, auth -> batches.create(auth, new Create("BOX", box, null, null))).existing()).as("one draft per box (CB1)").isTrue();

        decide(c.id(), gasoil, true, "CARBURANT", null);
        decide(c.id(), tools, true, "MATERIEL", null);
        d = decide(c.id(), meal, false, null, null);
        assertThat(failed(d)).containsExactly("REASON");
        d = decide(c.id(), meal, false, null, "Pas une dépense du chantier");
        assertThat(d.retainedTotal()).isEqualByComparingTo("230");
        assertThat(d.refusedTotal()).isEqualByComparingTo("30");
        assertThat(d.refillFromPotId()).as("the account that fed the box last").isEqualTo(office);

        assertThatThrownBy(() -> as(chef, auth -> validation.validate(auth, c.id(), null)))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        // Even with the right of finance, the holder does not validate the tickets of his own box (CB5).
        owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = 'FINANCE'", chef.id());
        refused("Vous tenez cette caisse", () -> as(chef, auth -> validation.validate(auth, c.id(), null)));
        refused("dans le relevé de la caisse", () -> as(finance2, auth -> entries.accept(auth, gasoil,
                new SiteEntryService.Accept(null, new SiteEntryService.Cash(box, null, null, null, "CARBURANT", null, null), null))));

        BatchValidation.Result r = as(finance1, auth -> validation.validate(auth, c.id(), new Validate(true, null)));
        assertThat(r.number()).startsWith("RC-" + LocalDate.now().getYear());
        assertThat(r.payments()).isEqualTo(2);
        assertThat(r.retained()).isEqualByComparingTo("230");
        assertThat(r.refillState()).isEqualTo("TO_SEND");
        assertThat(balance(box)).isEqualByComparingTo("770");
        refused("déjà validé", () -> as(finance2, auth -> validation.validate(auth, c.id(), null)));

        assertThat(owner.queryForObject("select status from site_entry where id = ?", String.class, gasoil)).isEqualTo("ACCEPTED");
        assertThat(owner.queryForObject("select refuse_reason from site_entry where id = ?", String.class, meal)).contains("Pas une dépense");
        assertThat(owner.queryForObject("select status from site_entry where id = ?", String.class, pump)).isEqualTo("PENDING");

        String sent = as(finance1, auth -> validation.sendRefill(auth, c.id()));
        assertThat(sent).isEqualTo("ROAD");
        UUID refill = owner.queryForObject("select refill_movement_id from cash_batch where id = ?", UUID.class, c.id());
        assertThat(owner.queryForObject("select amount from cash_movement where id = ?", BigDecimal.class, refill)).isEqualByComparingTo("230");
        as(chef, auth -> transit.confirm(auth, refill, null));
        assertThat(balance(box)).as("back to its float").isEqualByComparingTo("1000");

        // The cost of the chantier is the tickets only: the refill is a transfer (CB7), the tickets need no third party (V88).
        Map<String, Object> cost = owner.queryForMap("""
                select coalesce(sum(amount) filter (where money_kind = 'REAL' and branch = 'OUT'), 0) as cost,
                       count(*) filter (where branch = 'TRANSFER' and movement_id = ?) as refill,
                       count(*) filter (where branch = 'OUT' and 'PARTY' = any(todo)) as todo
                  from money_flow where org_id = ? and project_id is not distinct from ?
                """, refill, org, project);
        assertThat((BigDecimal) cost.get("cost")).isEqualByComparingTo("230");
        assertThat(cost.get("todo")).isEqualTo(0L);
        refused("CASH_BATCH_FROZEN", () -> owner.update("update cash_batch_line set reason = 'x' where batch_id = ?", c.id()));
        assertThat(as(finance2, auth -> query.list(auth, new BatchQuery.Filter(null, null, null), 0, 25)).items().get(0).refill()).isEqualTo("RECEIVED");
        byte[] excel = as(finance2, auth -> query.export(auth, new BatchQuery.Filter(null, null, null)));
        assertThat(excel).isNotEmpty();
    }

    @Test
    void typedTickets_needTheirPhoto_andAnotherPerson_andTheBoxMustHoldTheMoney() {
        UUID id = as(finance1, auth -> batches.create(auth, new Create("BOX", box, null, null))).id();
        typed(id, "Gasoil", "CARBURANT", "400");
        typed(id, "Ciment", "MATERIEL", "400");
        BatchQuery.Detail d = typed(id, "Location bétonnière", "LOCATION", "400");
        assertThat(failed(d)).containsExactlyInAnyOrder("PHOTO", "MONEY", "PERSON");
        refused("plafond", () -> typed(id, "Groupe électrogène", "LOCATION", "800"));

        BatchQuery.Line last = d.lines().get(2);
        as(finance1, auth -> batches.remove(auth, id, last.id()));
        as(finance1, auth -> batches.addFiles(auth, id, List.of(new MockMultipartFile("files", "tickets.jpg", "image/jpeg", "t".getBytes()))));
        refused("une autre personne doit valider", () -> as(finance1, auth -> validation.validate(auth, id, new Validate(false, null))));
        BatchValidation.Result r = as(finance2, auth -> validation.validate(auth, id, new Validate(false, null)));
        assertThat(r.refillState()).isEqualTo("SKIPPED");
        assertThat(owner.queryForObject("""
                select count(*) from cash_batch_line l join cash_movement_document x on x.movement_id = l.movement_id where l.batch_id = ?
                """, Long.class, id)).as("each typed ticket is proven by the photo of the relevé").isEqualTo(2L);
        assertThat(balance(box)).isEqualByComparingTo("200");
    }

    @Test
    void aRefillAboveTheLimit_waitsForASecondPerson_andTheGerantMayValidateHisOwnTickets() {
        owner.update("insert into company_profile (org_id, raison_sociale, cash_self_post_limit) values (?, 'SOC-A', 100) on conflict (org_id) do update set cash_self_post_limit = 100", org);
        UUID id = as(gerant, auth -> batches.create(auth, new Create("BOX", box, null, null))).id();
        typed(gerant, id, "Gasoil", "CARBURANT", "300");
        as(gerant, auth -> batches.addFiles(auth, id, List.of(new MockMultipartFile("files", "t.png", "image/png", "p".getBytes()))));
        BatchQuery.Detail d = as(gerant, auth -> query.detail(auth, id));
        assertThat(d.canValidate()).isTrue();
        BatchValidation.Result r = as(finance1, auth -> validation.validate(auth, id, new Validate(true, office)));
        assertThat(r.refillState()).isEqualTo("TO_SEND");
        refused("une autre personne doit valider", () -> as(finance1, auth -> validation.sendRefill(auth, id)));
        String sent = as(finance2, auth -> validation.sendRefill(auth, id));
        assertThat(sent).isEqualTo("ROAD");
        refused("déjà envoyée", () -> as(finance2, auth -> validation.sendRefill(auth, id)));

        UUID own = as(gerant, auth -> batches.create(auth, new Create("BOX", box, null, null))).id();
        typed(gerant, own, "Eau", "DIVERS", "20");
        as(gerant, auth -> batches.addFiles(auth, own, List.of(new MockMultipartFile("files", "t.png", "image/png", "q".getBytes()))));
        as(gerant, auth -> validation.validate(auth, own, new Validate(false, null)));
        assertThat(owner.queryForObject("select own_check from cash_batch where id = ?", Boolean.class, own)).isTrue();
    }

    @Test
    void anAdvanceIsFollowedPerPerson_returnedInPart_thenJustifiedByTickets() {
        UUID st = owner.queryForObject("insert into party (org_id, name, type) values (?, 'ST-1 Ouvrier', 'OTHER') returning id", UUID.class, org);
        refused("Une avance a un bénéficiaire", () -> as(finance1, auth -> payments.submitPayment(auth, advanceRequest(null, null))));
        refused("Une facture se paie", () -> as(finance1, auth -> payments.submitPayment(auth, advanceRequest(st, UUID.randomUUID()))));

        posted("OUT", "300", office, null, st, "ADVANCE");
        posted("IN", "60", null, office, st, "ADVANCE");
        AdvanceQuery.Person p = as(finance1, auth -> advances.list(auth, null, null, 0, 25)).items().get(0);
        assertThat(p.given()).isEqualByComparingTo("300");
        assertThat(p.returned()).isEqualByComparingTo("60");
        assertThat(p.open()).isEqualByComparingTo("240");
        assertThat(p.since()).isEqualTo(LocalDate.now());
        assertThat(p.late()).isFalse();

        BigDecimal officeBefore = balance(office);
        UUID id = as(finance1, auth -> batches.create(auth, new Create("ADVANCE", null, st, project))).id();
        typed(id, "Gasoil", "CARBURANT", "120");
        typed(id, "Repas", "DIVERS", "80");
        as(finance1, auth -> batches.addFiles(auth, id, List.of(new MockMultipartFile("files", "t.jpg", "image/jpeg", "a".getBytes()))));
        as(finance2, auth -> validation.validate(auth, id, null));
        assertThat(balance(office)).as("the box does not change (CB10)").isEqualByComparingTo(officeBefore);

        AdvanceQuery.One one = as(finance1, auth -> advances.one(auth, st));
        assertThat(one.person().justified()).isEqualByComparingTo("200");
        assertThat(one.person().open()).isEqualByComparingTo("40");
        assertThat(one.moves()).extracting(AdvanceQuery.Move::kind).contains("GIVEN", "RETURNED", "JUSTIFIED");
        assertThat(owner.queryForObject("""
                select coalesce(sum(amount), 0) from money_flow where org_id = ? and money_kind = 'REAL' and branch = 'OUT' and project_id = ?
                """, BigDecimal.class, org, project)).isEqualByComparingTo("200");

        UUID more = as(finance1, auth -> batches.create(auth, new Create("ADVANCE", null, st, project))).id();
        BatchQuery.Detail d = typed(more, "Taxi", "TRANSPORT", "50");
        assertThat(d.checks()).filteredOn(c -> "MONEY".equals(c.code())).first().extracting(BatchQuery.Check::text).asString().contains("10,000");
        byte[] excel = as(finance1, auth -> advances.export(auth, null, null));
        assertThat(excel).isNotEmpty();
    }

    @Test
    void anotherCompany_seesNoRelevéAndNoAdvance() {
        UUID id = as(finance1, auth -> batches.create(auth, new Create("BOX", box, null, null))).id();
        UUID otherOrg = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class, "T25 SOC-Z " + UUID.randomUUID());
        String email = "t25." + UUID.randomUUID() + "@hydra.test";
        UUID other = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active) values (?, ?, 'x', 'Gérant Z', true, true) returning id
                """, UUID.class, otherOrg, email);
        Person z = new Person(other, email);
        UUID before = org;
        org = otherOrg;
        try {
            refused("Relevé introuvable", () -> as(z, auth -> query.detail(auth, id)));
            assertThat(as(z, auth -> query.list(auth, new BatchQuery.Filter(null, null, null), 0, 25)).total()).isZero();
            assertThat(as(z, auth -> advances.list(auth, "ALL", null, 0, 25)).total()).isZero();
        } finally {
            org = before;
        }
    }

    /** T37 A4 (BL7, BL8): the same delivery is seen on a ticket, by its number and by the name written on it. */
    @Test
    void aTicketNamesItsDelivery_andTheSameOnePaidBefore_isSaid() {
        UUID supplier = owner.queryForObject("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Carrière du Nord SARL') returning id", UUID.class, org);
        owner.update("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by, delivery_refs)
                values (?, 'OUT', 800, current_date, ?, ?, ?, 'REAL', 'Sable', 'POSTED', ?, array['BL-0045'])
                """, org, office, project, supplier, gerant.id());
        UUID id = as(finance1, auth -> batches.create(auth, new Create("BOX", box, null, null))).id();
        BatchQuery.Detail d = delivery(id, "Sable", "Ste Carriere du Nord", "90", "bl 45");
        UUID sand = d.lines().get(0).id();
        assertThat(d.lines().get(0).deliveryRefs()).isEqualTo("bl 45");
        assertThat(d.deliveries().get(sand)).singleElement().asString().contains("déjà payé 800,000 TND");

        d = delivery(id, "Gravier", "CARRIERE DU NORD", "60", "N° 45");
        UUID gravel = d.lines().stream().filter(l -> "Gravier".equals(l.label())).findFirst().orElseThrow().id();
        assertThat(d.deliveries().get(sand)).anyMatch(w -> w.startsWith("Un autre ticket") && w.contains("60,000"));
        d = delivery(id, "Clous", "Quincaillerie", "30", "BL 9");
        UUID nails = d.lines().stream().filter(l -> "Clous".equals(l.label())).findFirst().orElseThrow().id();
        assertThat(d.deliveries().get(nails)).singleElement().asString().startsWith("Numéro gardé, mais pas comparé");

        // A decision without the number keeps it; an empty one takes it off.
        d = as(finance1, auth -> batches.change(auth, id, sand, new Change(true, null, "MATERIEL", null)));
        assertThat(d.lines().get(0).deliveryRefs()).isEqualTo("bl 45");
        d = as(finance1, auth -> batches.change(auth, id, gravel, new Change(true, null, "MATERIEL", null, "")));
        assertThat(d.deliveries()).doesNotContainKey(gravel);

        as(finance1, auth -> batches.addFiles(auth, id, List.of(new MockMultipartFile("files", "tickets.jpg", "image/jpeg", "t".getBytes()))));
        as(finance2, auth -> validation.validate(auth, id, new Validate(false, null)));
        assertThat(owner.queryForObject("select array_to_string(m.delivery_refs, ',') from cash_movement m join cash_batch_line l on l.movement_id = m.id where l.id = ?",
                String.class, sand)).isEqualTo("bl 45");
        // The next payment of this delivery sees both, and « Deux preuves » puts them together under the supplier.
        List<String> next = as(finance1, auth -> deliveries.check(checks.me(auth), supplier, null, List.of("0045"), null));
        assertThat(next).hasSize(2);
        var page = as(gerant, auth -> checks.page(checks.me(auth), "DOUBLE_PAY", new tn.hydra.check.CheckQuery.Filter(null, null, null, false), 0, 50));
        assertThat(page.items()).singleElement().satisfies(l -> assertThat(l.amountB()).isEqualByComparingTo("890"));
    }

    private BatchQuery.Detail delivery(UUID batch, String label, String party, String amount, String refs) {
        return as(finance1, auth -> batches.addLine(auth, batch, new NewLine(LocalDate.now(), label, party, "MATERIEL", new BigDecimal(amount), refs)));
    }

    // ---- helpers ----

    private UUID ticket(String party, String amount) {
        return as(chef, auth -> entries.create(auth, new NewEntry(null, project, "CASH", null, null, null, party, null, null, null,
                new BigDecimal(amount), null), null).entry().id());
    }

    private BatchQuery.Detail decide(UUID batch, UUID entry, boolean retained, String nature, String reason) {
        UUID line = owner.queryForObject("select id from cash_batch_line where batch_id = ? and entry_id = ?", UUID.class, batch, entry);
        return as(finance1, auth -> batches.change(auth, batch, line, new Change(retained, null, nature, reason)));
    }

    private BatchQuery.Detail typed(UUID batch, String label, String nature, String amount) {
        return typed(finance1, batch, label, nature, amount);
    }

    private BatchQuery.Detail typed(Person who, UUID batch, String label, String nature, String amount) {
        return as(who, auth -> batches.addLine(auth, batch, new NewLine(LocalDate.now(), label, null, nature, new BigDecimal(amount))));
    }

    private static List<String> failed(BatchQuery.Detail d) {
        return d.checks().stream().filter(c -> !c.ok()).map(BatchQuery.Check::code).toList();
    }

    private PaymentFacade.SubmitPaymentRequest advanceRequest(UUID party, UUID facture) {
        return new PaymentFacade.SubmitPaymentRequest(office, new BigDecimal("300"), LocalDate.now(), project, party, "Avance", null, null, null, null,
                "ESPECE", null, null, null, null, null, facture, null, null, "ADVANCE");
    }

    private BigDecimal balance(UUID pot) {
        return as(gerant, auth -> cash.balance(auth, pot)).balance();
    }

    private UUID posted(String type, String amount, UUID from, UUID to, UUID party) {
        return posted(type, amount, from, to, party, null);
    }

    /** OUT is posted by the gérant with force, as the end of a visa would. */
    private UUID posted(String type, String amount, UUID from, UUID to, UUID party, String kind) {
        UUID id = as(finance1, auth -> cash.createMovement(auth, new CreateMovementRequest(type, new BigDecimal(amount),
                LocalDate.now(), from, to, "TRANSFER".equals(type) ? null : project, party, "Test T25", null, null, null, null, null, null, null, null,
                null, null, null, null, kind)).id());
        if ("OUT".equals(type)) as(gerant, auth -> cash.postMovement(auth, id, true));
        else as(finance2, auth -> cash.postMovement(auth, id));
        return id;
    }

    private static void refused(String message, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).hasMessageContaining(message);
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "t25." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, name, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?", id, role);
        }
        if (project != null) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
        }
        return new Person(id, email);
    }

    private <T> T as(Person p, Function<Authentication, T> call) {
        UserDetails login = logins.loadUserByUsername(p.email());
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null, login.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(org, p.id(), () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
