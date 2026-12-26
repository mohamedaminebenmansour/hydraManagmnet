package tn.hydra.field.crew;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.SiteEntryQuery;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/** « Pointage » (docs/modules/field/pointage.md): who reads the sheets of a chantier reads its month. */
@RestController
@RequestMapping("/api/crew")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class CrewController {

    private static final MediaType EXCEL = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SiteEntryQuery people;
    private final CrewMonth months;

    public CrewController(SiteEntryQuery people, CrewMonth months) {
        this.people = people;
        this.months = months;
    }

    @GetMapping("/month")
    public CrewMonth.Page month(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, @RequestParam(required = false) String who,
                                @RequestParam(required = false) String q, Authentication auth) {
        return months.page(people.me(auth), projectId, first(month), who, q);
    }

    @GetMapping("/month/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, @RequestParam(required = false) String who,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"pointage.xlsx\"").contentType(EXCEL).body(months.export(people.me(auth), projectId, first(month), who, q));
    }

    private static LocalDate first(String month) {
        try {
            return (month == null || month.isBlank() ? YearMonth.now(ZoneId.of("Africa/Tunis")) : YearMonth.parse(month)).atDay(1);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("MONTH_INVALID", "Mois invalide : attendu AAAA-MM.");
        }
    }
}
