package tn.hydra.imports;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.exception.BadRequestException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

/** T82, T455: lists from Excel, with the rights of the form that creates one record (IX8). kind: parties, items, subs, stock or cash. */
@RestController
@RequestMapping("/api/imports/{kind}")
public class ImportController {

    private static final String MAY = "@importService.may(authentication, #kind)";
    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private final ImportService service;

    ImportController(ImportService service) { this.service = service; }

    @GetMapping("/template")
    @PreAuthorize(MAY)
    public ResponseEntity<byte[]> template(@PathVariable String kind) {
        ListImport list = service.kind(kind);
        return file(service.template(list), "modele-" + list.title().toLowerCase(java.util.Locale.ROOT) + ".xlsx");
    }

    @PostMapping("/preview")
    @PreAuthorize(MAY)
    public ImportService.Preview preview(@PathVariable String kind, @RequestParam MultipartFile file, @RequestParam(required = false) String type, Authentication auth) {
        return service.preview(auth, service.kind(kind), bytes(file), file.getOriginalFilename(), type);
    }

    @PostMapping
    @PreAuthorize(MAY)
    public ImportService.Result run(@PathVariable String kind, @RequestBody ImportService.Request body, Authentication auth) { return service.run(auth, service.kind(kind), body); }

    @GetMapping("/done")
    @PreAuthorize(MAY)
    public List<ImportService.Done> done(@PathVariable String kind, Authentication auth) { return service.done(auth, service.kind(kind)); }

    @PostMapping("/done/{id}/undo")
    @PreAuthorize(MAY)
    public ImportService.Done undo(@PathVariable String kind, @PathVariable UUID id, Authentication auth) { return service.undo(auth, service.kind(kind), id); }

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
