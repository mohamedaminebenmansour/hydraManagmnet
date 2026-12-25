package tn.hydra.field;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;

/** T170 (docs/modules/field/heures-par-metier.md): hours by trade and by article, one chantier, one month. SITE_DAY_READ; the amounts need COST_READ on this chantier too. */
@RestController
@RequestMapping("/api/workforce")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class WorkforceController {

    private final SiteEntryQuery people;
    private final WorkforceQuery query;

    public WorkforceController(SiteEntryQuery people, WorkforceQuery query) {
        this.people = people;
        this.query = query;
    }

    @GetMapping
    public WorkforceQuery.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, Authentication auth) {
        return query.page(people.me(auth), projectId, first(month), costs(auth));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"heures-par-metier.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(query.export(people.me(auth), projectId, first(month), costs(auth)));
    }

    private static boolean costs(Authentication auth) { return auth.getAuthorities().stream().anyMatch(a -> "PERM_COST_READ".equals(a.getAuthority())); }

    private static LocalDate first(String month) {
        try {
            return (month == null || month.isBlank() ? YearMonth.now(ZoneId.of("Africa/Tunis")) : YearMonth.parse(month)).atDay(1);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("MONTH_INVALID", "Mois invalide : attendu AAAA-MM.");
        }
    }
}
