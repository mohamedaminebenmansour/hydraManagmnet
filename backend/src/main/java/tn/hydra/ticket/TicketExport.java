package tn.hydra.ticket;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.ticket.TicketService.TicketResponse;
import tn.hydra.ticket.TicketService.TicketSearchPage;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T203: « Exporter Excel » of « Signalements ». It reads the list of the screen page after page, so it can never show a line that this person may not open. */
@Service
public class TicketExport {

    private static final int PAGE = 50;
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final String[] HEAD = {"Signalement", "Sorte", "Détail", "Chantier", "Ouvrage", "Lieu", "Responsable", "Échéance", "En retard", "État", "Signalé par", "Signalé le", "Photos"};

    private final TicketService tickets;

    public TicketExport(TicketService tickets) { this.tickets = tickets; }

    @Transactional(readOnly = true)
    public byte[] write(Authentication auth, UUID project, String type, String status, Boolean mine, Boolean overdue, String q) {
        List<Object[]> rows = new ArrayList<>();
        TicketSearchPage page;
        int n = 0;
        do {
            page = tickets.search(auth, project, type, status, mine, overdue, q, n++, PAGE);
            page.items().forEach(i -> rows.add(row(i.ticket(), i.photoCount())));
        } while (rows.size() < page.total() && !page.items().isEmpty());
        return ExcelTable.write("Signalements", HEAD, rows);
    }

    private static Object[] row(TicketResponse t, long photos) {
        LocalDate said = t.createdAt() == null ? null : t.createdAt().atZone(TUNIS).toLocalDate();
        return new Object[] {t.title(), t.typeLabel(), t.categoryLabel(), t.projectName(), t.ouvrageName(), t.locationText(),
                t.assignedToName() != null ? t.assignedToName() : t.responsiblePartyName(), t.dueAt(), t.overdue() ? "Oui" : "", t.statusLabel(), t.createdByName(), said, photos};
    }
}
