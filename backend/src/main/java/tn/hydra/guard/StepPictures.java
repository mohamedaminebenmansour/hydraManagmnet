package tn.hydra.guard;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * T394 (docs/modules/place/grands-ouvrages.md GO6): the picture of a step on the phone, from the beginning of its name. A list of words, no model and no guess; the company may choose another one. An
 * article is named otherwise (« Fourniture et pose de conduite ») : it has its own rule, field/WorkPictures.
 */
public final class StepPictures {

    /** The phone and frontend/public/pictures have a file with each of these names. */
    public static final Set<String> KNOWN = Set.of("layPipe", "dig", "backfill", "concrete", "manhole", "valve", "pump", "test", "mason", "work");

    private static final List<Map.Entry<String, String>> WORDS = List.of(
            Map.entry("tranch|fouille|terrass|deblai|excav|forage", "dig"), Map.entry("remblai|compact|lit de", "backfill"), Map.entry("pose|conduite|tuyau|raccord", "layPipe"),
            Map.entry("essai|test|epreuve|desinfect", "test"), Map.entry("beton|coulage", "concrete"), Map.entry("ferraill|coffrage|macon|enduit|etancheite|finition", "mason"), Map.entry("pomp|equipement", "pump"),
            Map.entry("regard|chambre", "manhole"), Map.entry("vanne|robinet", "valve"));

    private StepPictures() { }

    public static String of(String label) {
        String name = Normalizer.normalize(label == null ? "" : label, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
        return WORDS.stream().filter(w -> name.matches("(" + w.getKey() + ").*")).map(Map.Entry::getValue).findFirst().orElse("work");
    }
}
