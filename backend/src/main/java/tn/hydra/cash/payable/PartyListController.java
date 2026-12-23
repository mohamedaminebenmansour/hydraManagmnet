package tn.hydra.cash.payable;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** T75: the list « Tiers » with what we owe (PartyListQuery), and its Excel file. Reads only; a party is written by PartyController. */
@RestController
@RequestMapping("/api/parties/list")
@PreAuthorize("hasAuthority('PERM_CASH_READ')")
public class PartyListController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final PartyListQuery parties;

    public PartyListController(PartyListQuery parties) {
        this.parties = parties;
    }

    @GetMapping
    public PartyListQuery.Page list(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String type,
                                    @RequestParam(required = false) String state, @RequestParam(defaultValue = "false") boolean owed, @RequestParam(defaultValue = "false") boolean todo,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return parties.list(auth, new PartyListQuery.Filter(q, type, state, owed, todo), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String type,
                                         @RequestParam(required = false) String state, @RequestParam(defaultValue = "false") boolean owed, @RequestParam(defaultValue = "false") boolean todo) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("tiers.xlsx").build().toString())
                .body(parties.export(auth, new PartyListQuery.Filter(q, type, state, owed, todo)));
    }
}
