package tn.hydra.imports;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.exception.BadRequestException;

import java.io.IOException;

/** T82: lists from Excel, with the right of the form that creates one record (IX8). */
@RestController
@RequestMapping("/api/imports")
public class ImportController {

    private static final String PARTIES = "hasAuthority('PERM_PARTY_MANAGE')", ITEMS = "hasAuthority('PERM_STOCK_ADMIN')";
    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private final ImportService service;
    private final PartyImport parties;
    private final ItemImport items;

    ImportController(ImportService service, PartyImport parties, ItemImport items) {
        this.service = service;
        this.parties = parties;
        this.items = items;
    }

    @GetMapping("/parties/template")
    @PreAuthorize(PARTIES)
    public ResponseEntity<byte[]> partyTemplate() { return file(service.template(parties), "modele-tiers.xlsx"); }

    @PostMapping("/parties/preview")
    @PreAuthorize(PARTIES)
    public ImportService.Preview partyPreview(@RequestParam MultipartFile file, @RequestParam(required = false) String type, Authentication auth) {
        return service.preview(auth, parties, bytes(file), file.getOriginalFilename(), type);
    }

    @PostMapping("/parties")
    @PreAuthorize(PARTIES)
    public ImportService.Result partyRun(@RequestBody ImportService.Request body, Authentication auth) { return service.run(auth, parties, body); }

    @GetMapping("/items/template")
    @PreAuthorize(ITEMS)
    public ResponseEntity<byte[]> itemTemplate() { return file(service.template(items), "modele-articles.xlsx"); }

    @PostMapping("/items/preview")
    @PreAuthorize(ITEMS)
    public ImportService.Preview itemPreview(@RequestParam MultipartFile file, Authentication auth) {
        return service.preview(auth, items, bytes(file), file.getOriginalFilename(), null);
    }

    @PostMapping("/items")
    @PreAuthorize(ITEMS)
    public ImportService.Result itemRun(@RequestBody ImportService.Request body, Authentication auth) { return service.run(auth, items, body); }

    private static byte[] bytes(MultipartFile file) {
        if (file.getSize() > MAX_BYTES) throw new BadRequestException("IMPORT_TOO_BIG", "Fichier trop lourd (5 Mo au plus).");
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Le fichier n'a pas pu être lu.");
        }
    }

    private static ResponseEntity<byte[]> file(byte[] data, String name) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(data);
    }
}
