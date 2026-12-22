package tn.hydra.field;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** T68 « Ma caisse »: the boxes held by the person who asks, never another one. The right of the page « Saisies de terrain ». */
@RestController
@RequestMapping("/api/my-cash-boxes")
@PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
public class MyBoxController {

    private final MyBoxQuery query;
    private final SiteEntryQuery people;

    public MyBoxController(MyBoxQuery query, SiteEntryQuery people) {
        this.query = query;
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
}
