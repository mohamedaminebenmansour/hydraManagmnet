package tn.hydra.stock.catalogue;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.WordMatch;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.stock.catalogue.Family.Kind;
import tn.hydra.stock.catalogue.Family.Trait;
import tn.hydra.user.AppUser;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Writes the articles (docs/modules/stock/catalogue.md CA1 to CA5, CA12). The caller has checked the right. */
@Service
public class ItemService {

    /** traits: characteristic → value (the key of a choice). unit: empty = the one of the family. version: null for a new article. */
    public record Draft(UUID familyId, Map<UUID, String> traits, String unit, String brand, UUID brandReasonId, Integer version) {}

    public record Other(UUID id, String code, String name) {}

    /** same: the article that already is this one. near: perhaps the same, said with less. */
    public record Preview(String name, List<String> missing, Other same, List<Other> near) {}

    private record Built(Family family, Map<UUID, String> values, String name, String key, String size, boolean toComplete, String brand, UUID brandReason) {}

    private record Now(UUID familyId, String code, String name, String unit, boolean active, Map<UUID, String> values, String size, String key, UUID brandReason, int version) {}

    private static final double CLOSE = 0.6;

    private final JdbcTemplate jdbc;
    private final Families families;
    private final ItemCodes codes;
    private final CompanyLists lists;
    private final ItemQuery query;
    private final EventLogService audit;

    public ItemService(JdbcTemplate jdbc, Families families, ItemCodes codes, CompanyLists lists, ItemQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.families = families;
        this.codes = codes;
        this.lists = lists;
        this.query = query;
        this.audit = audit;
    }

    /** What the article would be. Writes nothing; an unfinished form is no mistake. */
    @Transactional
    public Preview preview(AppUser me, UUID id, Draft d) {
        Built b = build(me, d, id == null ? null : now(me, id), false);
        Other same = same(me, b.key(), id);
        return new Preview(b.name(), ItemIdentity.missing(b.family(), b.values()), same, same == null ? near(me, b, id) : List.of());
    }

