package tn.hydra.guard;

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
import tn.hydra.common.numbering.NumberFormats;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * docs/modules/platform/controles.md §5, the tab « Contrôles » of « Entreprise ». HTTP only.
 *   GET  /api/controls              the checks, the lists, the number format
 *   PUT  /api/controls/{code}       what the company does with one check
 *   POST /api/controls/lists/{list} add an item · PUT …/{id} change or stop it
 *   POST /api/controls/lists/{list}/{id}/up  one place higher
 *   PUT  /api/controls/order-number the look of the BC number
 *   GET  /api/controls/sets     three ready sets, and what each would have done in 30 days (T433)
 *   POST /api/controls/sets/{set} write one
 *   GET  /api/controls/passes       who went on, and why
 */
@RestController
@RequestMapping("/api/controls")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class ControlController {

    private final ControlRules rules;
    private final CompanyLists lists;
    private final NumberFormats formats;
    private final ControlSets sets;

    public ControlController(ControlRules rules, CompanyLists lists, NumberFormats formats, ControlSets sets) {
        this.sets = sets;
        this.rules = rules;
        this.lists = lists;
        this.formats = formats;
    }

    public record Page(List<ControlRules.Setting> controls, List<CompanyLists.Item> tests, List<CompanyLists.Item> clauses, NumberFormats.Look orderNumber, List<CompanyLists.Item> lossCauses, List<CompanyLists.Item> extraCauses, List<CompanyLists.Item> brandReasons, List<CompanyLists.Item> weekCauses, List<CompanyLists.Item> lineSteps,
                       List<CompanyLists.Item> jumpReasons, List<CompanyLists.Item> problemKinds, List<CompanyLists.Item> specialKinds,
                       List<CompanyLists.Item> tankSteps, List<CompanyLists.Item> stationSteps, List<CompanyLists.Item> otherSteps) {}

    public record RuleBody(Control.Mode mode, BigDecimal fromAmount, BigDecimal limit) {}

    public record ItemBody(String label, String words, Boolean stopped, CompanyLists.Nature nature, String picture) {}

    public record PatternBody(String pattern) {}

    public record Passes(List<ControlRules.Pass> items, int total, int page, int size) {}

    @GetMapping
    public Page page(Authentication auth) {
        AppUser me = rules.me(auth);
        return new Page(rules.settings(me), lists.open(me.getOrgId(), CompanyLists.Kind.TEST), lists.open(me.getOrgId(), CompanyLists.Kind.CLAUSE), formats.look(me.getOrgId()),
                lists.open(me.getOrgId(), CompanyLists.Kind.LOSS_CAUSE), lists.open(me.getOrgId(), CompanyLists.Kind.EXTRA_CAUSE), lists.open(me.getOrgId(), CompanyLists.Kind.BRAND_REASON), lists.open(me.getOrgId(), CompanyLists.Kind.WEEK_CAUSE), lists.open(me.getOrgId(), CompanyLists.Kind.LINE_STEP),
                lists.open(me.getOrgId(), CompanyLists.Kind.JUMP_REASON), lists.open(me.getOrgId(), CompanyLists.Kind.PROBLEM_KIND), lists.open(me.getOrgId(), CompanyLists.Kind.SPECIAL_KIND),
                lists.open(me.getOrgId(), CompanyLists.Kind.TANK_STEP), lists.open(me.getOrgId(), CompanyLists.Kind.STATION_STEP), lists.open(me.getOrgId(), CompanyLists.Kind.OTHER_STEP));
    }

    @PutMapping("/{code}")
    public ResponseEntity<Void> change(@PathVariable Control code, @RequestBody RuleBody body, Authentication auth) {
        rules.change(rules.me(auth), code, body.mode(), body.fromAmount(), body.limit());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/lists/{list}")
    public ResponseEntity<Void> add(@PathVariable CompanyLists.Kind list, @RequestBody ItemBody body, Authentication auth) {
        lists.save(rules.me(auth), list, null, body.label(), body.words(), false, body.nature(), body.picture());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/lists/{list}/{id}/up")
    public ResponseEntity<Void> raise(@PathVariable CompanyLists.Kind list, @PathVariable UUID id, Authentication auth) {
        lists.raise(rules.me(auth), list, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/lists/{list}/{id}")
    public ResponseEntity<Void> change(@PathVariable CompanyLists.Kind list, @PathVariable UUID id, @RequestBody ItemBody body, Authentication auth) {
        lists.save(rules.me(auth), list, id, body.label(), body.words(), Boolean.TRUE.equals(body.stopped()), body.nature(), body.picture());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/order-number")
    public NumberFormats.Look number(@RequestBody PatternBody body, Authentication auth) {
        AppUser me = rules.me(auth);
        formats.change(me.getOrgId(), me.getId(), body.pattern());
        return formats.look(me.getOrgId());
    }

    @GetMapping("/sets")
    public List<ControlSets.Look> sets(Authentication auth) { return sets.looks(rules.me(auth)); }

    @PostMapping("/sets/{set}")
    public ResponseEntity<Void> choose(@PathVariable ControlSet set, Authentication auth) {
        sets.choose(rules.me(auth), set);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/passes")
    public Passes passes(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, Authentication auth) {
        AppUser me = rules.me(auth);
        int p = Math.max(0, page), s = Math.clamp(size, 1, 200);
        return new Passes(rules.passes(me, p, s), rules.passCount(me), p, s);
    }
}
