package tn.hydra.stock.catalogue;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.stock.catalogue.Family.Choice;
import tn.hydra.stock.catalogue.Family.Kind;
import tn.hydra.stock.catalogue.Family.Trait;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * « Articles → Réglages » (D259): the company changes its families and characteristics. Before anything is written HYDRA says what it touches; a change that would
 * make two articles identical is refused with both names. Nothing is deleted, only stopped. The codes already given do not move.
 */
@Service
public class CatalogueSettings {

    /** traits: all of them, in the order wanted; id null = new. A choice with key null is new. */
    public record Draft(String prefix, String name, String unit, boolean named, Integer order, boolean stopped, Integer version, List<Trait> traits, Boolean toCount, BigDecimal tolerance, Boolean fuel) {}

    public record Rename(String before, String after) {}

    public record Clash(String first, String second) {}

    /** examples and clashes: five at most. */
    public record Impact(int items, int renamed, List<Rename> examples, int nowToComplete, int clashCount, List<Clash> clashes) {}

    private record Item(UUID id, String code, String name, boolean active, Map<UUID, String> values, String brand, boolean toComplete, String key, String size) {}

    private static final int SHOWN = 5, MAX_TRAITS = 20, MAX_CHOICES = 60, MAX_FAMILIES = 200;

    private final JdbcTemplate jdbc;
    private final Families families;
    private final EventLogService audit;

    public CatalogueSettings(JdbcTemplate jdbc, Families families, EventLogService audit) {
        this.jdbc = jdbc;
        this.families = families;
        this.audit = audit;
    }

    @Transactional
    public UUID add(AppUser me, Draft d) {
        families.lock(me.getOrgId());
        List<Family> all = families.open(me.getOrgId());
        if (all.size() >= MAX_FAMILIES) throw new BadRequestException("FAMILY_LIMIT", MAX_FAMILIES + " familles au plus.");
        Family f = clean(d, null, all.stream().mapToInt(Family::order).max().orElse(0) + 10);
        requireOwnWords(all, f);
        UUID id = families.insert(me.getOrgId(), me.getId(), f);
        audit.log("ITEM_FAMILY_CREATED", "item_family", id, "{}");
        return id;
    }

    /** What the change would touch. Writes nothing. */
    @Transactional
    public Impact look(AppUser me, UUID id, Draft d) {
        Family old = family(me, id);
        return impact(items(me, id), clean(d, old, old.order()));
    }

