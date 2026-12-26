package tn.hydra.subcontract;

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
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T179: the text of one contract. HTTP only.
 *   GET  /api/subcontracts/{id}/text                what can be made, what is made
 *   POST /api/subcontracts/{id}/text                fill a model, keep the text
 *   GET  /api/subcontracts/{id}/text/{text}/pdf     to print
 */
@RestController
@RequestMapping("/api/subcontracts/{id}/text")
public class ContractTextController {

    private final ContractTextService texts;
    private final SubcontractAccess access;

    public ContractTextController(ContractTextService texts, SubcontractAccess access) {
        this.texts = texts;
        this.access = access;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public ContractTextService.Page page(Authentication auth, @PathVariable UUID id) { return texts.page(access.me(auth), id); }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_WRITE')")
    public ContractTextService.Page make(Authentication auth, @PathVariable UUID id, @RequestBody ContractTextService.MakeRequest r) {
        texts.make(access.me(auth), id, r);
        return page(auth, id);
    }

    @GetMapping("/{text}/pdf")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public ResponseEntity<byte[]> pdf(Authentication auth, @PathVariable UUID id, @PathVariable UUID text) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("contrat.pdf").build().toString())
                .body(texts.pdf(access.me(auth), id, text));
    }
}
