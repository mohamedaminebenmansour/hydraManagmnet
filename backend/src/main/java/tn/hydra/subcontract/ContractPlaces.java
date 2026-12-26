package tn.hydra.subcontract;

import tn.hydra.common.AmountInArabic;
import tn.hydra.common.AmountInWords;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.subcontract.LawPaperService.Guarantee;
import tn.hydra.subcontract.SubcontractAccess.Header;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * T179 (docs/modules/subcontract/modele-de-contrat.md CM3 to CM5): what each word between braces becomes, in French and in Arabic. Every number comes from what is written in HYDRA. Pure.
 * No value: nobody answered, the place stays visible. In `silent`: the paper says nothing, its paragraph is left out.
 */
final class ContractPlaces {

    /** Where the table of prices goes: one line alone in the text. */
    static final String TABLE = "{tableau des prix}";

    /** The words between braces that a model may use, as the panel of the models lists them. */
    static final List<String> NAMES = List.of("{n}", "{société}", "{matricule société}", "{adresse société}", "{sous-traitant}", "{matricule sous-traitant}", "{adresse sous-traitant}", "{chantier}", "{marché}", "{contrat}", "{objet}",
            TABLE, "{montant ht}", "{tva}", "{taux de tva}", "{montant}", "{montant en lettres}", "{retenue}", "{avance}", "{début}", "{durée}", "{jours non comptés}", "{retard}", "{plafond du retard}", "{préavis}", "{notre retard}",
            "{paiement}", "{qui accepte}", "{papiers}", "{pertes}", "{qui mesure}", "{qui apporte quoi}", "{garantie}");

    /** A company or a subcontractor, as its card says. */
    record Side(String name, String taxId, String address) {}

    record Line(int position, String code, String designation, String unit, BigDecimal quantity, BigDecimal price, BigDecimal amount) {}

    /** ht, vat, ttc: the amount of the contract, both ways. */
    record Total(BigDecimal ht, BigDecimal vat, BigDecimal ttc) {}

    record Given(Side company, Side other, String market, Header h, List<Line> lines, Map<Kind, Fact> facts, List<SupplyTerms.Term> supply, Guarantee guarantee) {}

    /** silent: the places whose answer is « rien n'est écrit », with the words that a person reads. */
    record Values(Map<String, String> fr, Map<String, String> ar, Map<String, String> silent) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private ContractPlaces() {}

