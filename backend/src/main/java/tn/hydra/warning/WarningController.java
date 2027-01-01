package tn.hydra.warning;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** T385: the three warnings of this person, each one by its right: the stock by STOCK_VIEW, the machines by MACHINE_READ, on the chantiers they see. */
@RestController
@RequestMapping("/api/warnings")
public class WarningController {

    private final WarningQuery query;
    private final WarningWords words;

    public WarningController(WarningQuery query, WarningWords words) {
        this.query = query;
        this.words = words;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_STOCK_VIEW', 'PERM_MACHINE_READ')")
    public WarningQuery.Page page(Authentication auth) { return query.page(auth); }

    @PostMapping("/useless")
    @PreAuthorize("hasAnyAuthority('PERM_STOCK_VIEW', 'PERM_MACHINE_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void useless(Authentication auth, @RequestBody WarningWords.Said said) { words.useless(auth, said); }

    @PostMapping("/back")
    @PreAuthorize("hasAnyAuthority('PERM_STOCK_VIEW', 'PERM_MACHINE_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void back(Authentication auth, @RequestBody WarningWords.Said said) { words.takeBack(auth, said); }
}
