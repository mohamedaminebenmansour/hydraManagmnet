package tn.hydra.field;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * T140 (docs/modules/field/images-telephone.md, IM1 to IM4): which picture shows a trade or an article on the phone. A list of words, no model and no
 * guess: the first word of the name that is in the list decides. The same name always gives the same picture, and the company can choose another one.
 */
public final class WorkPictures {

    /** The files of the phone and of frontend/public/img/pictures have these names. */
    public static final Set<String> TRADES = Set.of("mason", "pipeman", "digger", "driver", "concrete", "labour");
    public static final Set<String> WORKS = Set.of("layPipe", "dig", "backfill", "concrete", "manhole", "valve", "pump", "test", "work");

    /** ar, en: the name of the trade in the other languages of the phone, null when HYDRA does not know this trade. */
    public record Trade(String picture, String ar, String en) {}

    private static final String ANY_TRADE = "labour", ANY_WORK = "work";

    /** Beginnings of words, without accents; the longest one wins at the same place (« conducteur d engin » before « conducteur »). */
    private static final Map<String, List<String>> WORK_WORDS = Map.of(
            "layPipe", List.of("conduite", "tuyau", "canalisation", "collecteur", "pehd", "pvc", "fonte", "raccord", "branchement", "coude", "fourreau"),
            "dig", List.of("fouille", "terrassement", "tranchee", "deblai", "excavation", "decapage"),
            "backfill", List.of("remblai", "lit de", "sable", "compactage", "enrobage"),
            "concrete", List.of("beton", "coffrage", "ferraillage", "maconnerie", "dalle", "radier", "enduit", "massif", "butee"),
            "manhole", List.of("regard", "chambre", "tampon", "avaloir", "boite"),
            "valve", List.of("vanne", "ventouse", "vidange", "robinet", "compteur", "clapet", "bouche", "borne", "poteau d incendie"),
            "pump", List.of("pompe", "electropompe", "motopompe", "pompage", "epuisement"),
            "test", List.of("essai", "epreuve", "desinfection", "rincage"));

    private static final Map<String, List<String>> TRADE_WORDS = Map.of(
            "mason", List.of("macon", "carreleur", "enduiseur"),
            "pipeman", List.of("poseur", "plombier", "tuyauteur", "soudeur", "canalisateur", "fontainier"),
            "digger", List.of("conducteur d engin", "conducteur engin", "conducteur de pelle", "operateur d engin", "pelleteur", "grutier"),
            "driver", List.of("chauffeur", "conducteur", "camionneur"),
            "concrete", List.of("coffreur", "ferrailleur", "betonneur", "bancheur"));

    /** The whole name must be known: « maçon en pierre » is not translated as « maçon ». */
    private static final Map<String, Trade> NAMES = Map.ofEntries(
            name("macon", "بنّاء", "Mason"), name("carreleur", "مبلّط", "Tiler"),
            name("manoeuvre", "عامل يومي", "Labourer"), name("ouvrier", "عامل", "Worker"), name("aide", "مساعد", "Helper"),
            name("chef d equipe", "رئيس فريق", "Team leader"), name("chef de chantier", "رئيس حظيرة", "Site foreman"),
            name("coffreur", "نجّار خرسانة", "Formwork carpenter"), name("ferrailleur", "حدّاد تسليح", "Steel fixer"),
            name("soudeur", "لحّام", "Welder"), name("plombier", "سبّاك", "Plumber"),
            name("poseur", "مركّب أنابيب", "Pipe layer"), name("poseur de conduite", "مركّب أنابيب", "Pipe layer"), name("canalisateur", "مركّب أنابيب", "Pipe layer"),
            name("chauffeur", "سائق", "Driver"), name("conducteur d engin", "سائق آلة", "Machine operator"),
            name("electricien", "كهربائي", "Electrician"), name("mecanicien", "ميكانيكي", "Mechanic"),
            name("topographe", "مسّاح", "Surveyor"), name("gardien", "حارس", "Guard"), name("peintre", "دهّان", "Painter"));

    private WorkPictures() {}

    public static Trade trade(String name) {
        String text = plain(name);
        Trade known = NAMES.get(text);
        if (known == null) known = NAMES.get(text.replaceAll("s\\b", ""));       // « Maçons »
        return known != null ? known : new Trade(first(text, TRADE_WORDS, ANY_TRADE), null, null);
    }

    /** label: number and name of the article; lot: its series, read when the name says nothing (« En terrain rocheux » in the series « Fouilles »). */
    public static String work(String label, String lot) {
        String own = first(plain(label), WORK_WORDS, null);
        return own != null ? own : first(plain(lot), WORK_WORDS, ANY_WORK);
    }

    private static Map.Entry<String, Trade> name(String name, String ar, String en) {
        return Map.entry(name, new Trade(first(name, TRADE_WORDS, ANY_TRADE), ar, en));
    }

    private static String first(String text, Map<String, List<String>> words, String otherwise) {
        String found = otherwise, padded = " " + text;
        int at = Integer.MAX_VALUE, length = 0;
        for (Map.Entry<String, List<String>> e : words.entrySet()) {
            for (String word : e.getValue()) {
                int here = padded.indexOf(" " + word);
                if (here < 0 || here > at || here == at && word.length() <= length) continue;
                found = e.getKey();
                at = here;
                length = word.length();
            }
        }
        return found;
    }

    /** Lower case, without accents, every sign becomes one space. */
    private static String plain(String s) {
        if (s == null) return "";
        String low = s.toLowerCase(Locale.ROOT).replace("œ", "oe");
        return Normalizer.normalize(low, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").replaceAll("[^a-z0-9]+", " ").trim();
    }
}
