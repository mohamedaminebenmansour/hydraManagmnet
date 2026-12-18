package tn.hydra.cost;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.Rollback;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.cost.CostKeyService.SaveRequest;
import tn.hydra.cost.CostKeyService.ShareRequest;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V1.7 (D147, docs/modules/couts.md R1–R8): every expense is counted once, follows the key of its order, can be shared
 * between chantiers, and is seen only by the people of the chantier. Fake data only.
 */
@SpringBootTest
@Transactional
@Rollback
class CostKeyTest {

    private static final String LOT1 = "Lot 1 — Terrassement";
    private static final String LOT2 = "Lot 2 — Conduites";

    @Autowired private CostController api;
    @Autowired private JdbcTemplate jdbc;

    private UUID org;
    private UUID gerant;
    private UUID chef;
    private UUID project;
    private UUID other;
    private UUID siege;
    private UUID supplier;
    private UUID box;

    @BeforeEach
    void company() {
        org = id("insert into organization (name) values (?) returning id", "SOC-A " + UUID.randomUUID());
        gerant = user(org, true, null);
        chef = user(org, false, "CHEF_PROJET");
        project = id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", org, gerant);
        other = id("insert into project (org_id, name, created_by) values (?, 'PRJ-C', ?) returning id", org, gerant);
        siege = id("select hydra_ensure_head_office(?)", org);
        jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload) values (?, ?, 'MANAGER', true)", project, chef);
        supplier = id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'ST-1') returning id", org);
        box = id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse') returning id", org);
        bordereau(project);
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void invoiceFollowsTheKeyOfItsOrder_andNothingIsCountedTwice() {
        UUID bc = order("CONFIRMED", "15000");
        save("BC", bc, share(project, "LOT", LOT2, "MATERIAUX", "100"));
        UUID f = invoice("FA-1", bc, "10000", "11900");
        pay(f, "5950");                                              // half of what is due

        assertThat(api.key("FACTURE", f, as(gerant)).source()).isEqualTo("ORDER");
        CostQuery.LotRow lot = row(project, "LOT", LOT2);
        assertMoney(lot.committed(), "15000");                       // the invoice is inside the order
        assertMoney(lot.cost(), "10000");
        assertMoney(lot.paid(), "5000");                             // half of the cost without VAT
        assertMoney(lot.market(), "25500");
        assertThat(lot.committedPercent()).isEqualTo(59);

        invoice("FA-2", bc, "7000", "8330");                         // 17 000 invoiced on an order of 15 000
        assertMoney(row(project, "LOT", LOT2).committed(), "17000");
    }

    @Test
    void aKeyOnTheInvoiceReplacesTheOneOfTheOrder() {
        UUID bc = order("CONFIRMED", "1000");
        save("BC", bc, share(project, "LOT", LOT2, "MATERIAUX", "100"));
        UUID f = invoice("FA-1", bc, "1000", "1190");
        save("FACTURE", f, share(project, "LOT", LOT1, "LOCATION", "75"), share(project, "SITE", null, "DIVERS", "25"));
        assertMoney(row(project, "LOT", LOT1).cost(), "750");
        assertMoney(row(project, "SITE", null).cost(), "250");
        assertMoney(row(project, "LOT", LOT2).cost(), "0");
        save("FACTURE", f);                                          // no share = back to the order
        assertMoney(row(project, "LOT", LOT2).cost(), "1000");
    }

    @Test
    void sharedExpense_goesToEachChantierAndTheOffice() {
        UUID m = payment("900", "CARBURANT");
        save("MOVEMENT", m, share(project, "SITE", null, "CARBURANT", "50"), share(other, "OUT", null, "CARBURANT", "30"),
                share(siege, null, null, "CARBURANT", "20"));
        assertMoney(row(project, "SITE", null).cost(), "450");
        assertMoney(row(other, "OUT", null).cost(), "270");
        assertMoney(row(siege, "COMPANY", null).cost(), "180");
    }

    @Test
    void paymentNature_isEnoughWithoutBordereau_butNotWithOne() {
        payment("900", "CARBURANT");
        assertMoney(row(project, "TODO", null).cost(), "900");
        jdbc.update("update bordereau_version set status = 'ARCHIVED' where project_id = ?", project);
        assertMoney(row(project, "OUT", null).cost(), "900");        // small company: nothing more to type
        assertThat(summary(project).hasBordereau()).isFalse();
    }

    @Test
    void movesThatAreNotCosts_areLeftOut() {
        payment("100", "ALIM_CAISSE");
        payment("200", "DIVERS");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, money_kind, status, created_by)
                values (?, 'OUT', 999, 'TND', current_date, ?, ?, 'CAUTION', 'POSTED', ?)
                """, org, box, project, gerant);
        UUID wrong = payment("300", "DIVERS");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, status, reverses_id, created_by)
                values (?, 'IN', 300, 'TND', current_date, ?, ?, 'POSTED', ?, ?)
                """, org, box, project, wrong, gerant);
        assertMoney(summary(project).total().cost(), "200");
    }

    @Test
    void badKeys_areRefused() {
        UUID bc = order("DRAFT", "100");
        refused("COST_NOT_100", () -> save("BC", bc, share(project, "SITE", null, "DIVERS", "90")));
        refused("COST_LOT_UNKNOWN", () -> save("BC", bc, share(project, "LOT", "Lot 9", "DIVERS", "100")));
        refused("COST_NATURE_REQUIRED", () -> save("BC", bc, share(project, "SITE", null, null, "100")));
        refused("COST_PLACE_REQUIRED", () -> save("BC", bc, share(project, "COMPANY", null, "DIVERS", "100")));
        save("BC", bc, share(project, "SITE", null, "DIVERS", "33.333333"), share(project, "OUT", null, "DIVERS", "33.333333"),
                share(project, "LOT", LOT1, "DIVERS", "33.333334"));
    }

    @Test
    void paymentOfAnInvoice_followsTheInvoice() {
        UUID m = pay(invoice("FA-1", null, "1000", "1190"), "1190");
        assertThat(api.key("MOVEMENT", m, as(gerant)).follows()).isTrue();
        assertThatThrownBy(() -> save("MOVEMENT", m)).isInstanceOf(BusinessRuleException.class);
        assertMoney(summary(project).total().cost(), "1000");
    }

    @Test
    void lastKeyOfTheSupplier_isProposedOnly() {
        save("BC", order("CONFIRMED", "100"), share(project, "LOT", LOT2, "MATERIAUX", "100"));
        UUID f = invoice("FA-9", null, "50", "59.5");
        CostKeyService.KeyState s = api.key("FACTURE", f, as(gerant));
        assertThat(s.shares()).isEmpty();
        assertThat(s.suggestion()).extracting(CostKeyService.Share::lot).containsExactly(LOT2);
        assertMoney(row(project, "TODO", null).cost(), "50");
    }

    @Test
    void chefSeesHisChantierOnly_andAnotherCompanyNothing() {
        payment("900", "CARBURANT");
        UUID rent = id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, 'LOYER', current_date, 500, 500, 'VALIDATED', ?) returning id
                """, org, siege, supplier, gerant);
        assertThat(api.parts(null, null, null, null, null, null, 0, 50, as(chef)).items())
                .extracting(CostQuery.PartRow::projectName).containsOnly("PRJ-B");
        assertThatThrownBy(() -> api.summary(siege, null, as(chef))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> api.key("FACTURE", rent, as(chef))).isInstanceOf(ResourceNotFoundException.class);

        UUID stranger = user(id("insert into organization (name) values (?) returning id", "SOC-B " + UUID.randomUUID()), true, null);
        assertThatThrownBy(() -> api.summary(project, null, as(stranger))).isInstanceOf(ResourceNotFoundException.class);
        assertThat(api.parts(null, null, null, null, null, null, 0, 50, as(stranger)).total()).isZero();
    }

    @Test
    void withoutThePermission_nothingIsRead() {
        UUID hse = user(org, false, "HSE");
        assertThatThrownBy(() -> api.summary(project, null, as(hse))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> api.parts(null, null, null, null, null, null, 0, 50, as(hse))).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void excelFilesOpen() {
        payment("900", "CARBURANT");
        assertThat(api.exportSummary(project, null, as(gerant)).getBody()).isNotEmpty();
        assertThat(api.exportParts(project, null, null, null, null, null, as(gerant)).getBody()).isNotEmpty();
    }

    // ---- helpers ----

    private CostQuery.Summary summary(UUID p) {
        return api.summary(p, null, as(gerant));
    }

    private CostQuery.LotRow row(UUID p, String place, String lot) {
        Map<String, CostQuery.LotRow> rows = summary(p).rows().stream()
                .collect(Collectors.toMap(r -> r.place() + "|" + r.lot(), Function.identity()));
        assertThat(rows).containsKey(place + "|" + lot);
        return rows.get(place + "|" + lot);
    }

    private CostKeyService.KeyState save(String kind, UUID doc, ShareRequest... shares) {
        return api.save(kind, doc, new SaveRequest(Arrays.asList(shares)), as(gerant));
    }

    private static ShareRequest share(UUID p, String place, String lot, String nature, String percent) {
        return new ShareRequest(p, place, lot, null, nature, new BigDecimal(percent));
    }

    private static void refused(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }

    private static void assertMoney(BigDecimal actual, String expected) {
        assertThat(actual).isEqualByComparingTo(expected);
    }

    private void bordereau(UUID p) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values (?, ?, 1, 'V1', 'ACTIVE', ?) returning id",
                org, p, gerant);
        line(v, LOT1, "1.1", 1, "Fouille", "800", "12.5");
        line(v, LOT2, "2.1", 2, "Tube PEHD", "500", "42");
        line(v, LOT2, "2.2", 3, "Pose", "500", "9");
    }

    private void line(UUID v, String lot, String no, int order, String name, String qty, String price) {
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, array[?], ?, ?, ?, 'U', ?, ?)
                """, org, v, lot, no, order, name, new BigDecimal(qty), new BigDecimal(price));
    }

    private UUID order(String status, String amount) {
        UUID bc = id("""
                insert into purchase_order (org_id, project_id, supplier_party_id, reference, status, created_by)
                values (?, ?, ?, 'DEV-1', 'DRAFT', ?) returning id
                """, org, project, supplier, gerant);
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, 'Tube', 'ML', ?) returning id",
                org, "T" + bc.toString().substring(0, 8), gerant);
        jdbc.update("""
                insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by)
                values (?, ?, ?, 1, 'ML', ?, ?)
                """, org, bc, item, new BigDecimal(amount), gerant);
        if (!"DRAFT".equals(status)) jdbc.update("update purchase_order set status = ? where id = ?", status, bc);
        return bc;
    }

    private UUID invoice(String ref, UUID bc, String ht, String ttc) {
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, bc_id, reference, invoice_date, amount_ht, amount_ttc, status, created_by)
                values (?, ?, ?, ?, ?, current_date, ?, ?, 'VALIDATED', ?) returning id
                """, org, project, supplier, bc, ref, new BigDecimal(ht), new BigDecimal(ttc), gerant);
    }

    private UUID payment(String amount, String nature) {
        return id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, nature, status, created_by)
                values (?, 'OUT', ?, 'TND', current_date, ?, ?, ?, 'POSTED', ?) returning id
                """, org, new BigDecimal(amount), box, project, nature, gerant);
    }

    private UUID pay(UUID facture, String amount) {
        UUID m = payment(amount, null);
        jdbc.update("insert into payment_allocation (org_id, facture_id, movement_id, amount, created_by) values (?, ?, ?, ?, ?)",
                org, facture, m, new BigDecimal(amount), gerant);
        return m;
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
