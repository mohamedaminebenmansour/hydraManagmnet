package tn.hydra.place;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** One place of a line (docs/modules/place/suite.md): what follows from a step, what happened there, what must be ready before the work arrives. No amount. */
@RestController
@RequestMapping("/api/places")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class LinePlaceController {

    private final PlaceAccess access;
    private final LineWork work;
    private final PlaceStory story;
    private final SpecialPlaces specials;
    private final FreeWorks free;
    private final Rocks rocks;
    private final RockPieces rockPieces;
    private final RockPage rockPage;

    public LinePlaceController(PlaceAccess access, LineWork work, PlaceStory story, SpecialPlaces specials, FreeWorks free, Rocks rocks, RockPieces rockPieces, RockPage rockPage) {
        this.rockPage = rockPage;
        this.rockPieces = rockPieces;
        this.free = free;
        this.rocks = rocks;
        this.access = access;
        this.work = work;
        this.story = story;
        this.specials = specials;
    }

    /** Before « Enregistrer »: the work deduced, the hole left, what is about to be covered. */
    @GetMapping("/lines/{id}/ahead")
    @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
    public StepOrder.Look ahead(@PathVariable UUID id, @RequestParam String step, @RequestParam(required = false) BigDecimal from, @RequestParam BigDecimal to, Authentication auth) { return work.ahead(access.me(auth), id, step, from, to); }

    @GetMapping("/lines/{id}/story")
    public PlaceStory.Story story(@PathVariable UUID id, @RequestParam BigDecimal from, @RequestParam BigDecimal to, Authentication auth) { return story.of(access.me(auth), id, from, to); }

    @GetMapping("/pieces/{id}/story")
    public PlaceStory.Story pieceStory(@PathVariable UUID id, Authentication auth) { return story.ofPiece(access.me(auth), id); }

    @PutMapping("/pieces/{id}/specials")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void planPiece(@PathVariable UUID id, @RequestBody SpecialPlaces.Write body, Authentication auth) { specials.planPiece(access.me(auth), id, body); }

    @PutMapping("/lines/{id}/specials")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void plan(@PathVariable UUID id, @RequestBody SpecialPlaces.Write body, Authentication auth) { specials.plan(access.me(auth), id, body); }

    @DeleteMapping("/specials/{id}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID id, Authentication auth) { specials.remove(access.me(auth), id); }

    /** T395: a work said without a plan is good like this. */
    @PutMapping("/waiting/{entryId}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void keep(@PathVariable UUID entryId, @RequestBody(required = false) FreeWorks.Keep body, Authentication auth) { free.keep(access.me(auth), entryId, body); }

    /** T398: the beginning or the end of a rock, said by mistake. */
    @DeleteMapping("/rocks/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeRock(@PathVariable UUID id, Authentication auth) { rocks.cancel(access.me(auth), id); }

    /** T399: the office measured the rock, between two places of the plan. */
    @PostMapping("/rocks/measures")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void measureRock(@RequestBody RockPieces.Measure body, Authentication auth) { rockPieces.measure(access.me(auth), body); }

    /** T400: the page of the week, to sign. day: any day of that week; absent = this week. */
    @GetMapping(value = "/rocks/page", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> rockPage(@RequestParam UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("rocher-de-la-semaine.pdf").build().toString()).body(rockPage.of(access.me(auth), projectId, day));
    }

    /** T399: what the agent of the client answered; paper: the photo of the page that he signed. */
    @PostMapping(value = "/rocks/answers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answerRock(@RequestPart("answer") RockPieces.Answer body, @RequestPart(value = "paper", required = false) MultipartFile paper, Authentication auth) { rockPieces.answer(auth, access.me(auth), body, paper); }

    public record Ready(boolean ready) {}

    @PutMapping("/needs/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void ready(@PathVariable UUID id, @RequestBody Ready body, Authentication auth) { specials.ready(access.me(auth), id, body.ready()); }
}
