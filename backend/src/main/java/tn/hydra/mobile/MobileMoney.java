package tn.hydra.mobile;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;
import tn.hydra.field.MyBoxQuery;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.user.AppUser;

import java.util.List;

/**
 * T130 (SV11) « Mon argent » on the phone: the boxes this person holds and their last lines, from the queries of « Ma caisse », so the phone and
 * the office page always agree. ETag: 304 when nothing changed.
 */
@RestController
public class MobileMoney {

    public record Box(MyBoxQuery.MyBox box, List<MyBoxQuery.Line> lines) {}

    public record Money(List<Box> boxes) {}

    private final MyBoxQuery boxes;
    private final SiteEntryQuery people;
    private final Modules modules;

    public MobileMoney(MyBoxQuery boxes, SiteEntryQuery people, Modules modules) {
        this.modules = modules;
        this.boxes = boxes;
        this.people = people;
    }

    @GetMapping("/api/mobile/money")
    @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
    @Transactional(readOnly = true)
    public Money read(Authentication auth) {
        AppUser me = people.me(auth);
        if (modules.isOff(me.getOrgId(), HydraModule.CASH)) return new Money(List.of());        // T411
        return new Money(boxes.boxes(auth, me).stream().map(b -> new Box(b, boxes.lines(auth, me, b.id(), 0).items())).toList());
    }
}
