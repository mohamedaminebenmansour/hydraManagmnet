package tn.hydra.subcontract;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;

import java.time.YearMonth;
import java.util.UUID;

/** T352: GET /api/subcontracts/{id}/site, his people, his machines and his accepted work, one month at a time. Never an amount: who follows the contract reads it. */
@RestController
public class ContractSiteController {

    private final ContractSite site;
    private final SubcontractAccess access;

    public ContractSiteController(ContractSite site, SubcontractAccess access) {
        this.site = site;
        this.access = access;
    }

    @GetMapping("/api/subcontracts/{id}/site")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public ContractSite.Page site(@PathVariable UUID id, @RequestParam(required = false) String month, Authentication auth) {
        return site.page(access.me(auth), id, month == null ? null : month(month));
    }

    private static YearMonth month(String said) {
        if (!said.matches("20\\d{2}-(0[1-9]|1[0-2])")) throw new BadRequestException("MONTH_INVALID", "Mois invalide : attendu AAAA-MM.");
        return YearMonth.parse(said);
    }
}
