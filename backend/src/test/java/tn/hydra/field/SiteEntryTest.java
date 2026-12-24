package tn.hydra.field;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryService.Accept;
import tn.hydra.field.SiteEntryService.Line;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.field.SiteEntryService.Reception;
import tn.hydra.answer.Refusal;
import tn.hydra.field.SiteEntryService.Work;
import tn.hydra.process.MyActionsService;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V1.8 (D148, docs/modules/saisies-terrain.md R1–R8): an entry changes nothing alone, is sent once, decided once, never
 * edited, and becomes a receipt or a quantity. Fake data only. (The cash voucher uses the payment approval, whose template
 * is per company: tried by hand, its refusals are tested here.)
 */
@SpringBootTest
@Transactional
@Rollback
class SiteEntryTest {

    @Autowired private SiteEntryController api;
    @Autowired private MyActionsService actions;
    @Autowired private JdbcTemplate jdbc;

    private UUID org;
    private UUID gerant;
    private UUID conducteur;
    private UUID chef;
    private UUID project;
    private UUID item;
    private UUID location;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(org, true, null);
        conducteur = user(org, false, "CONDUCTEUR");
        chef = user(org, false, "CHEF_CHANTIER");
        project = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        member(conducteur);
        member(chef);
        item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tube', 'ML', ?) returning id", org, gerant);
        location = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id",
                org, project, gerant);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void delivery_changesNothingAlone_thenBecomesAReceiptInStock() {
        UUID id = add(chef, "RECEPTION", photo("bl"));
        assertThat(count("select count(*) from bon_livraison where org_id = ?", org)).isZero();
        assertThat(actions.count(as(conducteur))).isEqualTo(1);
        assertThat(actions.count(as(chef))).as("the author cannot check").isZero();

        SiteEntryQuery.EntryRow e = api.accept(id, reception("40"), as(conducteur)).entry();
        assertThat(e.status()).isEqualTo("ACCEPTED");
        assertThat(e.resultStatus()).isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select sum(qty) from stock_move where org_id = ? and item_id = ?", BigDecimal.class, org, item))
                .isEqualByComparingTo("40");
        assertThat(jdbc.queryForObject("select document_id from bon_livraison where id = ?", UUID.class, e.blId())).isNotNull();
        assertThat(actions.count(as(conducteur))).isZero();
    }

    @Test
    void sentTwice_isOneEntry() {
        UUID id = UUID.randomUUID();
        NewEntry e = entry(id, "WORK", null);
        api.create(e, List.of(photo("a")), as(chef));
        api.create(e, List.of(photo("a")), as(chef));
        assertThat(count("select count(*) from site_entry where org_id = ?", org)).isEqualTo(1);
        assertThat(count("select count(*) from site_media where org_id = ?", org)).isEqualTo(1);
        assertThatThrownBy(() -> api.create(e, List.of(), as(conducteur))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void decidedOnce_andARefusalNeedsAReason() {
        UUID id = add(chef, "WORK");
        assertThatThrownBy(() -> api.refuse(id, new Refusal(null, " ", null), as(conducteur))).isInstanceOf(BadRequestException.class);
        SiteEntryQuery.EntryRow e = api.refuse(id, new Refusal(null, "Photo illisible", null), as(conducteur)).entry();
        assertThat(e.refuseReason()).isEqualTo("Photo illisible");
        assertThatThrownBy(() -> api.accept(id, work(null, "5", "ML"), as(gerant))).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void correction_isANewEntry_andReplacesTheQuantity() {
        bordereau();
        String key = jdbc.queryForObject("select article_key from bordereau_article where project_id = ?", String.class, project);
        UUID first = add(chef, "WORK");
        api.accept(first, work(key, "120", null), as(conducteur));
        assertThat(done(key)).isEqualByComparingTo("120");

        UUID second = UUID.randomUUID();
        api.create(entry(second, "WORK", first), List.of(), as(chef));
        assertThat(done(key)).as("a correction waiting changes nothing").isEqualByComparingTo("120");
        assertThatThrownBy(() -> api.create(entry(UUID.randomUUID(), "WORK", first), List.of(), as(chef)))
                .as("one correction at a time").isInstanceOf(BusinessRuleException.class);
        SiteEntryQuery.EntryRow e = api.accept(second, work(key, "100", null), as(conducteur)).entry();
        assertThat(e.doneUom()).as("the unit of the bordereau").isEqualTo("ML");
        assertThat(done(key)).isEqualByComparingTo("100");
        assertThat(api.options(add(chef, "WORK"), as(conducteur)).articles()).singleElement().satisfies(a -> {
            assertThat(a.market()).isEqualByComparingTo("500");
            assertThat(a.done()).isEqualByComparingTo("100");
        });
    }

    @Test
    void acceptedReceipt_isNotCorrectedFromTheField() {
        UUID id = add(chef, "RECEPTION");
        assertThatThrownBy(() -> api.create(entry(UUID.randomUUID(), "RECEPTION", id), List.of(), as(chef)))
                .as("still waiting").isInstanceOf(BusinessRuleException.class);
        api.accept(id, reception("1"), as(conducteur));
        assertThatThrownBy(() -> api.create(entry(UUID.randomUUID(), "RECEPTION", id), List.of(), as(chef)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void database_refusesToEditADecidedEntry() {
        UUID id = add(chef, "WORK");
        api.refuse(id, new Refusal(null, "Doublon", null), as(conducteur));
        assertThatThrownBy(() -> jdbc.update("update site_entry set refuse_reason = 'x' where id = ?", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("SITE_ENTRY_FROZEN");
    }

    @Test
    void database_refusesToEditTheFact() {
        UUID id = add(chef, "WORK");
        assertThatThrownBy(() -> jdbc.update("update site_entry set note = 'x' where id = ?", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("SITE_ENTRY_FROZEN");
    }

    @Test
    void database_refusesToDelete() {
        UUID id = add(chef, "WORK");
        assertThatThrownBy(() -> jdbc.update("delete from site_entry where id = ?", id))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("SITE_ENTRY_FROZEN");
    }

    @Test
    void warnings_areShownAndNeverBlock() {
        UUID a = add(chef, "RECEPTION", photo("same"));
        assertThat(api.detail(a, as(chef)).entry().warnings()).isEmpty();
        UUID b = add(chef, "RECEPTION", photo("same"));
        assertThat(api.detail(b, as(chef)).entry().warnings()).containsExactly("PHOTO_REUSED");
        NewEntry old = new NewEntry(UUID.randomUUID(), project, "WORK", Instant.now().minus(Duration.ofDays(9)), null, "Pose", null, null,
                null, null, null, null);
        assertThat(api.create(old, null, as(chef)).getBody().entry().warnings()).containsExactly("NO_PHOTO", "LATE");
    }

    @Test
    void badEntries_areRefused() {
        refused("ENTRY_EMPTY", () -> api.create(new NewEntry(null, project, "WORK", null, null, null, null, null, null, null, null, null), null, as(chef)));
        refused("ENTRY_KIND", () -> api.create(new NewEntry(null, project, "X", null, null, "n", null, null, null, null, null, null), null, as(chef)));
        refused("ENTRY_FUTURE", () -> api.create(new NewEntry(null, project, "WORK", Instant.now().plus(Duration.ofDays(1)), null, "n", null, null,
                null, null, null, null), null, as(chef)));
        refused("INVALID_PHOTO_TYPE", () -> api.create(entry(UUID.randomUUID(), "WORK", null),
                List.of(new MockMultipartFile("files", "a.exe", "application/octet-stream", new byte[] {1})), as(chef)));
        UUID r = add(chef, "RECEPTION");
        refused("LOCATION_REQUIRED", () -> api.accept(r, null, as(conducteur)));
        refused("LINES_REQUIRED", () -> api.accept(r, new Accept(new Reception(location, null, null, null, List.of()), null, null), as(conducteur)));
        UUID w = add(chef, "WORK");
        refused("ARTICLE_UNKNOWN", () -> api.accept(w, work("LOT 9|1", "5", "ML"), as(conducteur)));
        refused("UNIT_REQUIRED", () -> api.accept(w, work(null, "5", null), as(conducteur)));
        UUID c = add(chef, "CASH");
        refused("POT_REQUIRED", () -> api.accept(c, null, as(gerant)));
    }

    @Test
    void eachPersonSeesOnlyWhatTheyMay() {
        UUID mine = add(chef, "WORK");
        UUID other = add(conducteur, "WORK");
        UUID voucher = add(conducteur, "CASH");
        assertThat(list(chef)).containsExactly(mine);
        assertThat(list(conducteur)).containsExactlyInAnyOrder(mine, other, voucher);
        assertThatThrownBy(() -> api.detail(other, as(chef))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> api.refuse(mine, new Refusal(null, "x", null), as(chef))).isInstanceOf(AccessDeniedException.class);
        assertThat(api.detail(voucher, as(conducteur)).entry().canCheck()).as("no CASH_SUBMIT: may not decide a voucher").isFalse();
        assertThatThrownBy(() -> api.refuse(voucher, new Refusal(null, "x", null), as(conducteur))).isInstanceOf(AccessDeniedException.class);

        UUID stranger = user(id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID()), true, null);
        assertThat(list(stranger)).isEmpty();
        assertThatThrownBy(() -> api.detail(mine, as(stranger))).isInstanceOf(ResourceNotFoundException.class);
        assertThat(list(user(org, false, "HSE"))).as("T148: may hand in a paper, sees only its own").isEmpty();
        UUID accountant = user(org, false, "COMPTABLE_EXT");
        assertThatThrownBy(() -> list(accountant)).isInstanceOf(AccessDeniedException.class);
        UUID outside = user(org, false, "CHEF_CHANTIER");
        assertThatThrownBy(() -> add(outside, "WORK")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void photoAndExcel_open() {
        UUID id = add(chef, "WORK", photo("p"));
        SiteEntryQuery.Media m = api.detail(id, as(chef)).media().get(0);
        assertThat(m.imported()).as("never « Prise sur place » from the web").isTrue();
        assertThat(api.media(id, m.id(), as(chef)).getStatusCode().value()).isEqualTo(200);
        assertThatThrownBy(() -> api.media(id, m.id(), as(user(org, false, "CHEF_CHANTIER")))).isInstanceOf(ResourceNotFoundException.class);
        assertThat(api.export(null, "PENDING", null, null, "pose", as(chef)).getBody()).isNotEmpty();
    }

    @Test
    void supplierOnThePaper_isSuggestedOnlyWhenThereIsNoDoubt() {
        UUID one = UUID.randomUUID();
        UUID ten = UUID.randomUUID();
        List<SiteEntryQuery.Choice> all = List.of(new SiteEntryQuery.Choice(one, "Fournisseur ST-1"), new SiteEntryQuery.Choice(ten, "Fournisseur ST-10"));
        assertThat(SiteEntryQuery.guess(all, " st-10 ")).isEqualTo(ten);
        assertThat(SiteEntryQuery.guess(all, "fournisseur st-1")).isEqualTo(one);
        assertThat(SiteEntryQuery.guess(all, "ST-1")).as("two suppliers contain it").isNull();
        assertThat(SiteEntryQuery.guess(all, null)).isNull();
    }

    // ---- helpers ----

    private UUID add(UUID who, String kind, MultipartFile... files) {
        UUID id = UUID.randomUUID();
        return api.create(entry(id, kind, null), List.of(files), as(who)).getBody().entry().id();
    }

    private NewEntry entry(UUID id, String kind, UUID corrects) {
        return new NewEntry(id, project, kind, Instant.now(), "MO-A", "Pose", "ST-1", "BL-7", null, null, null, corrects);
    }

    private static MultipartFile photo(String content) {
        return new MockMultipartFile("files", "photo.jpg", "image/jpeg", content.getBytes());
    }

    private Accept reception(String qty) {
        return new Accept(new Reception(location, null, null, null, List.of(new Line(null, item, new BigDecimal(qty), null))), null, null);
    }

    private static Accept work(String key, String qty, String uom) {
        return new Accept(null, null, new Work(key, new BigDecimal(qty), uom));
    }

    private List<UUID> list(UUID who) {
        return api.list(null, null, null, null, null, 0, 50, as(who)).items().stream().map(SiteEntryQuery.EntryRow::id).toList();
    }

    private BigDecimal done(String key) {
        return jdbc.queryForObject("select sum(done_quantity) from site_work_done where project_id = ? and article_key = ?",
                BigDecimal.class, project, key);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private static void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private void bordereau() {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values (?, ?, 1, 'V1', 'ACTIVE', ?) returning id",
                org, project, gerant);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, array['Lot 2 — Conduites'], '2.1', 1, 'Tube PEHD', 'ML', 500, 42)
                """, org, v);
    }

    private void member(UUID user) {
        jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload) values (?, ?, 'ENGINEER', true)", project, user);
    }

    private UUID user(UUID company, boolean owner, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active) values (?, ?, ?, 'x', 'MO-A', ?, true)",
                id, company, id + "@hydra.test", owner);
        if (role != null) {
            jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = ?", id, role);
        }
        return id;
    }

    private Authentication as(UUID user) {
        boolean owner = Boolean.TRUE.equals(jdbc.queryForObject("select is_owner from app_user where id = ?", Boolean.class, user));
        List<String> codes = jdbc.queryForList("""
                select distinct rp.permission_id from role_permission rp join role r on r.id = rp.role_id
                 where (? and r.org_id is null and r.code = 'OWNER')
                    or r.id in (select role_id from user_role where user_id = ?)
                """, String.class, owner, user);
        Authentication auth = new UsernamePasswordAuthenticationToken(user + "@hydra.test", null,
                codes.stream().map(c -> new SimpleGrantedAuthority("PERM_" + c)).toList());
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }

    private UUID id(String sql, Object... args) {
        return jdbc.queryForObject(sql, UUID.class, args);
    }
}
