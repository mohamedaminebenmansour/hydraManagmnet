package tn.hydra.field.plan;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;
import tn.hydra.field.SiteEntryQuery;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** « La semaine » (docs/modules/field/semaine.md): who reads the sheets of a chantier reads its week; who checks them writes it. */
@RestController
@RequestMapping("/api/site-week")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class WeekController {

    private final SiteEntryQuery people;
    private final WeekPlan plan;
    private final WeekTasks tasks;

    public WeekController(SiteEntryQuery people, WeekPlan plan, WeekTasks tasks) {
        this.people = people;
        this.plan = plan;
        this.tasks = tasks;
    }

    @GetMapping
    public WeekPlan.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week, Authentication auth) {
        return plan.page(people.me(auth), projectId, week);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate week, Authentication auth) {
        return ExcelTable.file("semaine.xlsx", plan.export(people.me(auth), projectId, week));
    }

    @GetMapping("/today")
    public WeekPlan.Today today(Authentication auth) {
        return plan.today(people.me(auth));
    }

    @PutMapping("/tasks")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@RequestBody WeekTasks.Write body, Authentication auth) {
        tasks.save(people.me(auth), body);
    }

    @PostMapping("/tasks/{id}/answer")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@PathVariable UUID id, @RequestBody WeekTasks.Answer body, Authentication auth) {
        tasks.answer(people.me(auth), id, body);
    }

    @DeleteMapping("/tasks/{id}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id, Authentication auth) {
        tasks.remove(people.me(auth), id);
    }

    @PostMapping("/copy")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public Map<String, Integer> copy(@RequestBody WeekTasks.Copy body, Authentication auth) {
        return Map.of("tasks", tasks.copy(people.me(auth), body));
    }
}
