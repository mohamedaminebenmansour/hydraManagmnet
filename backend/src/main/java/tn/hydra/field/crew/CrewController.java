package tn.hydra.field.crew;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.SiteEntryQuery;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;

/** « Pointage » (docs/modules/field/pointage.md): who reads the sheets of a chantier reads its month. */
@RestController
@RequestMapping("/api/crew")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class CrewController {

    private static final MediaType EXCEL = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SiteEntryQuery people;
    private final CrewMonth months;
    private final CrewNames names;
    private final CrewPersons persons;
    private final CrewWeeks weeks;
    private final CrewYesterday yesterday;

    public CrewController(SiteEntryQuery people, CrewMonth months, CrewNames names, CrewPersons persons, CrewWeeks weeks, CrewYesterday yesterday) {
        this.yesterday = yesterday;
        this.persons = persons;
        this.weeks = weeks;
        this.names = names;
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

    @GetMapping("/month/people")
    public CrewPersons.Page persons(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, @RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "0") int page, Authentication auth) {
        return persons.page(people.me(auth), projectId, first(month), q, page);
    }

    @GetMapping("/month/people/export")
    public ResponseEntity<byte[]> personsExport(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"pointage-personnes.xlsx\"").contentType(EXCEL).body(persons.export(people.me(auth), projectId, first(month), q));
    }

    @GetMapping("/yesterday")
    public CrewYesterday.Yesterday yesterday(Authentication auth) {
        return yesterday.read(people.me(auth));
    }

    @GetMapping("/weeks")
    public List<CrewWeeks.Week> weeks(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String month, Authentication auth) {
        return weeks.weeks(people.me(auth), projectId, first(month));
    }

    @PostMapping("/weeks")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void check(@RequestBody CrewWeeks.Check body, Authentication auth) {
        weeks.check(people.me(auth), body);
    }

    @GetMapping("/people")
    public CrewNames.People people(@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean archived, @RequestParam(defaultValue = "0") int page, Authentication auth) {
        return names.people(people.me(auth), q, archived, page);
    }

    @PutMapping("/names")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void names(@RequestBody CrewNames.Switch body, Authentication auth) {
        names.change(people.me(auth), body);
    }

    @PostMapping("/people")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody CrewNames.NewPerson body, Authentication auth) {
        names.add(people.me(auth), body);
    }

    @PostMapping("/people/many")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public CrewNames.Result many(@RequestBody CrewNames.Many body, Authentication auth) {
        return names.many(people.me(auth), body);
    }

    @PutMapping("/people/{id}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody CrewNames.NewPerson body, Authentication auth) {
        names.update(people.me(auth), id, body);
    }

    @PostMapping("/people/{id}/erase")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void erase(@PathVariable UUID id, Authentication auth) {
        names.erase(people.me(auth), id);
    }

    private static LocalDate first(String month) {
        try {
            return (month == null || month.isBlank() ? YearMonth.now(ZoneId.of("Africa/Tunis")) : YearMonth.parse(month)).atDay(1);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("MONTH_INVALID", "Mois invalide : attendu AAAA-MM.");
        }
    }
}
