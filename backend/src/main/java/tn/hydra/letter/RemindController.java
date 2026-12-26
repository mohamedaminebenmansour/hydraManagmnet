package tn.hydra.letter;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T191: « Relancer » a client, a supplier or a subcontractor (docs/modules/letter/relancer.md). The rights of the thing itself are read by RemindService (RL10). */
@RestController
@RequestMapping("/api/reminders")
public class RemindController {

    private static final String READ = "hasAnyAuthority('PERM_MARKET_READ', 'PERM_PURCHASE_READ', 'PERM_SUBCONTRACT_READ')";
    private static final String WRITE = "hasAnyAuthority('PERM_LETTER_WRITE', 'PERM_PURCHASE_WRITE', 'PERM_SUBCONTRACT_WRITE')";

    private final MarketAccess people;
    private final RemindService service;

    public RemindController(MarketAccess people, RemindService service) {
        this.people = people;
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    public RemindService.Page page(@RequestParam RemindRules.Kind kind, @RequestParam UUID id, Authentication auth) {
        return service.page(people.me(auth), kind, id);
    }

    @PostMapping
    @PreAuthorize(WRITE)
    public ResponseEntity<RemindService.Page> write(@RequestBody RemindService.WriteRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(service.after(me, service.write(me, body)));
    }

    @PostMapping("/{id}/sent")
    @PreAuthorize(WRITE)
    public RemindService.Page sent(@PathVariable UUID id, @RequestBody RemindService.SentRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        service.sent(auth, me, id, body);
        return service.after(me, id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public RemindService.Page cancel(@PathVariable UUID id, @RequestBody LetterService.WhyRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        service.cancel(me, id, body);
        return service.after(me, id);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> print(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"relance.pdf\"").body(service.print(people.me(auth), id));
    }
}
