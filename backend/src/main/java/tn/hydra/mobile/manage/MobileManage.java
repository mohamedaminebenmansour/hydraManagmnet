package tn.hydra.mobile.manage;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.RevisionService;
import tn.hydra.field.SiteDayStory;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.guard.Control;
import tn.hydra.process.DecisionQuery;
import tn.hydra.warning.WarningWords;

import java.util.UUID;

/** T382 (docs/modules/gestion-telephone.md, SV28): « Gestion » on the phone. Reading keeps an ETag; a decision needs the network and is never kept to be sent later. */
@RestController
public class MobileManage {

    private final ManageList list;
    private final ManageDecide decide;
    private final SiteDayStory story;
    private final SiteEntryQuery people;
    private final RevisionService papers;
    private final WarningWords words;

    public MobileManage(ManageList list, ManageDecide decide, SiteDayStory story, SiteEntryQuery people, RevisionService papers, WarningWords words) {
        this.words = words;
        this.papers = papers;
        this.people = people;
        this.story = story;
        this.list = list;
        this.decide = decide;
    }

    @GetMapping("/api/mobile/manage")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ManageList.Page read(Authentication auth) { return list.read(auth); }

    @PostMapping("/api/mobile/manage/decide")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ManageList.Page decide(Authentication auth, @RequestBody ManageDecide.Answer answer) {
        decide.decide(auth, answer);
        return list.read(auth);
    }

    /** T385: « Pas utile » on a warning, and « Annuler »; back with the page as it is then. */
    public record Word(boolean back, Control kind, UUID projectId, UUID subjectId, String mark) {}

    @PostMapping("/api/mobile/manage/warnings")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ManageList.Page word(Authentication auth, @RequestBody Word w) {
        WarningWords.Said said = new WarningWords.Said(w.kind(), w.projectId(), w.subjectId(), w.mark());
        if (w.back()) words.takeBack(auth, said);
        else words.useless(auth, said);
        return list.read(auth);
    }

    /** A photo of the site: the same rule as « Journées ». */
    @GetMapping("/api/mobile/manage/photos/{id}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ResponseEntity<Resource> photo(@PathVariable UUID id, Authentication auth) { return picture(story.photo(people.me(auth), id)); }

    /** The paper of a request that waits for this person, when it is a picture. Its own folder decides who opens it. */
    @GetMapping("/api/mobile/manage/papers/{step}")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ResponseEntity<Resource> paper(@PathVariable UUID step, Authentication auth) {
        DecisionQuery.Decision d = list.now(auth, step);
        if (d == null || d.paper() == null || !d.paper().image()) throw new ResourceNotFoundException("MANAGE_PAPER", "Papier introuvable.");
        return picture(papers.download(auth, d.paper().documentId(), d.paper().revisionId()));
    }

    private static ResponseEntity<Resource> picture(DownloadFile f) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }
}
