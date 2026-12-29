package tn.hydra.field;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** T391: who answers when a delivery is not complete. A rule of the company. */
@RestController
@RequestMapping("/api/delivery-settings")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class DeliverySettingController {

    private final DeliveryPeople people;
    private final SiteEntryQuery query;

    public DeliverySettingController(DeliveryPeople people, SiteEntryQuery query) {
        this.people = people;
        this.query = query;
    }

    @GetMapping
    public DeliveryPeople.Settings read(Authentication auth) { return people.of(query.me(auth).getOrgId()); }

    @PutMapping
    public DeliveryPeople.Settings change(@RequestBody DeliveryPeople.Settings body, Authentication auth) { return people.change(query.me(auth), body); }
}
