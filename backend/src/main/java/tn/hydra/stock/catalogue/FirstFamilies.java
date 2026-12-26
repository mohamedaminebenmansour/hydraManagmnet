package tn.hydra.stock.catalogue;

import tn.hydra.stock.catalogue.Family.Choice;
import tn.hydra.stock.catalogue.Family.Kind;
import tn.hydra.stock.catalogue.Family.Trait;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The families of the first day (catalogue.md §3), copied to the company the first time it opens its catalogue; afterwards only the company changes them.
 * One trait a line: label | before | after | kind (n, t, or the choices separated by « ; ») | r required, i makes another article, m main size, s said only (not in the name).
 */
final class FirstFamilies {

    /** MV9: costly, or easily stolen: their quantity is typed at each delivery. */
    private static final Set<String> TO_COUNT = Set.of("TPE", "TFO", "TPV", "RVA", "VPA", "CPT", "LIM", "ACI");

    /** T41 (GL8): what leaves a store in litres is compared with the sheets. */
    private static final String FUEL = "CAR";

    private FirstFamilies() {}

    private static final String JOINING = "Mode d'assemblage|||à brides;bout à bout;électro-soudable;à emboîtement;à coller;fileté;à souder|ri";
    private static final String MEASURE = "Mesure|||DN;DE|ri", SIZE = "Diamètre|||n|rim", DN = "DN|DN||n|rim", DE = "DE (diamètre extérieur)|DE||n|rim", PN = "PN|PN||n|ri", SDR = "SDR|SDR||n|i";
    private static final String FITTING = "Matière|||fonte;PEHD;PVC;acier;inox|i";

