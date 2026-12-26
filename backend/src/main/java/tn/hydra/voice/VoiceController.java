package tn.hydra.voice;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.need.SiteRequestAsk;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T176 (docs/modules/field/a-ecouter.md) « À écouter ».
 *   GET  /api/voices, /export, /start, /{id}, /{id}/parts/{part}, /{id}/known   what I said, added, or listen to
 *   GET  /api/voices/of/{target}                                                « Dit par… » beside a request or a problem
 *   POST /api/voices                                                            multipart: message (JSON) + files; FIELD_CREATE or VOICE_LISTEN
 *   POST /{id}/take, /needs, /problems, /join, /finish, /ask, /answer, /close, /reopen, /correct   VOICE_LISTEN
 *   POST /{id}/give, GET /{id}/help, PUT /{id}/phone                            VOICE_LISTEN (T185): another listener; what is known of who speaks; his number
 *   POST /{id}/reply                                                            who said it, or who listens
 *   GET, PUT /api/voices/settings, PUT /settings/{projectId}                    « Qui écoute ? »
 */
@RestController
@RequestMapping("/api/voices")
public class VoiceController {

    private static final String READ = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_VOICE_LISTEN', 'PERM_STOCK_MOVE', 'PERM_PURCHASE_WRITE')";
    private static final String SEND = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_VOICE_LISTEN')";
    private static final String LISTEN = "hasAuthority('PERM_VOICE_LISTEN')";

    public record Words(String text) {}
    public record Listener(UUID listenerId) {}
    public record Target(UUID id) {}
    public record Gift(UUID personId, String word) {}
    public record Phone(String phone) {}

    private final VoiceIntake intake;
    private final VoiceQuery query;
    private final VoiceDesk desk;
    private final VoiceSettings settings;
    private final VoiceHelp help;
    private final VoicePrivate secret;

    public VoiceController(VoiceIntake intake, VoiceQuery query, VoiceDesk desk, VoiceSettings settings, VoiceHelp help, VoicePrivate secret) {
        this.intake = intake;
        this.query = query;
        this.desk = desk;
        this.settings = settings;
        this.help = help;
        this.secret = secret;
    }

    @GetMapping
    @PreAuthorize(READ)
    public VoiceQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID who, @RequestParam(required = false) String source,
                                @RequestParam(required = false) String kind, @RequestParam(required = false) Boolean urgent, @RequestParam(required = false) String state,
                                @RequestParam(required = false) String view, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q,
                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(auth, new VoiceQuery.Filter(projectId, who, source, kind, urgent, state, view, from, to, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID who, @RequestParam(required = false) String source,
                                         @RequestParam(required = false) String kind, @RequestParam(required = false) Boolean urgent, @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String view, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"messages-du-chantier.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(auth, new VoiceQuery.Filter(projectId, who, source, kind, urgent, state, view, from, to, q)));
    }

    @GetMapping("/start")
    @PreAuthorize(SEND)
    public VoiceQuery.Start start(Authentication auth) { return query.start(auth); }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SEND)
    public VoiceIntake.Kept receive(@RequestPart("message") VoiceIntake.NewMessage message, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        return intake.receive(auth, message, files);
    }

    @GetMapping("/of/{target}")
    @PreAuthorize("isAuthenticated()")
    public List<VoiceQuery.Origin> of(@PathVariable UUID target, Authentication auth) { return query.origins(auth, target); }

    @GetMapping("/settings")
    @PreAuthorize(LISTEN)
    public VoiceSettings.Settings settings(Authentication auth) { return settings.read(auth); }

    @PutMapping("/settings")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void company(@RequestBody VoiceSettings.Company body, Authentication auth) { settings.company(auth, body); }

    @PutMapping("/settings/{projectId}")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void site(@PathVariable UUID projectId, @RequestBody Listener body, Authentication auth) { settings.site(auth, projectId, body.listenerId()); }

    /** T186: after how many months the sounds are deleted; months: what another delay would do. */
    @GetMapping("/keep")
    @PreAuthorize(LISTEN)
    public VoicePrivate.Keep keep(@RequestParam(required = false) Integer months, Authentication auth) { return secret.keep(auth, months); }

    @PutMapping("/keep")
    @PreAuthorize(LISTEN)
    public VoicePrivate.Keep setKeep(@RequestBody VoicePrivate.Months body, Authentication auth) { return secret.setKeep(auth, body.months()); }

