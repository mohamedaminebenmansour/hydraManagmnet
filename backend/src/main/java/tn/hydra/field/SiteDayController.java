package tn.hydra.field;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T59 « Fiches du jour ».
 *   GET  /api/site-days(/export)?projectId&from&to&q the sheets of the chantiers I see; total of the hours
 *   GET  /api/site-days/start?projectId&day&team&whole          the form: today's sheet, the one before, names, articles; FIELD_CREATE
 *   GET  /api/site-days/day?projectId&day            everything of one day of one chantier, sheet or not
 *   GET  /api/site-days/photos/{id}                  a photo of a day
 *   GET  /api/site-days/{id}                         one sheet, with the quantities said that day
 *   POST /api/site-days                              multipart: sheet (JSON) + files; new, or changed with its version; FIELD_CREATE
 *   POST /api/site-days/{id}/fuel-ticket            the ticket of the station (T444), who may change the sheet; GET /api/site-days/fuel-tickets/{id} opens it
 *   GET  /api/site-days/resources, POST, PUT /{id}   trades and machines, ours or hired, with the cost of an hour; COST_READ and COST_ASSIGN
 *   GET  /api/site-days/conditions, POST, DELETE     the words for the conditions of a day; same rights
 */
@RestController
@RequestMapping("/api/site-days")
public class SiteDayController {

    private static final String READ = "hasAuthority('PERM_SITE_DAY_READ')";
    private static final String WRITE = "hasAuthority('PERM_FIELD_CREATE')";
    private static final String COSTS = "hasAuthority('PERM_COST_READ') and hasAuthority('PERM_COST_ASSIGN')";

    private final SiteEntryQuery people;
    private final SiteDayQuery query;
    private final SiteDayService service;
    private final SiteResourceService resources;
    private final SiteDayStory story;
    private final SiteConditionService conditions;
    private final SheetFuel fuel;

    public SiteDayController(SiteEntryQuery people, SiteDayQuery query, SiteDayService service, SiteResourceService resources,
                             SiteDayStory story, SiteConditionService conditions, SheetFuel fuel) {
        this.fuel = fuel;
        this.conditions = conditions;
        this.story = story;
        this.people = people;
        this.query = query;
        this.service = service;
        this.resources = resources;
    }

    @GetMapping
    @PreAuthorize(READ)
    public SiteDayQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) LocalDate from,
                                  @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(people.me(auth), new SiteDayQuery.Filter(projectId, from, to, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"fiches-du-jour.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(people.me(auth), new SiteDayQuery.Filter(projectId, from, to, q)));
    }

    @GetMapping("/start")
    @PreAuthorize(WRITE)
    public SiteDayQuery.Start start(@RequestParam UUID projectId, @RequestParam LocalDate day, @RequestParam(required = false) UUID team,
                                    @RequestParam(defaultValue = "false") boolean whole, Authentication auth) {
        return query.start(people.me(auth), projectId, day, team, whole);
    }

    @GetMapping("/day")
    @PreAuthorize(READ)
    public SiteDayStory.Day day(@RequestParam UUID projectId, @RequestParam LocalDate day, Authentication auth) {
        boolean stock = auth.getAuthorities().stream().anyMatch(a -> "PERM_STOCK_VIEW".equals(a.getAuthority()) || "PERM_FIELD_CHECK".equals(a.getAuthority()));
        return story.day(people.me(auth), projectId, day, stock);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public SiteDayService.Saved save(@RequestPart("sheet") SiteDayService.NewDay sheet, @RequestPart(value = "files", required = false) List<MultipartFile> files,
                                     Authentication auth) {
        return service.save(auth, sheet, files);
    }

    @GetMapping("/resources")
    @PreAuthorize(COSTS)
    public List<SiteResourceService.Resource> resources(Authentication auth) {
        return resources.list(people.me(auth));
    }

    @PutMapping("/resources/{id}")
    @PreAuthorize(COSTS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody SiteResourceService.Change body, Authentication auth) {
        resources.change(people.me(auth), id, body);
    }

    @PostMapping("/resources")
    @PreAuthorize(COSTS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody SiteResourceService.NewResource body, Authentication auth) {
        resources.add(people.me(auth), body);
    }

    @GetMapping("/conditions")
    @PreAuthorize(COSTS)
    public List<SiteConditionService.Condition> conditions(Authentication auth) {
        return conditions.offered(people.me(auth).getOrgId());
    }

    @PostMapping("/conditions")
    @PreAuthorize(COSTS)
    public SiteConditionService.Condition addCondition(@RequestBody SiteConditionService.NewCondition body, Authentication auth) {
        return conditions.add(people.me(auth), body);
    }

    @DeleteMapping("/conditions/{id}")
    @PreAuthorize(COSTS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archiveCondition(@PathVariable UUID id, Authentication auth) {
        conditions.archive(people.me(auth), id);
    }

    @GetMapping("/photos/{id}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> photo(@PathVariable UUID id, Authentication auth) {
        DownloadFile f = story.photo(people.me(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @PostMapping(value = "/{id}/fuel-ticket", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void fuelTicket(@PathVariable UUID id, @RequestPart("file") MultipartFile file, Authentication auth) {
        fuel.ticket(auth, people.me(auth), query.sheet(people.me(auth), id).day(), file);
    }

    @GetMapping("/fuel-tickets/{id}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> fuelTicket(@PathVariable UUID id, Authentication auth) {
        DownloadFile f = fuel.open(people.me(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public SiteDayQuery.Sheet sheet(@PathVariable UUID id, Authentication auth) {
        return query.sheet(people.me(auth), id);
    }
}