    static Total total(List<Line> lines, String basis, BigDecimal vatRate) {
        BigDecimal sum = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add), rate = vatRate.divide(HUNDRED);
        if ("TTC".equals(basis)) {
            BigDecimal ht = sum.divide(BigDecimal.ONE.add(rate), 3, RoundingMode.HALF_UP);
            return new Total(ht, sum.subtract(ht), sum);
        }
        BigDecimal vat = Account.money(sum.multiply(rate));
        return new Total(sum, vat, sum.add(vat));
    }

    static Values of(Given g) {
        Map<String, String> fr = new LinkedHashMap<>(), ar = new LinkedHashMap<>(), silent = new LinkedHashMap<>();
        side(fr, ar, "société", g.company());
        side(fr, ar, "sous-traitant", g.other());
        same(fr, ar, "chantier", g.h().projectName());
        if (g.market() == null) silent.put("marché", "Marché du client"); else same(fr, ar, "marché", g.market());
        same(fr, ar, "contrat", g.h().reference());
        same(fr, ar, "objet", g.h().title());
        same(fr, ar, "tableau des prix", TABLE);

        if (!g.lines().isEmpty()) {
            Total t = total(g.lines(), g.h().priceBasis(), g.h().vatRate());
            both(fr, ar, "montant ht", tnd(t.ht()), dinar(t.ht()));
            both(fr, ar, "tva", tnd(t.vat()), dinar(t.vat()));
            both(fr, ar, "montant", tnd(t.ttc()), dinar(t.ttc()));
            both(fr, ar, "montant en lettres", AmountInWords.of(t.ttc()), AmountInArabic.of(t.ttc()));
        }
        same(fr, ar, "taux de tva", pct(g.h().vatRate()));
        rate(fr, ar, silent, "retenue", "Retenue de garantie", g.h().retentionRate());
        rate(fr, ar, silent, "avance", "Avance", g.h().advanceCapRate());

        fact(g, fr, ar, silent, "début", Kind.START, f -> f.chose("DAY") ? "le " + SubcontractWords.day(f.day()) : "le jour de notre ordre écrit de commencer",
                f -> f.chose("DAY") ? "يوم " + SubcontractWords.day(f.day()) : "يوم صدور إذننا الكتابي ببدء الأشغال");
        fact(g, fr, ar, silent, "durée", Kind.DAYS, f -> FactWords.days(f.days()), f -> days(f.days()));
        fact(g, fr, ar, silent, "jours non comptés", Kind.DAYS_OFF, f -> list(f, Map.of("WEATHER", "les jours d'intempéries", "OUR_LATE", "les jours où nous sommes en retard"), " et "),
                f -> list(f, Map.of("WEATHER", "أيام الأحوال الجوية السيئة", "OUR_LATE", "أيام تأخرنا"), " و"));
        fact(g, fr, ar, silent, "retard", Kind.LATE, ContractPlaces::late, ContractPlaces::lateAr);
        fact(g, fr, ar, silent, "plafond du retard", Kind.LATE_CAP, f -> pct(f.number()) + " du montant du contrat", f -> pct(f.number()) + " من مبلغ العقد");
        fact(g, fr, ar, silent, "préavis", Kind.NOTICE, f -> FactWords.days(f.days()), f -> days(f.days()));
        fact(g, fr, ar, silent, "notre retard", Kind.OUR_LATE, f -> list(f, Map.of("DAYS", "les jours d'attente sont ajoutés à son délai", "WORKERS", "les journées de ses ouvriers arrêtés lui sont payées"), " et "),
                f -> list(f, Map.of("DAYS", "تضاف أيام الانتظار إلى أجله", "WORKERS", "تدفع له أيام عماله المتوقفين"), " و"));
        fact(g, fr, ar, silent, "paiement", Kind.PAY, ContractPlaces::pay, ContractPlaces::payAr);
        fact(g, fr, ar, silent, "qui accepte", Kind.ACCEPTS, f -> list(f, Map.of("US", "l'entreprise", "CONTROL", "le bureau de contrôle", "CLIENT", "le client"), " et "),
                f -> list(f, Map.of("US", "المقاولة", "CONTROL", "مكتب المراقبة", "CLIENT", "الحريف"), " و"));
        fact(g, fr, ar, silent, "papiers", Kind.PAPERS, f -> list(f, Map.of("CNSS", "l'attestation CNSS", "WORKERS", "la preuve que ses ouvriers sont payés", "INSURANCE", "l'attestation d'assurance"), ", "),
                f -> list(f, Map.of("CNSS", "شهادة الصندوق الوطني للضمان الاجتماعي", "WORKERS", "ما يثبت خلاص عماله", "INSURANCE", "شهادة التأمين"), "، "));
        fact(g, fr, ar, silent, "pertes", Kind.LOSSES, f -> pct(f.number()), f -> pct(f.number()));
        fact(g, fr, ar, silent, "qui mesure", Kind.MEASURES, f -> list(f, Map.of("US", "l'entreprise", "HIM", "le sous-traitant", "BOTH", "les deux parties ensemble"), " et "),
                f -> list(f, Map.of("US", "المقاولة", "HIM", "المناول", "BOTH", "الطرفان معا"), " و"));

        // What hangs on an answer goes with it: a cap without a delay to pay, days that do not count in no delay.
        if (silent.containsKey("retard")) silent.putIfAbsent("plafond du retard", FactWords.label(Kind.LATE_CAP));
        if (silent.containsKey("durée")) silent.putIfAbsent("jours non comptés", FactWords.label(Kind.DAYS_OFF));

        if (g.supply() != null && !g.supply().isEmpty()) {
            fr.put("qui apporte quoi", g.supply().stream().map(ContractPlaces::brings).collect(Collectors.joining("\n")));
            ar.put("qui apporte quoi", g.supply().stream().map(ContractPlaces::bringsAr).collect(Collectors.joining("\n")));
        }
        Guarantee w = g.guarantee();
        if (w != null && "NOT_NEEDED".equals(w.answer())) silent.put("garantie", "Garantie à donner");
        else if (w != null && w.amount() != null) both(fr, ar, "garantie", tnd(w.amount()) + (w.until() == null ? "" : ", valable jusqu'au " + SubcontractWords.day(w.until())),
                dinar(w.amount()) + (w.until() == null ? "" : "، صالح إلى غاية " + SubcontractWords.day(w.until())));
        return new Values(fr, ar, silent);
    }

    /** CM5: a paragraph (its title and its lines, up to a blank line) with a silent place goes; an article keeps its title while one paragraph of it stays; the articles that stay are numbered in order. */
    static String keep(String text, Set<String> silent, Set<String> left) {
        List<String> out = new ArrayList<>();
        String title = null;                                                             // of an article whose first paragraph went: it goes above the next one, not away
        for (String part : text.replace("\r\n", "\n").split("\n[ \t]*\n")) {
            Set<String> hit = new LinkedHashSet<>();
            for (String s : silent) if (part.toLowerCase(java.util.Locale.ROOT).contains("{" + s + "}")) hit.add(s);
            left.addAll(hit);
            boolean opens = part.contains("{n}");
            if (opens) title = null;
            if (hit.isEmpty()) {
                out.add(title == null ? part : title + "\n" + part);
                title = null;
            } else if (opens && part.contains("\n")) title = part.substring(0, part.indexOf('\n'));
        }
        String kept = String.join("\n\n", out);
        for (int n = 1; kept.contains("{n}"); n++) kept = kept.replaceFirst("\\{n}", String.valueOf(n));
        return kept;
    }

    private static void side(Map<String, String> fr, Map<String, String> ar, String who, Side s) {
        same(fr, ar, who, s.name());
        same(fr, ar, "matricule " + who, s.taxId());
        same(fr, ar, "adresse " + who, s.address());
    }

    private static void rate(Map<String, String> fr, Map<String, String> ar, Map<String, String> silent, String place, String label, BigDecimal v) {
        if (v == null || v.signum() == 0) silent.put(place, label); else same(fr, ar, place, pct(v));
    }

    private static void fact(Given g, Map<String, String> fr, Map<String, String> ar, Map<String, String> silent, String place, Kind k, Function<Fact, String> said, Function<Fact, String> saidAr) {
        Fact f = g.facts().get(k);
        if (f == null) return;
        if (f.nothing()) silent.put(place, FactWords.label(k)); else both(fr, ar, place, said.apply(f), saidAr.apply(f));
    }

    private static void both(Map<String, String> fr, Map<String, String> ar, String place, String f, String a) { fr.put(place, f); ar.put(place, a); }

    private static void same(Map<String, String> fr, Map<String, String> ar, String place, String v) { if (v != null && !v.isBlank()) both(fr, ar, place, v, v); }

    private static String list(Fact f, Map<String, String> words, String between) {
        return java.util.Arrays.stream(f.choice().split(",")).map(c -> words.getOrDefault(c, c)).collect(Collectors.joining(between));
    }

    private static String late(Fact f) {
        return switch (f.choice()) {
            case "DAY_AMOUNT" -> tnd(f.number()) + " par jour de retard";
            case "DAY_RATE" -> ContractProofs.rate(f.number()) + " ‰ du montant du contrat par jour de retard";
            default -> "une part de la retenue de garantie : " + levels(f, (from, rate) -> rate + " à partir de " + FactWords.days(from) + " de retard", ", ");
        };
    }

    private static String lateAr(Fact f) {
        return switch (f.choice()) {
            case "DAY_AMOUNT" -> dinar(f.number()) + " عن كل يوم تأخير";
            case "DAY_RATE" -> ContractProofs.rate(f.number()) + " ‰ من مبلغ العقد عن كل يوم تأخير";
            default -> "نسبة من المبلغ المحتجز بعنوان الضمان: " + levels(f, (from, rate) -> rate + " ابتداء من " + days(from) + " من التأخير", "، ");
        };
    }

    private static String levels(Fact f, BiFunction<Integer, String, String> one, String between) {
        return ContractClock.levels(f.levels()).stream().map(l -> one.apply((int) l.from(), pct(l.rate()))).collect(Collectors.joining(between));
    }

    private static String pay(Fact f) {
        String when = f.days() == 0 ? "le jour même de" : FactWords.days(f.days()) + " au plus tard après";
        String work = when + " l'attachement accepté", client = when + (f.days() == 0 ? " notre paiement par le client" : " notre paiement par le client");
        if (!f.chose("CLIENT")) return work;
        if (f.share() == null || f.share().compareTo(HUNDRED) == 0) return client;
        return "pour " + pct(f.share()) + ", " + client + " ; pour le reste, " + work;
    }

    private static String payAr(Fact f) {
        String when = f.days() == 0 ? "في نفس يوم" : "في أجل أقصاه " + days(f.days()) + " بعد", work = when + " قبول كشف الأشغال", client = when + " خلاصنا من قبل الحريف";
        if (!f.chose("CLIENT")) return work;
        if (f.share() == null || f.share().compareTo(HUNDRED) == 0) return client;
        return "بالنسبة إلى " + pct(f.share()) + "، " + client + "؛ وبالنسبة إلى الباقي، " + work;
    }

    private static String brings(SupplyTerms.Term t) {
        String what = t.itemName() == null ? t.kind().label : t.itemName(), price = t.price() == null ? "" : " (" + tnd(t.price()) + (t.unit() == null ? "" : " par " + t.unit()) + ")";
        return "- " + what + " : " + switch (t.who()) {
            case HE -> "apporté par le sous-traitant";
            case FREE -> "apporté par l'entreprise, sans déduction";
            case DEDUCT -> "apporté par l'entreprise, et déduit de son compte" + price;
            case ASK -> "décidé ensemble, par écrit, à chaque fois";
        };
    }

    private static String bringsAr(SupplyTerms.Term t) {
        String what = t.itemName() != null ? t.itemName() : switch (t.kind()) {
            case MATERIAL -> "المواد";
            case MACHINE -> "الآليات";
            case DRIVER -> "السائق";
            case FUEL -> "المحروقات";
            case LODGING -> "السكن";
            case OTHER -> "أشياء أخرى";
        }, price = t.price() == null ? "" : " (" + dinar(t.price()) + (t.unit() == null ? "" : " / " + t.unit()) + ")";
        return "- " + what + ": " + switch (t.who()) {
            case HE -> "على عاتق المناول";
            case FREE -> "على عاتق المقاولة، دون خصم";
            case DEDUCT -> "توفره المقاولة ويخصم من حسابه" + price;
            case ASK -> "يتفق عليه كتابيا في كل مرة";
        };
    }

    static String tnd(BigDecimal v) { return SubcontractWords.tnd(v); }

    /** A plain space inside a figure would cut it in two on a page read from the right: « 14 280,000 » would be read 280,000 14. */
    static String dinar(BigDecimal v) { return tnd(v).replace(" TND", "").replace(' ', '\u00a0') + " دينار"; }

    private static String pct(BigDecimal v) { return ContractProofs.rate(v) + " %"; }

    /** « 10 أيام », « 40 يوما ». */
    static String days(long n) {
        if (n == 1) return "يوم واحد";
        if (n == 2) return "يومين";
        long end = n % 100;
        return n + (end >= 3 && end <= 10 ? " أيام" : end >= 11 ? " يوما" : " يوم");
    }
}