    @Transactional
    public void save(AppUser me, UUID id, Draft d) {
        UUID org = me.getOrgId();
        families.lock(org);
        Family old = family(me, id);
        if (d == null || d.version() == null || d.version() != old.version()) throw new BusinessRuleException("FAMILY_CHANGED", "Quelqu'un a modifié cette famille entre-temps : rechargez la page.");
        Family f = clean(d, old, old.order());
        requireOwnWords(families.open(org), f);
        List<Item> items = items(me, id);
        Impact impact = impact(items, f);
        if (impact.clashCount() > 0) {
            Clash c = impact.clashes().getFirst();
            throw new BusinessRuleException("FAMILY_CLASH", "Rien n'est changé : « " + c.first() + " » et « " + c.second() + " » deviendraient le même article.");
        }
        try {
            jdbc.update("update item_family set prefix = ?, name = ?, unit = ?, named = ?, sort_order = ?, stopped_at = case when ? then coalesce(stopped_at, now()) end, to_count = ?, tolerance_pct = ?, fuel = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                    f.prefix(), f.name(), f.unit(), f.named(), f.order(), f.stopped(), f.toCount(), f.tolerance(), f.fuel(), me.getId(), id, org);
        } catch (DuplicateKeyException e) {
            throw taken();
        }
        int order = 10;
        for (Trait t : f.traits()) {
            if (t.id() == null) {
                families.insert(org, me.getId(), id, t, order);
            } else {
                jdbc.update("""
                        update item_trait set label = ?, kind = ?, before_text = ?, after_text = ?, choices = ?::jsonb, required = ?, identity = ?, main_size = ?, in_name = ?, sort_order = ?,
                               stopped_at = case when ? then coalesce(stopped_at, now()) end, updated_by = ?, updated_at = now() where id = ? and family_id = ? and org_id = ?
                        """, t.label(), t.kind().name(), t.before(), t.after(), families.choices(t), t.required(), t.identity(), t.mainSize(), t.inName(), order, t.stopped(), me.getId(), t.id(), id, org);
            }
            order += 10;
        }
        // Read again: a characteristic that is new now has its id, and the fingerprint of an article is made of ids.
        Family now = family(me, id);
        List<Object[]> rows = new ArrayList<>();
        for (Item i : items) {
            String name = ItemIdentity.name(now, i.values(), i.brand()), key = ItemIdentity.key(now, i.values(), i.brand()), size = ItemIdentity.mainSize(now, i.values());
            boolean toComplete = !ItemIdentity.missing(now, i.values()).isEmpty();
            if (name.equals(i.name()) && key.equals(i.key()) && toComplete == i.toComplete() && java.util.Objects.equals(size, i.size())) continue;
            rows.add(new Object[] {name, key, size, toComplete, i.id(), org});
        }
        jdbc.batchUpdate("update stock_item set name = ?, identity_key = ?, main_size = ?, to_complete = ?, version = version + 1, updated_at = now() where id = ? and org_id = ?", rows);
        audit.log("ITEM_FAMILY_CHANGED", "item_family", id, "{\"items\":" + rows.size() + "}");
    }

    private Impact impact(List<Item> items, Family f) {
        List<Rename> renamed = new ArrayList<>();
        List<Clash> clashes = new ArrayList<>();
        Map<String, Item> seen = new HashMap<>();
        int toComplete = 0;
        for (Item i : items) {
            String name = ItemIdentity.name(f, i.values(), i.brand());
            if (!name.equals(i.name())) renamed.add(new Rename(i.name(), name));
            if (!i.toComplete() && !ItemIdentity.missing(f, i.values()).isEmpty()) toComplete++;
            if (!i.active()) continue;
            Item first = seen.putIfAbsent(ItemIdentity.key(f, i.values(), i.brand()), i);
            if (first != null) clashes.add(new Clash(first.code() + " " + first.name(), i.code() + " " + i.name()));
        }
        return new Impact(items.size(), renamed.size(), renamed.stream().limit(SHOWN).toList(), toComplete, clashes.size(), clashes.stream().limit(SHOWN).toList());
    }

    /** The family as it would be, checked. old null: a new one. */
    private static Family clean(Draft d, Family old, int order) {
        if (d == null) throw new BadRequestException("FAMILY_EMPTY", "Rien à enregistrer.");
        String prefix = text(d.prefix(), 5, "Début du code").toUpperCase(Locale.ROOT), name = text(d.name(), 60, "Nom de la famille"), unit = text(d.unit(), 20, "Unité");
        if (!prefix.matches("[A-Z]{2,5}")) throw new BadRequestException("FAMILY_PREFIX", "Début du code : de 2 à 5 lettres sans accent, par exemple RVA.");
        if (name.length() < 2) throw new BadRequestException("FAMILY_NAME", "Écrivez le nom de la famille.");
        List<Trait> given = d.traits() == null ? List.of() : d.traits(), out = new ArrayList<>();
        if (given.size() > MAX_TRAITS) throw new BadRequestException("TRAIT_LIMIT", MAX_TRAITS + " caractéristiques au plus.");
        Map<UUID, Trait> before = new HashMap<>();
        if (old != null) old.traits().forEach(t -> before.put(t.id(), t));
        Set<String> labels = new HashSet<>();
        for (Trait t : given) {
            Trait was = t.id() == null ? null : before.remove(t.id());
            if (t.id() != null && was == null) throw new BadRequestException("TRAIT_UNKNOWN", "Une caractéristique n'est pas de cette famille : rechargez la page.");
            Trait c = clean(t, was);
            if (!c.stopped() && !labels.add(c.label().toLowerCase(Locale.ROOT))) throw new BadRequestException("TRAIT_TWICE", "« " + c.label() + " » est écrit deux fois.");
            out.add(c);
        }
        if (!before.isEmpty()) throw new BadRequestException("TRAIT_LEFT_OUT", "« " + before.values().iterator().next().label() + " » manque : une caractéristique se retire, elle ne s'efface pas.");
        if (out.stream().noneMatch(t -> t.identity() && !t.stopped())) throw new BadRequestException("FAMILY_NO_IDENTITY", "Gardez au moins une caractéristique qui fait un autre article.");
        if (out.stream().filter(t -> t.mainSize() && !t.stopped()).count() > 1) throw new BadRequestException("FAMILY_SIZES", "Une seule caractéristique peut être écrite dans le code.");
        if (d.tolerance() != null && (d.tolerance().signum() < 0 || d.tolerance().compareTo(new BigDecimal("100")) > 0 || d.tolerance().stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("FAMILY_TOLERANCE", "Chutes acceptées : un nombre de 0 à 100, avec deux décimales au plus. Laissez vide pour le chiffre de l'entreprise.");
        }
        return new Family(old == null ? null : old.id(), prefix, name, unit, d.named(), d.order() == null ? order : d.order(), d.stopped(), old == null ? 0 : old.version(), out, d.toCount() == null ? old != null && old.toCount() : d.toCount(), d.tolerance(),
                d.fuel() == null ? old != null && old.fuel() : d.fuel());
    }

    private static Trait clean(Trait t, Trait was) {
        String label = text(t.label(), 60, "Caractéristique");
        Kind kind = t.kind();
        if (kind == null) throw new BadRequestException("TRAIT_KIND", label + " : dites si c'est un nombre, une liste ou un texte.");
        if (was != null && kind != was.kind()) throw new BadRequestException("TRAIT_KIND", label + " : pour changer sa forme, retirez-la et ajoutez-en une nouvelle.");
        if (t.mainSize() && kind != Kind.NUMBER) throw new BadRequestException("TRAIT_SIZE", label + " : seul un nombre peut être écrit dans le code.");
        List<Choice> choices = new ArrayList<>();
        if (kind == Kind.CHOICE) {
            Map<String, Choice> old = new HashMap<>();
            if (was != null) was.choices().forEach(c -> old.put(c.key(), c));
            int next = old.keySet().stream().mapToInt(k -> Integer.parseInt(k.substring(1))).max().orElse(0) + 1;
            Set<String> words = new HashSet<>();
            for (Choice c : t.choices() == null ? List.<Choice>of() : t.choices()) {
                String word = text(c.label(), 60, label);
                if (c.key() != null && old.remove(c.key()) == null) throw new BadRequestException("CHOICE_UNKNOWN", label + " : un choix est inconnu, rechargez la page.");
                if (!words.add(word.toLowerCase(Locale.ROOT))) throw new BadRequestException("CHOICE_TWICE", label + " : « " + word + " » est écrit deux fois.");
                choices.add(new Choice(c.key() == null ? "c" + next++ : c.key(), word, c.stopped()));
            }
            if (!old.isEmpty()) throw new BadRequestException("CHOICE_LEFT_OUT", label + " : « " + old.values().iterator().next().label() + " » manque. Un choix se retire, il ne s'efface pas.");
            if (choices.stream().allMatch(Choice::stopped)) throw new BadRequestException("CHOICE_NONE", label + " : écrivez au moins un choix.");
            if (choices.size() > MAX_CHOICES) throw new BadRequestException("CHOICE_LIMIT", label + " : " + MAX_CHOICES + " choix au plus.");
        }
        return new Trait(t.id(), label, kind, side(t.before(), label).trim(), side(t.after(), label).stripTrailing(), choices, t.required(), t.identity(), t.mainSize(), t.inName(), t.stopped());
    }

    private static String side(String s, String label) {
        if (s == null) return "";
        if (s.length() > 20) throw new BadRequestException("TRAIT_WORDS", label + " : 20 caractères au plus avant et après la valeur.");
        return s;
    }

    private static String text(String s, int max, String what) {
        String t = s == null ? "" : s.trim().replaceAll("\\s+", " ");
        if (t.isEmpty()) throw new BadRequestException("SETTING_EMPTY", what + " : ce champ est vide.");
        if (t.length() > max) throw new BadRequestException("SETTING_LONG", what + " : " + max + " caractères au plus.");
        return t;
    }

    private static void requireOwnWords(List<Family> all, Family f) {
        if (all.stream().anyMatch(o -> !o.id().equals(f.id()) && (o.prefix().equals(f.prefix()) || o.name().equalsIgnoreCase(f.name())))) throw taken();
    }

    private static BusinessRuleException taken() { return new BusinessRuleException("FAMILY_TAKEN", "Une autre famille a déjà ce nom ou ce début de code."); }

    private Family family(AppUser me, UUID id) {
        return families.open(me.getOrgId()).stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("FAMILY_NOT_FOUND", "Famille introuvable."));
    }

    private List<Item> items(AppUser me, UUID family) {
        return jdbc.query("select id, code, name, active, traits, brand, to_complete, identity_key, main_size from stock_item where org_id = ? and family_id = ? order by name, id",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), families.values(rs.getString(5)), rs.getString(6), rs.getBoolean(7), rs.getString(8),
                        rs.getString(9)), me.getOrgId(), family);
    }
}
