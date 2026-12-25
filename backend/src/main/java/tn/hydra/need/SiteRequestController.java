package tn.hydra.need;

import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.document.service.DownloadFile;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T164 (docs/modules/field/besoin.md) « J'ai besoin de… ».
 *   GET  /api/site-requests, /export, /{id}, /{id}/photos/{document}, /{id}/voice   what I asked, decide or serve
 *   GET  /api/site-requests/start?projectId, POST /answers                          the form, and what HYDRA already knows; FIELD_CREATE
 *   POST /api/site-requests                                                         multipart: request (JSON) + files; FIELD_CREATE
 *   POST /{id}/cancel, /{id}/explain                                                the person who asked
 *   POST /{id}/give, /move, /to-buy (STOCK_MOVE) · /order (PURCHASE_WRITE) · /plan, /say, /refuse (who has it)
 *   GET  /api/site-requests/promised?projectId&day                                  on the page of a day; SITE_DAY_READ
 * The decision itself is a visa like any other: /api/processes.
 */
@RestController
@RequestMapping("/api/site-requests")
public class SiteRequestController {

    private static final String READ = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK', 'PERM_STOCK_MOVE', 'PERM_PURCHASE_WRITE', 'PERM_SITE_DAY_READ')";
    private static final String ASK = "hasAuthority('PERM_FIELD_CREATE')";
    private static final String STORE = "hasAuthority('PERM_STOCK_MOVE')";

    public record Words(String text) {}

    private final SiteRequestQuery query;
    private final SiteRequestAsk ask;
    private final SiteRequestServe serve;

    public SiteRequestController(SiteRequestQuery query, SiteRequestAsk ask, SiteRequestServe serve) {
        this.query = query;
        this.ask = ask;
        this.serve = serve;
    }

    @GetMapping
    @PreAuthorize(READ)
    public SiteRequestQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String kind,
                                      @RequestParam(required = false) String view, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(query.me(auth), new SiteRequestQuery.Filter(projectId, state, kind, view, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String kind,
                                         @RequestParam(required = false) String view, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"demandes-du-chantier.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(query.me(auth), new SiteRequestQuery.Filter(projectId, state, kind, view, q)));
    }

    @GetMapping("/start")
    @PreAuthorize(ASK)
    public SiteRequestQuery.Start start(@RequestParam UUID projectId, Authentication auth) { return query.start(query.me(auth), projectId); }

    @PostMapping("/answers")
    @PreAuthorize(ASK)
    public List<SiteRequestAnswers.Answer> answers(@RequestBody SiteRequestAnswers.Ask body, Authentication auth) { return query.answers(query.me(auth), body); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(ASK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ask(@RequestPart("request") SiteRequestAsk.NewRequest request, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) { ask.ask(auth, request, files); }

    @GetMapping("/promised")
    @PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
    public List<SiteRequestQuery.Promise> promised(@RequestParam UUID projectId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, Authentication auth) {
        return query.promised(query.me(auth), projectId, day);
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public SiteRequestQuery.Detail one(@PathVariable UUID id, Authentication auth) { return query.detail(query.me(auth), id); }

    @GetMapping("/{id}/photos/{documentId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> photo(@PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.photo(query.me(auth), id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @GetMapping("/{id}/voice")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> voice(@PathVariable UUID id, Authentication auth) {
        AnswerVoice.Sound s = query.voice(query.me(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(s.contentType())).cacheControl(CacheControl.noStore()).body(s.content());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(ASK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id, Authentication auth) { ask.cancel(auth, id); }

    @PostMapping("/{id}/explain")
    @PreAuthorize(ASK)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void explain(@PathVariable UUID id, @RequestBody Words body, Authentication auth) { ask.explain(auth, id, body.text()); }

    @PostMapping("/{id}/give")
    @PreAuthorize(STORE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void give(@PathVariable UUID id, @RequestBody SiteRequestServe.Given body, Authentication auth) { serve.give(auth, id, body); }

    @PostMapping("/{id}/move")
    @PreAuthorize(STORE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void move(@PathVariable UUID id, @RequestBody SiteRequestServe.Given body, Authentication auth) { serve.move(auth, id, body); }

    @PostMapping("/{id}/to-buy")
    @PreAuthorize(STORE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void toBuy(@PathVariable UUID id, Authentication auth) { serve.toBuy(auth, id); }

    @PostMapping("/{id}/order")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public Map<String, UUID> order(@PathVariable UUID id, @RequestBody SiteRequestServe.Ordered body, Authentication auth) { return Map.of("orderId", serve.order(auth, id, body)); }

    @PostMapping("/{id}/plan")
    @PreAuthorize(READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void plan(@PathVariable UUID id, @RequestBody SiteRequestServe.Planned body, Authentication auth) { serve.plan(auth, id, body); }

    @PostMapping("/{id}/say")
    @PreAuthorize(READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void say(@PathVariable UUID id, @RequestBody SiteRequestServe.Said body, Authentication auth) { serve.say(auth, id, body); }

    @PostMapping("/{id}/refuse")
    @PreAuthorize(READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void refuse(@PathVariable UUID id, @RequestBody Words body, Authentication auth) { serve.refuse(auth, id, body.text()); }
}
