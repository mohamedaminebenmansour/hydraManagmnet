package tn.hydra.organization;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.numbering.NumberFormats;

import java.util.List;

/**
 * T456 (docs/modules/platform/deux-entreprises.md): two settings of the page Entreprise.
 *   GET  /api/company/papers/usual           what a new contract proposes (every form reads it)
 *   PUT  /api/company/papers/usual
 *   GET  /api/company/papers/numbers         the look of the number of each paper
 *   PUT  /api/company/papers/numbers/{type}
 */
@RestController
@RequestMapping("/api/company/papers")
public class PaperSettingsController {

    public record PatternBody(String pattern) {}

    private final UsualConditions usual;
    private final NumberFormats formats;

    public PaperSettingsController(UsualConditions usual, NumberFormats formats) {
        this.usual = usual;
        this.formats = formats;
    }

    @GetMapping("/usual")
    @PreAuthorize("isAuthenticated()")
    public UsualConditions.Usual usual(Authentication auth) { return usual.read(usual.me(auth)); }

    @PutMapping("/usual")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public UsualConditions.Usual change(@RequestBody UsualConditions.Usual body, Authentication auth) { return usual.change(usual.me(auth), body); }

    @GetMapping("/numbers")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public List<NumberFormats.Look> numbers(Authentication auth) { return formats.looks(usual.me(auth).getOrgId()); }

    @PutMapping("/numbers/{type}")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public NumberFormats.Look number(@PathVariable String type, @RequestBody PatternBody body, Authentication auth) {
        var me = usual.me(auth);
        return formats.change(me.getOrgId(), me.getId(), type, body.pattern());
    }
}
