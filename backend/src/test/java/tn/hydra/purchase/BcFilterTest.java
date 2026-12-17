package tn.hydra.purchase;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** F6 (FB-07): the filter object becomes SQL with bound values only; sort from an allow-list. No database. */
class BcFilterTest {

    private final PurchaseOrderListService service = new PurchaseOrderListService(null, null);

    private static AppUser user(boolean owner) {
        AppUser u = new AppUser();
        u.setId(UUID.randomUUID());
        u.setOrgId(UUID.randomUUID());
        u.setIsOwner(owner);
        return u;
    }

    @Test
    void userText_isNeverInTheSql_onlyInTheValues() {
        AppUser me = user(false);
        var f = new PurchaseOrderListService.BcFilter("x' or 1=1 --%", List.of("draft", "CONFIRMED"), null,
                LocalDate.of(2026, 1, 1), null, null);
        var w = service.where(f, me, true);
        assertThat(w.sql()).doesNotContain("1=1").contains("hydra_sees_project").contains("po.status::text in (?,?)");
        assertThat(w.args()).contains("%x' or 1=1 --\\%%", "DRAFT", "CONFIRMED");
        assertThat(w.args().get(0)).isEqualTo(me.getOrgId());
    }

    @Test
    void owner_hasNoChantierFilter_andStatusCanBeLeftOut() {
        var f = new PurchaseOrderListService.BcFilter(null, List.of("DRAFT"), null, null, null, null);
        var w = service.where(f, user(true), false);
        assertThat(w.sql()).isEqualTo(" where po.org_id = ?");
    }

    @Test
    void unknownStatusOrSort_isRefused() {
        var f = new PurchaseOrderListService.BcFilter(null, List.of("PAYE"), null, null, null, null);
        assertThatThrownBy(() -> service.where(f, user(true), true)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> PurchaseOrderListService.orderBy("po.id; drop table x"))
                .isInstanceOf(BadRequestException.class);
        assertThat(PurchaseOrderListService.orderBy("-supplier")).startsWith(" order by party.name desc");
        assertThat(PurchaseOrderListService.orderBy(null)).startsWith(" order by po.ordered_at desc");
    }

    @Test
    void excel_hasOneRowPerBc_withFrenchHeaders() throws Exception {
        var rows = List.of(
                new PurchaseOrderListService.BcRow(UUID.randomUUID(), "BC-1", null, "PRJ-A", null, "Fournisseur A",
                        "DRAFT", LocalDate.of(2026, 3, 1), null, 2),
                new PurchaseOrderListService.BcRow(UUID.randomUUID(), "BC-2", null, "PRJ-B", null, null,
                        "CONFIRMED", LocalDate.of(2026, 3, 2), LocalDate.of(2026, 4, 1), 0));
        try (var wb = new XSSFWorkbook(new ByteArrayInputStream(PurchaseOrderListService.workbook(rows)))) {
            var sheet = wb.getSheetAt(0);
            assertThat(sheet.getLastRowNum()).isEqualTo(2);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Référence");
            assertThat(sheet.getRow(2).getCell(3).getStringCellValue()).isEqualTo("Confirmé");
        }
    }
}
