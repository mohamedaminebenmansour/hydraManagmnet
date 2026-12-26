package tn.hydra.stock.catalogue;

import org.junit.jupiter.api.Test;
import tn.hydra.stock.catalogue.Family.Trait;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The rules CA1 to CA5 and CA12 of docs/modules/stock/catalogue.md, on the families of the first day. No database. */
class ItemIdentityTest {

    private static final List<Family> FAMILIES = FirstFamilies.all().stream().map(ItemIdentityTest::withIds).toList();

    @Test
    void theFamiliesOfTheFirstDay_areSound() {
        assertThat(FAMILIES).hasSize(26).extracting(Family::prefix).doesNotHaveDuplicates();
        Set<String> names = new HashSet<>();
        for (Family f : FAMILIES) {
            assertThat(names.add(f.name().toLowerCase())).as(f.name()).isTrue();
            assertThat(f.traits()).as(f.name()).anyMatch(Trait::identity).anyMatch(Trait::required);
            assertThat(f.traits().stream().filter(Trait::mainSize).count()).as(f.name()).isLessThanOrEqualTo(1);
            assertThat(f.traits()).as(f.name()).allMatch(t -> !t.mainSize() || t.kind() == Family.Kind.NUMBER).extracting(Trait::label).doesNotHaveDuplicates();
        }
    }

    @Test
    void ourName_isAlwaysWrittenInTheSameOrder() {
        assertThat(name("RVA", null, "Corps", "court (F4)", "PN", "16", "DN", "100")).isEqualTo("Robinet-vanne DN 100 PN 16 court (F4)");
        assertThat(name("COU", null, "Mode d'assemblage", "électro-soudable", "Mesure", "DE", "Diamètre", "110", "Angle", "22.5", "PN", "16", "Matière", "PEHD"))
                .isEqualTo("Coude électro-soudable DE 110 22,5° PN 16 PEHD");
        assertThat(name("TEE", null, "Mode d'assemblage", "à brides", "Mesure", "DN", "Diamètre", "100", "Dérivation", "80", "PN", "16")).isEqualTo("Té à brides DN 100 / 80 PN 16");
        assertThat(name("BOU", null, "Pièce", "boulon", "Diamètre", "16", "Longueur", "80", "Classe", "8.8")).isEqualTo("Boulon M16 L80 mm cl. 8.8");
        assertThat(name("DIV", null, "Désignation", "ruban d'avertissement")).isEqualTo("Ruban d'avertissement");
        assertThat(name("LIM", null, "DN", "80", "PN", "16", "Débit réglé", "10")).isEqualTo("Limiteur de débit DN 80 PN 16 10 m³/h");
    }

    @Test
    void anotherIdentity_isAnotherArticle_whatIsOnlySaid_isNot() {
        String valve = key("RVA", null, "DN", "100", "PN", "16", "Corps", "court (F4)");
        assertThat(key("RVA", null, "Corps", "court (F4)", "PN", "16", "DN", "100", "Sens de fermeture", "horaire")).isEqualTo(valve);
        assertThat(key("RVA", null, "DN", "100", "PN", "10", "Corps", "court (F4)")).isNotEqualTo(valve);
        assertThat(key("RVA", null, "DN", "100", "Corps", "court (F4)")).as("a missing PN is not PN 16").isNotEqualTo(valve);
        assertThat(key("RVA", "Marque X", "DN", "100", "PN", "16", "Corps", "court (F4)")).as("an imposed brand").isNotEqualTo(valve)
                .isEqualTo(key("RVA", "marque  x", "DN", "100", "PN", "16", "Corps", "court (F4)"));
        // DN is not DE; électro-soudable is not bout à bout; the setting of a limiter counts.
        assertThat(key("COU", null, "Mesure", "DN", "Diamètre", "110")).isNotEqualTo(key("COU", null, "Mesure", "DE", "Diamètre", "110"));
        assertThat(key("COU", null, "Mode d'assemblage", "électro-soudable")).isNotEqualTo(key("COU", null, "Mode d'assemblage", "bout à bout"));
        assertThat(key("LIM", null, "DN", "80", "Débit réglé", "10")).isNotEqualTo(key("LIM", null, "DN", "80", "Débit réglé", "20"));
        assertThat(key("DIV", null, "Désignation", "Ruban  BLEU")).isEqualTo(key("DIV", null, "Désignation", "ruban bleu"));
    }

    @Test
    void whatIsMissing_isSaid_andPerhapsTheSame_isShown() {
        Family f = family("RVA");
        assertThat(ItemIdentity.missing(f, values(f, "DN", "100", "Corps", "court (F4)"))).containsExactly("PN");
        assertThat(ItemIdentity.near(f, values(f, "DN", "100"), values(f, "DN", "100", "PN", "16"))).isTrue();
        assertThat(ItemIdentity.near(f, values(f, "DN", "100", "PN", "10"), values(f, "DN", "100", "PN", "16"))).isFalse();
        assertThat(ItemIdentity.near(f, values(f, "PN", "10"), values(f, "DN", "100"))).as("nothing in common").isFalse();
    }

    @Test
    void theStartOfTheCode_isTheFamilyAndItsMainSize() {
        Family valve = family("RVA"), cement = family("CIM");
        assertThat(ItemIdentity.stem(valve, ItemIdentity.mainSize(valve, values(valve, "DN", "100", "PN", "16")))).isEqualTo("RVA-100");
        assertThat(ItemIdentity.stem(cement, ItemIdentity.mainSize(cement, values(cement, "Type", "CEM I")))).isEqualTo("CIM");
    }

    @Test
    void aNumber_hasOneWriting() {
        assertThat(ItemIdentity.number(" 100,0 ")).isEqualTo("100");
        assertThat(ItemIdentity.number("1 200")).isEqualTo("1200");
        assertThat(ItemIdentity.number("11,25")).isEqualTo("11.25");
        for (String s : List.of("0", "-5", "abc", "", "1.2345", "99999999")) assertThat(ItemIdentity.number(s)).as(s).isNull();
    }

    private static String name(String prefix, String brand, String... said) { return ItemIdentity.name(family(prefix), values(family(prefix), said), brand); }

    private static String key(String prefix, String brand, String... said) { return ItemIdentity.key(family(prefix), values(family(prefix), said), brand); }

    private static Family family(String prefix) { return FAMILIES.stream().filter(f -> f.prefix().equals(prefix)).findFirst().orElseThrow(); }

    private static Map<UUID, String> values(Family f, String... said) {
        Map<UUID, String> out = new HashMap<>();
        for (int i = 0; i < said.length; i += 2) {
            String label = said[i], v = said[i + 1];
            Trait t = f.traits().stream().filter(x -> x.label().equals(label)).findFirst().orElseThrow(() -> new AssertionError(label));
            out.put(t.id(), t.kind() == Family.Kind.CHOICE ? t.choices().stream().filter(c -> c.label().equals(v)).findFirst().orElseThrow(() -> new AssertionError(v)).key() : v);
        }
        return out;
    }

    private static Family withIds(Family f) {
        return new Family(UUID.randomUUID(), f.prefix(), f.name(), f.unit(), f.named(), f.order(), f.stopped(), 0, f.traits().stream().map(t -> new Trait(UUID.randomUUID(), t.label(), t.kind(),
                t.before(), t.after(), t.choices(), t.required(), t.identity(), t.mainSize(), t.inName(), t.stopped())).toList(), f.toCount(), f.tolerance(), f.fuel());
    }
}
