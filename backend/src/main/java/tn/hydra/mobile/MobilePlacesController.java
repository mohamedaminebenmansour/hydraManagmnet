package tn.hydra.mobile;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.place.PhonePlaces;
import tn.hydra.ticket.TicketVoices;

import java.util.List;
import java.util.UUID;

/**
 * T259, T276 (docs/modules/place/hors-ligne.md). Only with the token of a phone.
 *   GET  /api/mobile/places        the lines, the structures and the problems of the chantiers of this person, and what was left on the map for them (ETag: 304 when nothing changed)
 *   POST /api/mobile/places/heard  the voices that this person played, said when the network is there
 */
@RestController
public class MobilePlacesController {

    private static final String SENDS = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_TICKET_WRITE', 'PERM_PAPER_SEND')";

    /** ids: of the messages, at most 200. */
    public record Heard(List<UUID> ids) {}

    private final PhonePlaces places;
    private final TicketVoices voices;

    public MobilePlacesController(PhonePlaces places, TicketVoices voices) {
        this.places = places;
        this.voices = voices;
    }

    @GetMapping("/api/mobile/places")
    @PreAuthorize(SENDS)
    public PhonePlaces.Places places(Authentication auth) { return places.read(auth); }

    @PostMapping("/api/mobile/places/heard")
    @PreAuthorize(SENDS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void heard(@RequestBody Heard body, Authentication auth) { voices.heard(auth, body.ids()); }
}
