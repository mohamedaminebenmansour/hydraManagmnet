package tn.hydra.field;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.cash.count.CashCountService;
import tn.hydra.cash.count.CashGapService;
import tn.hydra.cash.ledger.TransitService;

import java.util.List;
import java.util.UUID;

/**
 * T68 « Ma caisse »: the boxes held by the person who asks, never another one. The right of the page « Saisies de terrain ».
 * T99 (D224): the holder also receives, counts, signs and explains, for these boxes only.
 */
@RestController
@RequestMapping("/api/my-cash-boxes")
@PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
public class MyBoxController {

    private final MyBoxQuery query;
    private final MyBoxDesk desk;
    private final SiteEntryQuery people;

    public MyBoxController(MyBoxQuery query, MyBoxDesk desk, SiteEntryQuery people) {
        this.query = query;
        this.desk = desk;
        this.people = people;
    }

    @GetMapping
    public List<MyBoxQuery.MyBox> boxes(Authentication auth) {
        return query.boxes(auth, people.me(auth));
    }

    @GetMapping("/{id}/lines")
    public MyBoxQuery.LinePage lines(@PathVariable UUID id, @RequestParam(defaultValue = "0") int page, Authentication auth) {
        return query.lines(auth, people.me(auth), id, page);
    }

    @GetMapping("/{id}/todo")
    public MyBoxDesk.Todo todo(@PathVariable UUID id, Authentication auth) {
        return desk.todo(auth, people.me(auth), id);
    }

    @PostMapping("/{id}/arrivals/{movementId}/receive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void receive(@PathVariable UUID id, @PathVariable UUID movementId, @RequestBody(required = false) TransitService.ConfirmRequest req,
                        Authentication auth) {
        desk.receive(auth, people.me(auth), id, movementId, req);
    }

    @PostMapping("/{id}/counts")
    @ResponseStatus(HttpStatus.CREATED)
    public CashCountService.CountResult count(@PathVariable UUID id, @RequestBody CashCountService.CountRequest req, Authentication auth) {
        return desk.count(auth, people.me(auth), id, req);
    }

    @PostMapping("/{id}/counts/{countId}/sign")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sign(@PathVariable UUID id, @PathVariable UUID countId, @RequestBody CashCountService.SignRequest req, Authentication auth) {
        desk.sign(auth, people.me(auth), id, countId, req);
    }

    @PostMapping("/{id}/gaps/{gapId}/explain")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void explain(@PathVariable UUID id, @PathVariable UUID gapId, @RequestBody CashGapService.ExplainRequest req, Authentication auth) {
        desk.explain(auth, people.me(auth), id, gapId, req);
    }
}
