package tn.hydra.stock;

import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T117 (docs/modules/stock/sortie.md): the exits of the stores.
 *   GET  /api/stock/exits, /export, /photos/{document}   STOCK_VIEW, on the chantiers the person sees
 *   GET  /api/stock/exits/places, /start                 what the form offers; STOCK_MOVE
 *   POST /api/stock/exits                                one exit, several lines, its photos; STOCK_MOVE
 * An exit is taken back line by line with POST /api/stock/moves/{id}/reverse.
 */
@RestController
@RequestMapping("/api/stock/exits")
public class StockExitController {

    private static final String READ = "hasAuthority('PERM_STOCK_VIEW')";
    private static final String WRITE = "hasAuthority('PERM_STOCK_MOVE')";

    private final StockExitQuery query;
    private final StockExitService service;

    public StockExitController(StockExitQuery query, StockExitService service) {
        this.query = query;
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    public StockExitQuery.ExitPage list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String kind, @RequestParam(required = false) UUID articleId,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(query.me(auth), new StockExitQuery.Filter(projectId, kind, articleId, from, to, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String kind, @RequestParam(required = false) UUID articleId,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"sorties-de-stock.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(query.me(auth), new StockExitQuery.Filter(projectId, kind, articleId, from, to, q)));
    }

    @GetMapping("/photos/{documentId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> photo(@PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.photo(query.me(auth), documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @GetMapping("/places")
    @PreAuthorize(WRITE)
    public StockExitQuery.Places places(Authentication auth) { return query.places(query.me(auth)); }

    @GetMapping("/start")
    @PreAuthorize(WRITE)
    public StockExitQuery.Start start(@RequestParam UUID locationId, @RequestParam(required = false) UUID projectId, Authentication auth) {
        return query.start(query.me(auth), locationId, projectId);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void post(@RequestPart("exit") StockExitService.NewExit exit, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        service.post(auth, exit, files);
    }
}
