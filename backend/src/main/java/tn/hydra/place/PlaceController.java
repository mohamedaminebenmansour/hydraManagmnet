package tn.hydra.place;

import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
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
import tn.hydra.document.service.DownloadFile;
import tn.hydra.ticket.TicketPlaces;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** « Ce soir » and « Avancement » (docs/modules/place/README.md): read by who reads the sheets, said by who sends entries, planned by who checks them. No amount in any answer. */
@RestController
@RequestMapping("/api/places")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class PlaceController {

    private static final String PLAN = "hasAuthority('PERM_FIELD_CHECK')", SAY = "hasAuthority('PERM_FIELD_CREATE')";

    private final PlaceAccess access;
    private final SiteMap map;
    private final Evening evening;
    private final LineWork lines;
    private final Pieces pieces;
    private final PlacePhotos photos;
    private final TicketPlaces tickets;

    public PlaceController(PlaceAccess access, SiteMap map, Evening evening, LineWork lines, Pieces pieces, PlacePhotos photos, TicketPlaces tickets) {
        this.access = access;
        this.map = map;
        this.evening = evening;
        this.lines = lines;
        this.pieces = pieces;
        this.photos = photos;
        this.tickets = tickets;
    }

    @GetMapping("/evening")
    public Evening.Report evening(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, Authentication auth) { return evening.read(access.me(auth), day); }

    @GetMapping
    public SiteMap.Page page(@RequestParam(required = false) UUID projectId, Authentication auth) { return map.page(access.me(auth), projectId); }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void settings(@RequestBody SiteMap.Change body, Authentication auth) { map.change(access.me(auth), body); }

    @PutMapping("/sites/{projectId}/position")
    @PreAuthorize(PLAN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void position(@PathVariable UUID projectId, @RequestBody SiteMap.Position body, Authentication auth) { map.place(access.me(auth), projectId, body); }

    @PostMapping("/messages")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public Map<String, UUID> message(@RequestBody TicketPlaces.NewSpot body, Authentication auth) { return Map.of("id", tickets.leave(auth, access.me(auth), body)); }

    @GetMapping("/photos/{documentId}")
    public ResponseEntity<Resource> photo(@PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = photos.read(access.me(auth), documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    // ---- Lines ----

    public record Pasted(String text) {}

    /** What HYDRA understands of the points pasted, before anything is written. */
    @PostMapping("/lines/read")
    @PreAuthorize(PLAN)
    public PointsText.Read read(@RequestBody Pasted body) { return PointsText.read(body.text()); }

    @PutMapping("/lines")
    @PreAuthorize(PLAN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void line(@RequestBody LineWork.Write body, Authentication auth) { lines.save(access.me(auth), body); }

    @DeleteMapping("/lines/{id}")
    @PreAuthorize(PLAN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable UUID id, Authentication auth) { lines.archive(access.me(auth), id); }

    @GetMapping("/lines/{id}/near")
    @PreAuthorize(SAY)
    public List<LineWork.Proposal> near(@PathVariable UUID id, @RequestParam(required = false) Double lat, @RequestParam(required = false) Double lng, Authentication auth) { return lines.near(access.me(auth), id, lat, lng); }

    @PostMapping(value = "/lines/{id}/seen", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SAY)
    public Map<String, BigDecimal> seen(@PathVariable UUID id, @RequestPart("seen") LineWork.Seen body, @RequestPart(value = "photo", required = false) MultipartFile photo, Authentication auth) {
        return Map.of("added", lines.seen(auth, access.me(auth), id, body, photo));
    }

    @DeleteMapping("/seen/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsee(@PathVariable UUID id, Authentication auth) { lines.cancel(access.me(auth), id); }

    @PostMapping("/lines/{id}/measures")
    @PreAuthorize(SAY)
    public Map<String, UUID> measure(@PathVariable UUID id, @RequestBody LineWork.Measure body, Authentication auth) { return Map.of("entryId", lines.measure(auth, access.me(auth), id, body)); }

    // ---- Structures ----

    @PostMapping("/pieces/model")
    @PreAuthorize(PLAN)
    public List<PieceModel.Piece> model(@RequestBody PieceModel.Ask body) { return PieceModel.cut(body); }

    @PutMapping("/pieces")
    @PreAuthorize(PLAN)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void structure(@RequestBody Pieces.Write body, Authentication auth) { pieces.save(access.me(auth), body); }

    @PostMapping(value = "/pieces/{id}/steps", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SAY)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void finish(@PathVariable UUID id, @RequestPart("done") Pieces.Finish body, @RequestPart(value = "photo", required = false) MultipartFile photo, Authentication auth) { pieces.finish(auth, access.me(auth), id, body, photo); }

    @DeleteMapping("/steps/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable UUID id, Authentication auth) { pieces.cancel(access.me(auth), id); }
}
