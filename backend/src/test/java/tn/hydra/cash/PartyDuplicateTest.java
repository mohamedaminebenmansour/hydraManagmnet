package tn.hydra.cash;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.tenant.TenantContext;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * F4 (doc 36 §P1 test, CEN-01/04/05): « STE BEN SALAH SARL » then « Sté Ben Salah » → HYDRA proposes the
 * existing record; the same tax id is refused; a merge moves every reference and deletes nothing.
 * Runs as hydra_app like ChangeHistoryTest (CI only, skipped elsewhere).
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + PartyDuplicateTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class PartyDuplicateTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";

    @Autowired private JdbcTemplate app;                                    // hydra_app
    @Autowired @Qualifier("system") private JdbcTemplate owner;             // table owner
    @Autowired private PartyService parties;
    @Autowired private PartyDuplicateService duplicates;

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

    private record Company(UUID org, UUID user, String email, UUID project) {}

    private Company company(String label, boolean isOwner) {
        UUID org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "F4 " + label);
        String email = "f4." + label.toLowerCase() + "." + UUID.randomUUID() + "@hydra.test";
        UUID user = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', 'Gérant F4', ?, true) returning id
                """, UUID.class, org, email, isOwner);
        UUID project = owner.queryForObject(
                "insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "Projet F4 " + label + " " + UUID.randomUUID(), user);
        return new Company(org, user, email, project);
    }

    private static Authentication auth(Company c) {
        return new UsernamePasswordAuthenticationToken(c.email(), null, List.of(
                new SimpleGrantedAuthority("ROLE_OWNER"),
                new SimpleGrantedAuthority("PERM_CASH_READ"),
                new SimpleGrantedAuthority("PERM_PARTY_MANAGE")));
    }

    private UUID create(Company c, String name, String taxId, String forceReason) {
        return TenantContext.callAs(c.org(), c.user(), () -> parties.create(auth(c),
                new PartyService.CreatePartyRequest(name, "SUPPLIER", null, taxId, forceReason)).id());
    }

    private UUID purchaseOrder(Company c, UUID supplier) {
        return owner.queryForObject("""
                insert into purchase_order (org_id, project_id, supplier_party_id, status, created_by)
                values (?, ?, ?, 'DRAFT', ?) returning id
                """, UUID.class, c.org(), c.project(), supplier, c.user());
    }

    private static String code(Throwable e) {
        return ((BusinessRuleException) e).getCode();
    }

    @Test
    void sameCompanyWrittenDifferently_isProposed_andNeedsAReason() {
        Company c = company("Dup", true);
        UUID first = create(c, "STE BEN SALAH SARL", null, null);

        assertThatThrownBy(() -> create(c, "Sté Ben Salah", null, null))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(code(e)).isEqualTo("PARTY_DUPLICATE"));

        List<PartyDuplicateService.Candidate> found = TenantContext.callAs(c.org(), c.user(),
                () -> duplicates.candidates(auth(c), "Sté Ben Salah", null));
        assertThat(found).extracting(PartyDuplicateService.Candidate::id).containsExactly(first);
        assertThat(found.get(0).reason()).isEqualTo("Même nom");

        UUID second = create(c, "Sté Ben Salah", null, "Deux agences distinctes");
        assertThat(second).isNotEqualTo(first);
        assertThat(owner.queryForObject("""
                select reason from change_log where table_name = 'party' and row_id = ? and op = 'INSERT'
                """, String.class, second.toString())).contains("Deux agences distinctes");
    }

    @Test
    void sameTaxId_isRefused_evenWithAReason() {
        Company c = company("Tax", true);
        create(c, "Hydro Travaux", "1234567/A/P/M/000", null);
        assertThatThrownBy(() -> create(c, "Autre Nom", "1234567 a p m 000", "je force"))
                .isInstanceOf(BusinessRuleException.class)
                .satisfies(e -> assertThat(code(e)).isEqualTo("PARTY_TAX_ID_USED"));
    }

    /** T35 S1: the kept record takes the whole address of the merged one, never a street of one and a city of the other. */
    @Test
    void merge_keepsOneWholeAddress() {
        Company c = company("Address", true);
        UUID empty = create(c, "Hydro Nord", null, null), full = create(c, "Tuyaux du Lac", null, null);
        UUID cityOnly = create(c, "Forage Plus", null, null), other = create(c, "Beton Est", null, null);
        owner.update("update party set address = '1 rue A', city = 'Ville A', rne = 'R-1' where id in (?, ?)", full, other);
        owner.update("update party set city = 'Ville B' where id = ?", cityOnly);
        TenantContext.runAs(c.org(), c.user(), () -> duplicates.merge(auth(c), empty, new PartyDuplicateService.MergeRequest(List.of(full), "test")));
        TenantContext.runAs(c.org(), c.user(), () -> duplicates.merge(auth(c), cityOnly, new PartyDuplicateService.MergeRequest(List.of(other), "test")));
        String read = "select concat_ws('|', address, city, rne) from party where id = ?";
        assertThat(owner.queryForObject(read, String.class, empty)).isEqualTo("1 rue A|Ville A|R-1");
        assertThat(owner.queryForObject(read, String.class, cityOnly)).isEqualTo("Ville B|R-1");
    }

    @Test
    void merge_movesEveryReference_andDeletesNothing() {
        Company c = company("Merge", true);
        UUID keep = create(c, "Hydro Sud", null, null);
        UUID dup = create(c, "Ets Hydro Sud Travaux", "7654321/B/A/M/000", "test fusion");
        UUID older = owner.queryForObject("""
                insert into party (org_id, name, type, active, merged_into) values (?, 'Hydro-Sud ancien', 'SUPPLIER', false, ?)
                returning id
                """, UUID.class, c.org(), dup);
        UUID poKeep = purchaseOrder(c, keep);
        UUID poDup = purchaseOrder(c, dup);

        TenantContext.runAs(c.org(), c.user(), () -> duplicates.merge(auth(c), keep,
                new PartyDuplicateService.MergeRequest(List.of(dup), "Même société, saisie deux fois")));

        assertThat(owner.queryForObject("select supplier_party_id from purchase_order where id = ?", UUID.class, poDup))
                .isEqualTo(keep);
        assertThat(owner.queryForObject("select supplier_party_id from purchase_order where id = ?", UUID.class, poKeep))
                .isEqualTo(keep);
        assertThat(owner.queryForObject("select merged_into from party where id = ?", UUID.class, older))
                .as("a record merged earlier now points to the kept one").isEqualTo(keep);

        // Catalogue check: no column that references party still points to the merged record
        // (append-only ledgers excepted, decision D132).
        for (PartyDuplicateService.Reference ref : duplicates.references()) {
            if (PartyDuplicateService.FROZEN_TABLES.contains(ref.table())) continue;
            if (ref.table().equals("party") && ref.column().equals("merged_into")) {
                assertThat(owner.queryForObject("select count(*) from party where merged_into = ?",
                        Integer.class, dup)).isZero();
                continue;
            }
            assertThat(owner.queryForObject("select count(*) from \"" + ref.table() + "\" where \""
                    + ref.column() + "\" = ?", Integer.class, dup)).as(ref.toString()).isZero();
        }

        // Nothing deleted: the merged record stays as an inactive alias, the tax id moved to the kept one.
        assertThat(owner.queryForObject("select active from party where id = ?", Boolean.class, dup)).isFalse();
        assertThat(owner.queryForObject("select merged_into from party where id = ?", UUID.class, dup)).isEqualTo(keep);
        assertThat(owner.queryForObject("select tax_id from party where id = ?", String.class, keep))
                .isEqualTo("7654321BAM000");
        assertThat(owner.queryForObject("""
                select count(*) from change_log
                 where table_name = 'purchase_order' and row_id = ? and reason like 'Fusion de tiers : Même société%'
                """, Integer.class, poDup.toString())).isEqualTo(1);

        // The merged record now proposes the kept one (alias, CEN-01) and is hidden from the list.
        List<PartyDuplicateService.Candidate> found = TenantContext.callAs(c.org(), c.user(),
                () -> duplicates.candidates(auth(c), "Ets Hydro Sud Travaux", null));
        assertThat(found).extracting(PartyDuplicateService.Candidate::id).contains(keep).doesNotContain(dup);
        List<UUID> listed = TenantContext.callAs(c.org(), c.user(), () -> parties.list(auth(c), null, true))
                .stream().map(PartyService.PartyResponse::id).toList();
        assertThat(listed).contains(keep).doesNotContain(dup, older);
    }

    @Test
    void merge_isRefusedAcrossCompanies_andForNonOwners() {
        Company a = company("MergeA", true);
        Company b = company("MergeB", true);
        UUID keepA = create(a, "Fournisseur Alpha", null, null);
        UUID otherB = create(b, "Fournisseur Alpha", null, null);
        TenantContext.runAs(a.org(), a.user(), () ->
                assertThatThrownBy(() -> duplicates.merge(auth(a), keepA,
                        new PartyDuplicateService.MergeRequest(List.of(otherB), "essai")))
                        .isInstanceOf(ResourceNotFoundException.class));

        Company clerk = company("Clerk", false);
        UUID x = create(clerk, "Fournisseur Beta", null, null);
        UUID y = create(clerk, "Fournisseur Beta Bis", null, "test");
        TenantContext.runAs(clerk.org(), clerk.user(), () ->
                assertThatThrownBy(() -> duplicates.merge(auth(clerk), x,
                        new PartyDuplicateService.MergeRequest(List.of(y), "essai")))
                        .isInstanceOf(BusinessRuleException.class)
                        .satisfies(e -> assertThat(code(e)).isEqualTo("FORBIDDEN")));
    }

    @Test
    void delete_ofAPartyUsedByAPurchaseOrder_deactivatesIt() {
        Company c = company("Delete", true);
        UUID used = create(c, "Fournisseur Gamma", null, null);
        purchaseOrder(c, used);
        TenantContext.runAs(c.org(), c.user(), () -> parties.deleteOrDeactivate(auth(c), used));
        assertThat(owner.queryForObject("select active from party where id = ?", Boolean.class, used)).isFalse();

        UUID unused = create(c, "Fournisseur Delta", null, null);
        TenantContext.runAs(c.org(), c.user(), () -> parties.deleteOrDeactivate(auth(c), unused));
        assertThat(owner.queryForObject("select count(*) from party where id = ?", Integer.class, unused)).isZero();
    }

    @Test
    void databaseKey_equalsJavaKey() {
        for (String name : List.of("STE BEN SALAH SARL", "Sté Ben Salah", "Société  Ben-Salah & Fils",
                "ÉTS Hydro Sud SA", "Œuvre Hydraulique du Nord", "SARL", "  ", "Entreprise L'Oued Frères")) {
            assertThat(app.queryForObject("select hydra_party_name_key(?)", String.class, name)).as(name)
                    .isEqualTo(PartyIdentity.nameKey(name));
        }
    }
}
