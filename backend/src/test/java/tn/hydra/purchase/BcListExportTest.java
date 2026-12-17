package tn.hydra.purchase;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import tn.hydra.tenant.TenantContext;

import java.io.ByteArrayInputStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F6 test (FOUNDATION-STEPS): « export gives the filtered rows ». Same filter → same rows in the page, the total,
 * the count per status and the Excel file. Runs as hydra_app like ChangeHistoryTest (CI only, skipped elsewhere).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BcListExportTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BcListExportTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private PurchaseOrderListService listing;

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

    @Test
    void theExport_containsExactlyTheFilteredRows() throws Exception {
        UUID org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F6 SOC-A " + UUID.randomUUID());
        String email = "f6." + UUID.randomUUID() + "@hydra.test";
        UUID user = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Gérant F6', true, true) returning id
                """, UUID.class, org, email);
        UUID project = owner.queryForObject(
                "insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-A " + UUID.randomUUID(), user);
        UUID supplier = owner.queryForObject(
                "insert into party (org_id, name, type) values (?, 'Fournisseur Hydro', 'SUPPLIER') returning id",
                UUID.class, org);
        bc(org, project, supplier, user, "BC-F6-1", "DRAFT");
        bc(org, project, supplier, user, "BC-F6-2", "DRAFT");
        bc(org, project, null, user, "BC-F6-3", "CONFIRMED");

        Authentication auth = new UsernamePasswordAuthenticationToken(email, null,
                List.of(new SimpleGrantedAuthority("PERM_STOCK_VIEW")));
        var filter = new PurchaseOrderListService.BcFilter("hydro", List.of("DRAFT"), null, null, null, "reference");

        var page = TenantContext.callAs(org, user, () -> listing.search(auth, filter, 0, 1));
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).extracting(PurchaseOrderListService.BcRow::reference).containsExactly("BC-F6-1");
        assertThat(page.statusCounts()).containsEntry("DRAFT", 2L).containsEntry("CONFIRMED", 0L);

        byte[] file = TenantContext.callAs(org, user, () -> listing.export(auth, filter));
        List<String> refs = new ArrayList<>();
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            var sheet = wb.getSheetAt(0);
            for (int r = 1; r <= sheet.getLastRowNum(); r++) refs.add(sheet.getRow(r).getCell(0).getStringCellValue());
        }
        assertThat(refs).containsExactly("BC-F6-1", "BC-F6-2");
    }

    private void bc(UUID org, UUID project, UUID supplier, UUID user, String reference, String status) {
        owner.update("""
                insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, created_by)
                values (?, ?, ?, ?, ?, ?)
                """, org, project, supplier, status, reference, user);
    }
}
