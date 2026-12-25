package tn.hydra.field;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** T162: the teams of a chantier. GET ?projectId (SITE_DAY_READ); POST ?projectId, PUT /{id}, DELETE /{id}?version (FIELD_CHECK, on this chantier). */
@RestController
@RequestMapping("/api/site-teams")
public class SiteTeamController {

    private static final String WRITE = "hasAuthority('PERM_FIELD_CHECK')";

    private final SiteEntryQuery people;
    private final SiteTeams teams;

    public SiteTeamController(SiteEntryQuery people, SiteTeams teams) {
        this.people = people;
        this.teams = teams;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
    public SiteTeams.Page page(@RequestParam UUID projectId, Authentication auth) { return teams.page(people.me(auth), projectId); }

    @PostMapping
    @PreAuthorize(WRITE)
    public Map<String, UUID> add(@RequestParam UUID projectId, @RequestBody SiteTeams.NewTeam body, Authentication auth) { return Map.of("id", teams.add(people.me(auth), projectId, body)); }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody SiteTeams.NewTeam body, Authentication auth) { teams.change(people.me(auth), id, body); }

    @DeleteMapping("/{id}")
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void archive(@PathVariable UUID id, @RequestParam int version, Authentication auth) { teams.archive(people.me(auth), id, version); }
}
