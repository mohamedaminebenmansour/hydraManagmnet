package tn.hydra.ticket;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T203: the list of « Signalements »: the number of a button is the number of lines it opens, what is finished comes last, and the Excel holds the same lines as the screen. */
@SpringBootTest
@Transactional
class TicketListTest {

    @Autowired private TicketService service;
    @Autowired private TicketExport export;
    @Autowired private JdbcTemplate jdbc;

    private final UUID org = UUID.randomUUID(), site = UUID.randomUUID(), other = UUID.randomUUID();
    private UUID owner, member;

    @BeforeEach
    void world() {
        jdbc.update("insert into organization (id, name) values (?, ?)", org, "SOC-A " + org);
        owner = person(true);
        member = person(false);
        for (UUID p : List.of(site, other)) jdbc.update("insert into project (id, org_id, name, status, created_by) values (?, ?, ?, 'ACTIF', ?)", p, org, "PRJ " + p, owner);
        jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload, created_by) values (?, ?, 'ENGINEER', true, ?)", site, member, owner);
        LocalDate today = LocalDate.now();
        ticket("Clos", "PROBLEME", "CLOSED", site, null, today.minusDays(9), owner, null);
        ticket("Demain", "PROBLEME", "OPEN", site, member, today.plusDays(1), owner, null);
        ticket("En retard", "PROBLEME", "OPEN", site, null, today.minusDays(3), owner, null);
        ticket("Fait par lui", "RESERVE", "RESOLVED", site, member, today.plusDays(2), member, member);
        ticket("Fait par un autre", "PROBLEME", "RESOLVED", site, owner, today.plusDays(4), member, owner);
        ticket("Autre chantier", "PROBLEME", "OPEN", other, null, null, owner, null);
    }

    @Test
    void theNumberOfAButtonIsTheNumberOfItsLines() {
        for (UUID who : List.of(owner, member)) {
            Authentication a = as(who);
            TicketService.TicketSummary s = service.summary(a, null);
            assertThat(s.free()).isEqualTo(find(a, "FREE", null, null).total());
            assertThat(s.toVerify()).isEqualTo(find(a, "VERIFY", null, null).total());
            assertThat(s.mine()).isEqualTo(find(a, "ACTIVE", true, null).total());
            assertThat(s.overdue()).isEqualTo(find(a, null, null, true).total());
        }
        assertThat(titles(find(as(member), "VERIFY", null, null))).as("a reserve is never closed by who repaired it").containsExactly("Fait par un autre");
        assertThat(titles(find(as(owner), "VERIFY", null, null))).containsExactly("Fait par lui", "Fait par un autre");
        assertThat(titles(find(as(member), "FREE", null, null))).containsExactly("En retard");
    }

    @Test
    void lateFirstAndFinishedLast() {
        assertThat(titles(find(as(member), null, null, null))).containsExactly("En retard", "Demain", "Fait par lui", "Fait par un autre", "Clos");
    }

    @Test
    void theExcelHoldsTheLinesOfTheScreenAndNoOther() throws Exception {
        for (int i = 0; i < 60; i++) ticket("Lot " + i, "PROBLEME", "OPEN", site, null, null, owner, null);   // more than one page
        assertThat(excel(export.write(as(member), null, null, null, null, null, null))).hasSize(65).contains("En retard", "Lot 59").doesNotContain("Autre chantier");
        assertThat(excel(export.write(as(member), null, null, null, null, true, null))).containsExactly("En retard");
        assertThat(excel(export.write(as(member), other, null, null, null, null, null))).isEmpty();
    }

    private TicketService.TicketSearchPage find(Authentication a, String status, Boolean mine, Boolean late) { return service.search(a, null, null, status, mine, late, null, 0, 50); }

    private static List<String> titles(TicketService.TicketSearchPage p) { return p.items().stream().map(i -> i.ticket().title()).toList(); }

    private static List<String> excel(byte[] file) throws Exception {
        List<String> first = new ArrayList<>();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            for (int i = 1; i <= wb.getSheetAt(0).getLastRowNum(); i++) first.add(wb.getSheetAt(0).getRow(i).getCell(0).getStringCellValue());
        }
        return first;
    }

    private UUID person(boolean isOwner) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active) values (?, ?, ?, 'x', 'Personne', ?, true)", id, org, id + "@hydra.test", isOwner);
        return id;
    }

    private Authentication as(UUID who) { return new UsernamePasswordAuthenticationToken(who + "@hydra.test", null, List.of(new SimpleGrantedAuthority("PERM_TICKET_READ"))); }

    private void ticket(String title, String type, String status, UUID project, UUID assigned, LocalDate due, UUID by, UUID doneBy) {
        jdbc.update("insert into ticket (org_id, title, type, status, priority, project_id, assigned_to, due_at, created_by, resolved_by) values (?, ?, ?, ?, 'MEDIUM', ?, ?, ?, ?, ?)", org, title, type, status, project, assigned,
                due, by, doneBy);
    }
}
