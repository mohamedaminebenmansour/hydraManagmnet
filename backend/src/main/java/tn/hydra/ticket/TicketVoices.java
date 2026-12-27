package tn.hydra.ticket;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T276 (docs/modules/place/voix-carte.md): the voice of a « signalement », for the page and for the phone. */
@Service
public class TicketVoices {

    private final TicketPlaces places;
    private final AppUserRepository users;

    public TicketVoices(TicketPlaces places, AppUserRepository users) {
        this.places = places;
        this.users = users;
    }

    /** The list of files of a ticket already checked, and the voice first when there is one. downloadUrl null: the sound was deleted after the delay of the company. */
    List<TicketPhotoService.PhotoResponse> with(Authentication auth, UUID ticket, List<TicketPhotoService.PhotoResponse> files) {
        TicketPlaces.Voice v = places.voice(me(auth), ticket);
        if (v == null) return files;
        List<TicketPhotoService.PhotoResponse> all = new ArrayList<>(files);
        all.addFirst(new TicketPhotoService.PhotoResponse(ticket, null, "VOICE", "Message vocal", null, null, v.erased() ? null : "/api/tickets/" + ticket + "/voice"));
        return all;
    }

    public AnswerVoice.Sound sound(Authentication auth, UUID ticket) { return places.sound(auth, me(auth), ticket); }

    public void heard(Authentication auth, List<UUID> tickets) { places.heard(auth, me(auth), tickets); }

    public List<TicketPlaces.Left> left(Authentication auth) { return places.left(me(auth)); }

    /** The voice on the map is not in the list of the person's own entries: the phone asks for both by the same door. */
    public boolean spoken(Authentication auth, UUID ticket) { return places.voice(me(auth), ticket) != null; }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