    @Transactional
    public UUID create(AppUser me, Draft d) {
        families.lock(me.getOrgId());
        Built b = build(me, d, null, true);
        requireAlone(me, b.key(), null);
        String unit = unit(d.unit(), b.family());
        UUID id = jdbc.queryForObject("""
                insert into stock_item (org_id, code, name, uom, family_id, traits, identity_key, main_size, to_complete, brand, brand_reason_id, created_by)
                values (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), codes.next(me.getOrgId(), b.family(), b.size()), b.name(), unit, b.family().id(), families.text(b.values()), b.key(), b.size(), b.toComplete(),
                b.brand(), b.brandReason(), me.getId());
        audit.log("STOCK_ITEM_CREATED", "stock_item", id, "{}");
        return id;
    }

    /** Also gives a family to an article of before: its old name still finds it. The code follows the family and the size only when HYDRA had given it. */
    @Transactional
    public void correct(AppUser me, UUID id, Draft d) {
        families.lock(me.getOrgId());
        Now old = now(me, id);
        if (d == null || d.version() == null || d.version() != old.version()) throw new BusinessRuleException("ITEM_CHANGED", "Quelqu'un a modifié cet article entre-temps : rechargez la page.");
        Built b = build(me, d, old, true);
        if (old.active()) requireAlone(me, b.key(), id);
        String unit = d.unit() == null || d.unit().isBlank() ? old.unit() : unit(d.unit(), b.family());
        if (!WordMatch.plain(unit).equals(WordMatch.plain(old.unit())) && query.one(me.getOrgId(), id, false).used()) {
            throw new BusinessRuleException("ITEM_UNIT_USED", "Cet article a déjà des quantités en « " + old.unit() + " » : changer l'unité les rendrait fausses. Créez plutôt un autre article.");
        }
        String code = old.code();
        String before = old.familyId() == null ? null : ItemIdentity.stem(family(me, old.familyId()), old.size()), after = ItemIdentity.stem(b.family(), b.size());
        if (code == null || code.isBlank() || before != null && !before.equals(after) && code.matches(Pattern.quote(before) + "-\\d+")) {
            code = codes.next(me.getOrgId(), b.family(), b.size());
            codes.retire(me, id, old.code());
        }
        jdbc.update("""
                update stock_item set code = ?, name = ?, uom = ?, family_id = ?, traits = ?::jsonb, identity_key = ?, main_size = ?, to_complete = ?, brand = ?, brand_reason_id = ?,
                       version = version + 1, updated_at = now() where id = ? and org_id = ?
                """, code, b.name(), unit, b.family().id(), families.text(b.values()), b.key(), b.size(), b.toComplete(), b.brand(), b.brandReason(), id, me.getOrgId());
        if (old.familyId() == null && !WordMatch.letters(old.name()).equals(WordMatch.letters(b.name()))) {
            jdbc.update("insert into item_alias (org_id, item_id, alias, created_by) values (?, ?, ?, ?) on conflict do nothing", me.getOrgId(), id, old.name(), me.getId());
        }
        audit.log("STOCK_ITEM_UPDATED", "stock_item", id, "{}");
    }

    /** A code corrected by hand. */
    @Transactional
    public void code(AppUser me, UUID id, String code) {
        families.lock(me.getOrgId());
        Now old = now(me, id);
        String c = code == null ? "" : code.trim();
        if (!c.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} ./_-]{1,39}")) throw new BadRequestException("ITEM_CODE", "Code : de 2 à 40 lettres, chiffres ou tirets.");
        if (c.equals(old.code())) return;
        codes.requireFree(me.getOrgId(), c, id);
        codes.retire(me, id, old.code());
        jdbc.update("update stock_item set code = ?, version = version + 1, updated_at = now() where id = ? and org_id = ?", c, id, me.getOrgId());
        audit.log("ITEM_CODE_CHANGED", "stock_item", id, "{}");
    }

    /** Stopped: no longer offered, everything written with it stays. */
    @Transactional
    public void active(AppUser me, UUID id, boolean active) {
        families.lock(me.getOrgId());
        Now old = now(me, id);
        if (old.active() == active) return;
        if (active && old.key() != null) requireAlone(me, old.key(), id);
        jdbc.update("update stock_item set active = ?, version = version + 1, updated_at = now() where id = ? and org_id = ?", active, id, me.getOrgId());
        audit.log(active ? "ITEM_RESUMED" : "ITEM_STOPPED", "stock_item", id, "{}");
    }

    private Built build(AppUser me, Draft d, Now old, boolean strict) {
        if (d == null || d.familyId() == null) throw new BadRequestException("ITEM_FAMILY", "Choisissez la famille de l'article.");
        Family f = family(me, d.familyId());
        boolean sameFamily = old != null && f.id().equals(old.familyId());
        if (f.stopped() && !sameFamily) throw new BadRequestException("ITEM_FAMILY", "La famille « " + f.name() + " » n'est plus utilisée.");
        Map<UUID, String> values = new HashMap<>();
        // What a stopped characteristic said is kept: the company may start it again.
        if (sameFamily) f.traits().stream().filter(t -> t.stopped() && old.values().get(t.id()) != null).forEach(t -> values.put(t.id(), old.values().get(t.id())));
        Map<UUID, String> given = d.traits() == null ? Map.of() : d.traits();
        for (Trait t : f.active()) {
            String v = given.get(t.id());
            if (v != null && !v.isBlank()) values.put(t.id(), value(t, v, sameFamily ? old.values().get(t.id()) : null));
        }
        if (strict && f.active().stream().filter(Trait::identity).allMatch(t -> values.get(t.id()) == null)) {
            throw new BadRequestException("ITEM_EMPTY", "Remplissez au moins une caractéristique : sinon rien ne distingue cet article.");
        }
        String brand = d.brand() == null || d.brand().isBlank() ? null : d.brand().trim().replaceAll("\\s+", " ");
        UUID reason = brand == null ? null : d.brandReasonId();
        if (brand != null) {
            if (brand.length() > 60) throw new BadRequestException("ITEM_BRAND", "Marque : 60 caractères au plus.");
            boolean known = reason != null && lists.read(me.getOrgId(), CompanyLists.Kind.BRAND_REASON).stream().anyMatch(r -> reason.equals(r.id()) && (!r.stopped() || old != null && reason.equals(old.brandReason())));
            if (strict && !known) throw new BadRequestException("ITEM_BRAND_REASON", "Dites pourquoi la marque est imposée ; sinon, ne l'écrivez pas.");
        }
        return new Built(f, values, ItemIdentity.name(f, values, brand), ItemIdentity.key(f, values, brand), ItemIdentity.mainSize(f, values), !ItemIdentity.missing(f, values).isEmpty(), brand, reason);
    }

    private static String value(Trait t, String v, String before) {
        if (t.kind() == Kind.CHOICE) {
            if (t.choices().stream().noneMatch(c -> c.key().equals(v) && (!c.stopped() || v.equals(before)))) throw new BadRequestException("ITEM_CHOICE", t.label() + " : choisissez dans la liste.");
            return v;
        }
        if (t.kind() == Kind.NUMBER) {
            String n = ItemIdentity.number(v);
            if (n == null) throw new BadRequestException("ITEM_NUMBER", t.label() + " : écrivez un nombre plus grand que zéro, avec 3 décimales au plus.");
            return n;
        }
        String text = v.trim().replaceAll("\\s+", " ");
        if (text.length() > 120) throw new BadRequestException("ITEM_TEXT", t.label() + " : 120 caractères au plus.");
        return text;
    }

    private static String unit(String unit, Family f) {
        String u = unit == null || unit.isBlank() ? f.unit() : unit.trim();
        if (u.length() > 20) throw new BadRequestException("ITEM_UNIT", "Unité : 20 caractères au plus.");
        return u;
    }

    private Family family(AppUser me, UUID id) {
        return families.open(me.getOrgId()).stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() -> new BadRequestException("ITEM_FAMILY", "Famille inconnue : rechargez la page."));
    }

    private Now now(AppUser me, UUID id) {
        return jdbc.query("select family_id, code, name, uom, active, traits, main_size, identity_key, brand_reason_id, version from stock_item where id = ? and org_id = ?",
                (rs, n) -> new Now(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5), families.values(rs.getString(6)), rs.getString(7), rs.getString(8),
                        rs.getObject(9, UUID.class), rs.getInt(10)), id, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ITEM_NOT_FOUND", "Article introuvable."));
    }

    private Other same(AppUser me, String key, UUID except) {
        return jdbc.query("select id, code, name from stock_item where org_id = ? and identity_key = ? and active and id is distinct from ?",
                (rs, n) -> new Other(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), key, except).stream().findFirst().orElse(null);
    }

    private void requireAlone(AppUser me, String key, UUID except) {
        Other o = same(me, key, except);
        if (o != null) throw new BusinessRuleException("ITEM_EXISTS", "Cet article existe déjà : « " + o.name() + " », code " + o.code() + ".");
    }

    private List<Other> near(AppUser me, Built b, UUID except) {
        return jdbc.query("select id, code, name, family_id, traits from stock_item where org_id = ? and active and id is distinct from ? and (family_id = ? or family_id is null) order by name", (rs, n) -> {
            Other o = new Other(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3));
            boolean near = rs.getObject(4) != null ? ItemIdentity.near(b.family(), b.values(), families.values(rs.getString(5)))
                    : WordMatch.figures(o.name()).equals(WordMatch.figures(b.name())) && WordMatch.closeness(o.name(), b.name()) >= CLOSE;
            return near ? o : null;
        }, me.getOrgId(), except, b.family().id()).stream().filter(java.util.Objects::nonNull).limit(3).toList();
    }
}