    /** T197: « J'ai compris », under the sounds that cannot go to a file. */
    @PostMapping("/keep/stuck-seen")
    @PreAuthorize(LISTEN)
    public VoicePrivate.Keep stuckSeen(Authentication auth) { return secret.stuckSeen(auth); }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public VoiceQuery.Detail one(@PathVariable UUID id, Authentication auth) { return query.detail(auth, id); }

    @GetMapping("/{id}/known")
    @PreAuthorize(LISTEN)
    public List<VoiceQuery.Known> known(@PathVariable UUID id, Authentication auth) { return query.known(auth, id); }

    /** The original, never changed: an old phone that cannot play it can save it. */
    @GetMapping("/{id}/parts/{part}")
    @PreAuthorize(READ)
    public ResponseEntity<Object> part(@PathVariable UUID id, @PathVariable UUID part, Authentication auth) {
        VoiceQuery.Sound s = query.sound(auth, id, part);
        boolean photo = s.photo() != null;
        if (!photo) secret.heard(auth, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo ? s.photo().contentType() : s.contentType())).cacheControl(CacheControl.noStore())
                .header("Content-Disposition", "inline").header("X-Content-Type-Options", "nosniff").body(photo ? s.photo().resource() : s.content());
    }

    @PostMapping("/{id}/parts/{part}/hide")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@PathVariable UUID id, @PathVariable UUID part, @RequestBody Words body, Authentication auth) { secret.hide(auth, id, part, body.text()); }

    @PostMapping("/{id}/parts/{part}/show")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void show(@PathVariable UUID id, @PathVariable UUID part, Authentication auth) { secret.show(auth, id, part); }

    @PostMapping("/{id}/parts/{part}/erase")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void erase(@PathVariable UUID id, @PathVariable UUID part, Authentication auth) { secret.erase(auth, id, part); }

    @GetMapping("/{id}/heard")
    @PreAuthorize(LISTEN)
    public List<VoicePrivate.Heard> heard(@PathVariable UUID id, Authentication auth) { return secret.heardBy(auth, id); }

    @PostMapping("/{id}/take")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void take(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean instead, Authentication auth) { desk.take(auth, id, instead); }

    @PostMapping("/{id}/give")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void give(@PathVariable UUID id, @RequestBody Gift body, Authentication auth) { desk.give(auth, id, body.personId(), body.word()); }

    @GetMapping("/{id}/help")
    @PreAuthorize(LISTEN)
    public VoiceHelp.Help help(@PathVariable UUID id, Authentication auth) { return help.read(auth, id); }

    @PutMapping("/{id}/phone")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void phone(@PathVariable UUID id, @RequestBody Phone body, Authentication auth) { help.phone(auth, id, body.phone()); }

    @PostMapping("/{id}/needs")
    @PreAuthorize("hasAuthority('PERM_VOICE_LISTEN') and hasAuthority('PERM_FIELD_CREATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void need(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean finish, @RequestBody SiteRequestAsk.NewRequest body, Authentication auth) { desk.need(auth, id, body, finish); }

    @PostMapping("/{id}/problems")
    @PreAuthorize("hasAuthority('PERM_VOICE_LISTEN') and hasAuthority('PERM_TICKET_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void problem(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean finish, @RequestBody VoiceDesk.Problem body, Authentication auth) { desk.problem(auth, id, body, finish); }

    @PostMapping("/{id}/join")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void join(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean finish, @RequestBody Target body, Authentication auth) { desk.join(auth, id, body.id(), finish); }

    @PostMapping("/{id}/finish")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void finish(@PathVariable UUID id, Authentication auth) { desk.finish(auth, id); }

    @PostMapping(value = "/{id}/ask", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ask(@PathVariable UUID id, @RequestPart("words") Words words, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) { desk.ask(auth, id, words.text(), files); }

    @PostMapping(value = "/{id}/answer", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@PathVariable UUID id, @RequestPart("words") Words words, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) { desk.answer(auth, id, words.text(), files); }

    @PostMapping(value = "/{id}/reply", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SEND)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reply(@PathVariable UUID id, @RequestPart("words") Words words, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) { desk.reply(auth, id, words.text(), files); }

    @PostMapping("/{id}/reopen")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reopen(@PathVariable UUID id, Authentication auth) { desk.reopen(auth, id); }

    @PostMapping("/{id}/close")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID id, @RequestBody Words body, Authentication auth) { desk.close(auth, id, body.text()); }

    @PostMapping("/{id}/correct")
    @PreAuthorize(LISTEN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void correct(@PathVariable UUID id, @RequestBody VoiceDesk.Correction body, Authentication auth) { desk.correct(auth, id, body); }
}
