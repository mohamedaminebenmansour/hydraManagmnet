package tn.hydra.user;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T222: the Excel of « Utilisateurs » has the lines the page shows. Invented data only. */
class PeopleExcelTest {

    private static final List<UserService.UserResponse> PEOPLE = List.of(
            person("Personne A", "ACTIVE", "MAGASIN", "PRJ-A", 1), person("Personne B", "NO_PROJECT", "ACHAT", null, 45), person("Personne C", "INACTIVE", "MAGASIN", "PRJ-B", null));

    private static UserService.UserResponse person(String name, String status, String role, String project, Integer daysAgo) {
        return new UserService.UserResponse(UUID.randomUUID(), name.substring(9).toLowerCase() + "@soc-a.test", name, false, true, false, null, null,
                daysAgo == null ? null : Instant.now().minus(daysAgo, ChronoUnit.DAYS), null, status, project == null ? 0 : 1, project == null ? List.of() : List.of(project), List.of(role), List.of(role), null, null);
    }

    private static List<String> names(String q, String status, String project, String role) throws Exception {
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(PeopleExcel.of(PEOPLE, q, status, project, role)))) {
            var sheet = book.getSheetAt(0);
            return java.util.stream.IntStream.rangeClosed(1, sheet.getLastRowNum()).mapToObj(i -> sheet.getRow(i).getCell(0).getStringCellValue()).toList();
        }
    }

    @Test
    void theFiltersOfThePage_giveTheSameLines() throws Exception {
        assertThat(names(null, null, null, null)).containsExactly("Personne A", "Personne B", "Personne C");
        assertThat(names("B@SOC", null, null, null)).containsExactly("Personne B");
        assertThat(names(null, "INACTIVE", null, null)).containsExactly("Personne C");
        assertThat(names(null, "DORMANT", null, null)).as("thirty days without coming").containsExactly("Personne B");
        assertThat(names(null, null, "PRJ-A", null)).containsExactly("Personne A");
        assertThat(names(null, null, null, "MAGASIN")).containsExactly("Personne A", "Personne C");
    }
}
