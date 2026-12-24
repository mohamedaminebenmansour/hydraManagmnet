package tn.hydra.stock.catalogue;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/** T136 « Articles » (docs/modules/stock/catalogue.md). HTTP only; every writing answers with the article as it is now. */
@RestController
@RequestMapping("/api/items")
public class ItemController {

    private static final String READ = "hasAnyAuthority('PERM_STOCK_VIEW', 'PERM_PURCHASE_READ', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE', 'PERM_ITEM_WRITE')";
    private static final String WRITE = "hasAuthority('PERM_ITEM_WRITE')";

    /** What the form and the filters need. */
    public record Form(List<Family> families, List<CompanyLists.Item> brandReasons, List<String> sizes) {}

    public record Code(String code) {}

    public record Active(boolean active) {}

    private final ItemQuery query;
    private final ItemService service;
    private final Families families;
    private final CompanyLists lists;
    private final AppUserRepository users;

    public ItemController(ItemQuery query, ItemService service, Families families, CompanyLists lists, AppUserRepository users) {
        this.query = query;
        this.service = service;
        this.families = families;
        this.lists = lists;
        this.users = users;
    }

    @GetMapping
    @PreAuthorize(READ)
    public ItemQuery.Page list(@RequestParam(required = false) List<UUID> familyId, @RequestParam(required = false) List<String> mainSize, @RequestParam(required = false) List<String> state,
                               @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(me(auth).getOrgId(), new ItemQuery.Filter(familyId, mainSize, state, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) List<UUID> familyId, @RequestParam(required = false) List<String> mainSize, @RequestParam(required = false) List<String> state,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("articles.xlsx").build().toString())
                .body(query.export(me(auth).getOrgId(), new ItemQuery.Filter(familyId, mainSize, state, q)));
    }

    @GetMapping("/form")
    @PreAuthorize(READ)
    public Form form(Authentication auth) {
        UUID org = me(auth).getOrgId();
        return new Form(families.open(org), lists.open(org, CompanyLists.Kind.BRAND_REASON), query.sizes(org));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ItemQuery.Sheet one(@PathVariable UUID id, Authentication auth) {
        boolean purchases = auth.getAuthorities().stream().anyMatch(a -> "PERM_PURCHASE_READ".equals(a.getAuthority()) || "PERM_ITEM_WRITE".equals(a.getAuthority()));
        return query.one(me(auth).getOrgId(), id, purchases);
    }

    /** What the article would be called, and whether it exists already. Writes nothing. id: the article being corrected. */
    @PostMapping("/preview")
    @PreAuthorize(WRITE)
    public ItemService.Preview preview(@RequestParam(required = false) UUID id, @RequestBody ItemService.Draft body, Authentication auth) { return service.preview(me(auth), id, body); }

    @PostMapping
    @PreAuthorize(WRITE)
    public ItemQuery.Sheet create(@RequestBody ItemService.Draft body, Authentication auth) { return one(service.create(me(auth), body), auth); }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public ItemQuery.Sheet correct(@PathVariable UUID id, @RequestBody ItemService.Draft body, Authentication auth) {
        service.correct(me(auth), id, body);
        return one(id, auth);
    }

    @PutMapping("/{id}/code")
    @PreAuthorize(WRITE)
    public ItemQuery.Sheet code(@PathVariable UUID id, @RequestBody Code body, Authentication auth) {
        service.code(me(auth), id, body.code());
        return one(id, auth);
    }

    @PutMapping("/{id}/active")
    @PreAuthorize(WRITE)
    public ItemQuery.Sheet active(@PathVariable UUID id, @RequestBody Active body, Authentication auth) {
        service.active(me(auth), id, body.active());
        return one(id, auth);
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }
}
