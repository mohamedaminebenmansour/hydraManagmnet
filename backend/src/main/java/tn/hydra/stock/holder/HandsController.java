package tn.hydra.stock.holder;

import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;

/**
 * T144 (docs/modules/stock/entre-ses-mains.md): « Chez qui ? ».
 *   GET  /api/stock/holders, /export, /{id}, /{id}/papers/{document}   STOCK_VIEW, on the chantiers the person sees
 *   POST /api/stock/holders/{id}/acts                                  a return: STOCK_MOVE; an explanation: also STOCK_CONFIRM
 *   POST /api/stock/holders/{id}/acts/{move}/cancel
 */
@RestController
@RequestMapping("/api/stock/holders")
public class HandsController {

    private static final String READ = "hasAuthority('PERM_STOCK_VIEW')";
    private static final String WRITE = "hasAuthority('PERM_STOCK_MOVE')";

    private final HandsQuery query;
    private final HandsService service;

    public HandsController(HandsQuery query, HandsService service) {
        this.query = query;
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    public HandsQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID partyId, @RequestParam(required = false) String status,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(auth, new HandsQuery.Filter(projectId, partyId, status, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID partyId, @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"materiel-chez-qui.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(query.export(auth, new HandsQuery.Filter(projectId, partyId, status, q)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public HandsQuery.One one(@PathVariable UUID id, Authentication auth) { return query.one(auth, id); }

    @GetMapping("/{id}/papers/{documentId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> paper(@PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.paper(auth, id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @PostMapping(value = "/{id}/acts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void act(@PathVariable UUID id, @RequestPart("act") HandsService.NewAct act, @RequestPart(value = "paper", required = false) MultipartFile paper, Authentication auth) { service.act(auth, id, act, paper); }

    public record Why(String reason) {}

    @PostMapping("/{id}/acts/{moveId}/cancel")
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id, @PathVariable UUID moveId, @RequestBody Why why, Authentication auth) { service.cancel(auth, id, moveId, why.reason()); }
}
