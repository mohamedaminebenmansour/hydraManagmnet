package tn.hydra.mobile;

import jakarta.servlet.http.HttpServletRequest;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.answer.AnswerVoice;

import java.io.IOException;
import java.util.UUID;

/**
 * T129 (docs/modules/terrain-mobile.md §0). Only with the token of a phone.
 *   POST /api/mobile/entries                                     up to 50 entries, one answer per entry
 *   PUT  /api/mobile/media/{id}?entryId&kind=PHOTO|VOICE&sha256  the raw bytes of one file: 201 received, 200 already here
 *   GET  /api/mobile/entries                                     what became of my entries (ETag: 304 when nothing changed)
 *   GET  /api/mobile/answers/{id}/voice                          the voice of the office in a refusal of my entry
 */
@RestController
public class MobileEntryController {

    private static final String SENDS = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_TICKET_WRITE', 'PERM_PAPER_SEND')";

    private final MobileIntake intake;
    private final MobileFiles files;
    private final MobileMine mine;

    public MobileEntryController(MobileIntake intake, MobileFiles files, MobileMine mine) {
        this.intake = intake;
        this.files = files;
        this.mine = mine;
    }

    @PostMapping("/api/mobile/entries")
    @PreAuthorize(SENDS)
    public MobileEntry.Results receive(@RequestBody MobileEntry.Batch body, Authentication auth) { return intake.receive(auth, body); }

    @PutMapping("/api/mobile/media/{id}")
    @PreAuthorize(SENDS)
    public ResponseEntity<Void> file(@PathVariable UUID id, @RequestParam UUID entryId, @RequestParam String kind, @RequestParam String sha256,
                                     HttpServletRequest request, Authentication auth) throws IOException {
        byte[] content = request.getInputStream().readNBytes(PhoneFile.MAX_BYTES + 1);
        boolean added = files.receive(auth, entryId, id, PhoneFile.of(kind, sha256, content));
        return ResponseEntity.status(added ? HttpStatus.CREATED : HttpStatus.OK).build();
    }

    @GetMapping("/api/mobile/entries")
    @PreAuthorize(SENDS)
    public MobileMine.Mine mine(Authentication auth) { return mine.read(auth); }

    @GetMapping("/api/mobile/answers/{id}/voice")
    @PreAuthorize(SENDS)
    public ResponseEntity<byte[]> voice(@PathVariable UUID id, Authentication auth) {
        AnswerVoice.Sound s = mine.voice(auth, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(s.contentType())).body(s.content());
    }
}