    static List<Family> all() {
        List<Family> f = new ArrayList<>();
        add(f, "TPE", "Tube PEHD", "mL", true, DE, PN, SDR, "Matière|||PE 100;PE 80|i", "Usage|||eau potable;irrigation;assainissement;gaz|i", "Conditionnement|||couronne;barre|s", "Longueur|L|m|n|s");
        add(f, "TFO", "Tuyau fonte ductile", "mL", true, DN, "Classe|||C25;C30;C40;K9|ri", "Joint|||automatique;verrouillé|i", "Revêtement intérieur|||mortier de ciment;polyuréthane|i", "Longueur|L|m|n|s");
        add(f, "TPV", "Tube PVC", "mL", true, "Usage|||pression;assainissement|ri", DE, "PN|PN||n|i", "SN|SN||n|i", "Longueur|L|m|n|s");
        add(f, "CLT", "Collet PEHD", "U", true, DE, PN, SDR, "Mode d'assemblage|||bout à bout;électro-soudable|i");
        add(f, "BRI", "Bride", "U", true, "Type|||plate à souder;à collerette;folle;pleine;filetée|ri", DN, "Pour tube DE|pour DE||n|i", PN, "Matière|||acier;acier galvanisé;fonte;inox|i", "Épaisseur|ép.| mm|n|s", "Revêtement||||s");
        add(f, "MAN", "Manchette à brides", "U", true, "Matière|||fonte;acier;inox|i", DN, "Longueur|L| mm|n|ri", PN, "Collerette d'ancrage|||avec ancrage;sans ancrage|i", "Revêtement||||s");
        add(f, "MCH", "Manchon", "U", true, "Mode d'assemblage|||électro-soudable;à compression;à coller;à joint;fileté|ri", DE, PN, SDR);
        add(f, "COU", "Coude", "U", true, JOINING, MEASURE, SIZE, "Angle||°|n|ri", PN, FITTING, "Rayon||||s");
        add(f, "TEE", "Té", "U", true, JOINING, MEASURE, SIZE, "Dérivation|/||n|ri", PN, FITTING);
        add(f, "RED", "Réduction", "U", true, JOINING, MEASURE, "Grand diamètre|||n|rim", "Petit diamètre|/||n|ri", PN, FITTING, "Forme|||concentrique;excentrique|s");
        add(f, "RVA", "Robinet-vanne", "U", true, DN, PN, "Corps|||court (F4);long (F5)|ri", "Raccordement|||à brides;à emboîtement;fileté|i", "Sens de fermeture|||horaire;anti-horaire|s");
        add(f, "VPA", "Vanne papillon", "U", true, "Type|||à oreilles lisses (wafer);à oreilles taraudées (lug);à brides|ri", DN, PN, "Commande|||levier;réducteur et volant;motorisée|i");
        add(f, "CLA", "Clapet", "U", true, "Type|||à battant;à double battant;à boule;à ressort|ri", DN, PN);
        add(f, "RFL", "Robinet à flotteur", "U", true, DN, PN);
        add(f, "VEN", "Ventouse", "U", true, "Fonction|||simple;double;triple|ri", DN, PN);
        add(f, "CPT", "Compteur", "U", true, "Type|||Woltman;jet unique;jet multiple;volumétrique;électromagnétique;ultrasons|ri", DN, PN, "Longueur|L| mm|n|i", "Émetteur d'impulsions|||avec émetteur;sans émetteur|s");
        add(f, "LIM", "Limiteur de débit", "U", true, DN, PN, "Débit réglé|| m³/h|n|ri");
        add(f, "JDM", "Joint de démontage", "U", true, "Type|||auto-buté;non auto-buté|ri", DN, PN, "Course|| mm|n|s");
        add(f, "JPL", "Joint plat", "U", true, "Matière|||EPDM;NBR;fibre|ri", DN, PN, "Épaisseur|ép.| mm|n|i");
        add(f, "CRE", "Crépine", "U", true, DN, "Raccordement|||à brides;filetée|ri", "Matière|||fonte;acier;inox;PVC|i");
        add(f, "BOU", "Boulonnerie", "U", false, "Pièce|||boulon;écrou;tige filetée;rondelle|ri", "Diamètre|M||n|rim", "Longueur|L| mm|n|i", "Classe|cl.||4.6;4.8;5.6;8.8;10.9;A2;A4|i", "Revêtement|||brut;zingué;galvanisé à chaud;inox|i", "Fourni avec||||s");
        add(f, "CIM", "Ciment", "T", true, "Type|||CEM I;CEM II;CEM III;HRS|ri", "Classe|||32,5;42,5;42,5 R;52,5|ri", "Sac||kg|n|s");
        add(f, "ACI", "Acier à béton", "kg", true, "Type|||HA;rond lisse;treillis soudé|ri", "Diamètre|ø||n|rim", "Nuance|||FeE 400;FeE 500|i", "Longueur|L|m|n|s");
        add(f, "GRA", "Granulats", "m³", false, "Nature|||sable;gravillon;gravier;tout-venant;moellon;enrochement|ri", "Taille (0/d)||||i", "Origine||||s");
        add(f, FUEL, "Carburant", "L", false, "Type|||gasoil;essence|ri");
        add(f, "DIV", "Divers", "U", false, "Désignation||||ri");
        return f;
    }

    private static void add(List<Family> all, String prefix, String name, String unit, boolean named, String... traits) {
        List<Trait> out = new ArrayList<>();
        for (String line : traits) {
            String[] p = line.split("\\|", -1);
            Kind kind = p[3].equals("n") ? Kind.NUMBER : p[3].isEmpty() ? Kind.TEXT : Kind.CHOICE;
            List<Choice> choices = new ArrayList<>();
            if (kind == Kind.CHOICE) for (String c : p[3].split(";")) choices.add(new Choice("c" + (choices.size() + 1), c, false));
            out.add(new Trait(null, p[0], kind, p[1], p[2], choices, p[4].contains("r"), p[4].contains("i"), p[4].contains("m"), !p[4].contains("s"), false));
        }
        all.add(new Family(null, prefix, name, unit, named, (all.size() + 1) * 10, false, 0, out, TO_COUNT.contains(prefix), null, prefix.equals(FUEL)));
    }
}
