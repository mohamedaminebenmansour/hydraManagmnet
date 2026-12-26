package tn.hydra.trial;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.answer.AnswerVoice;

import java.util.List;
import java.util.UUID;

/** T189 (docs/modules/trial/spec.md TR6 to TR9): « Un souci ? ». Every signed-in person writes; the gérant reads. HTTP only. */
@RestController
@RequestMapping("/api/troubles")
public class TroubleController {

    private final TroubleService troubles;

    public TroubleController(TroubleService troubles) { this.troubles = troubles; }

    @PostMapping
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody TroubleService.NewTrouble body, Authentication auth) { troubles.add(auth, body); }

    @GetMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    public List<TroubleService.Row> mine(Authentication auth) { return troubles.mine(auth); }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public TroubleService.Page list(@RequestParam(required = false) String state, @RequestParam(defaultValue = "0") int page, Authentication auth) { return troubles.list(auth, state, page); }

    @GetMapping("/support")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public TroubleService.Support support(Authentication auth) { return troubles.support(auth); }

    @GetMapping("/{id}/voice")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> voice(@PathVariable UUID id, Authentication auth) {
        AnswerVoice.Sound s = troubles.voice(auth, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(s.contentType())).body(s.content());
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable UUID id, @RequestBody TroubleService.Decision body, Authentication auth) { troubles.decide(auth, id, body); }
}
