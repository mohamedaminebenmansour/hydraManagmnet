package tn.hydra.start;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * T157 « Mise en route », for who holds the settings of the company.
 *   GET    /api/company-start               the six lines, and what each size writes
 *   PUT    /api/company-start/size          one press; also needs the right to configure the circuits
 *   PUT    /api/company-start/marks/{item}  « Rien à reprendre » of a line, RATES, PAGE or MENU_ALL, with a reason
 *   DELETE same address
 */
@RestController
@RequestMapping("/api/company-start")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class CompanyStartController {

    public record SizeRequest(String size) {}

    public record MarkRequest(String reason) {}

    private final CompanyStartService service;

    public CompanyStartController(CompanyStartService service) {
        this.service = service;
    }

    @GetMapping
    public CompanyStartService.Page page(Authentication auth) { return service.page(auth); }

    @PutMapping("/size")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS') and hasAuthority('PERM_PROCESS_ADMIN')")
    public CompanyStartService.Page size(@RequestBody SizeRequest body, Authentication auth) { return service.choose(auth, body.size()); }

    /** T346: the morning e-mail, on for the company. */
    @PutMapping("/morning")
    public CompanyStartService.Page morning(Authentication auth) { return service.morning(auth); }

    @PutMapping("/marks/{item}")
    public CompanyStartService.Page mark(@PathVariable String item, @RequestBody MarkRequest body, Authentication auth) { return service.mark(auth, item, body.reason()); }

    @DeleteMapping("/marks/{item}")
    public CompanyStartService.Page unmark(@PathVariable String item, Authentication auth) { return service.unmark(auth, item); }
}
