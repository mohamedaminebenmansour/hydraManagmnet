package tn.hydra.imports;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.PartyAddressService;
import tn.hydra.cash.PartyDuplicateService;
import tn.hydra.cash.PartyDuplicateService.Candidate;
import tn.hydra.cash.PartyIdentity;
import tn.hydra.cash.PartyService;
import tn.hydra.common.WordMatch;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.organization.TunisianIds;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** T82: suppliers, subcontractors and others. « The same company » is decided by the rules of F4 (PartyIdentity), as in the form. */
@Component
class PartyImport implements ListImport {

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("name", "Nom", List.of("nom", "raison sociale", "fournisseur", "fournisseurs", "tiers", "societe", "entreprise", "sous traitant")),
            new ImportField("type", "Type", List.of("type", "categorie", "nature")),
            new ImportField("taxId", "Matricule fiscal", List.of("matricule fiscal", "matricule fiscale", "mf", "matricule", "identifiant fiscal", "code tva")),
            new ImportField("phone", "Téléphone", List.of("telephone", "tel", "gsm", "mobile", "portable")),
            new ImportField("address", "Adresse", List.of("adresse", "rue")),
            new ImportField("city", "Ville", List.of("ville", "gouvernorat")),
            new ImportField("rne", "RNE", List.of("rne", "registre", "registre de commerce", "rc")));
    private static final Map<String, Integer> LONGEST = Map.of("name", 200, "phone", 40, "address", 250, "city", 80, "rne", 40);
    private static final String SAME_TAX = "Même matricule fiscal", SAME_NAME = "Même nom";

    private final PartyService parties;
    private final PartyAddressService addresses;
    private final PartyDuplicateService duplicates;

    PartyImport(PartyService parties, PartyAddressService addresses, PartyDuplicateService duplicates) {
        this.parties = parties;
        this.addresses = addresses;
        this.duplicates = duplicates;
    }

    @Override public String kind() { return "parties"; }

    @Override public List<String> rights() { return List.of("PARTY_MANAGE"); }

    @Override public String title() { return "Tiers"; }

    @Override public List<ImportField> fields() { return FIELDS; }

    @Override
    public List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType) {
        List<ImportRow> out = new ArrayList<>();
        for (ImportRow raw : rows) {
            Map<String, String> v = new LinkedHashMap<>(raw.values());
            String type = type(raw.get("type"), defaultType);
            if (type != null) v.put("type", type);
            if (TunisianIds.validateMf(raw.get("taxId")).isEmpty()) v.put("taxId", TunisianIds.formatMf(TunisianIds.normalizeMf(raw.get("taxId"))));
            ImportRow row = new ImportRow(raw.line(), v, State.NEW, null);
            String wrong = wrong(row, type);
            out.add(wrong != null ? row.with(State.ERROR, wrong) : compare(auth, row, out));
        }
        return out;
    }

    private static String wrong(ImportRow row, String type) {
        if (row.get("name").isBlank()) return "Le nom est vide.";
        if (type == null) return "Type inconnu : « " + row.get("type") + " ». Écrivez fournisseur, sous-traitant ou autre.";
        if (!row.get("taxId").isBlank()) {
            var problem = TunisianIds.validateMf(row.get("taxId"));
            if (problem.isPresent()) return "Matricule fiscal invalide. " + problem.get();
        }
        return FIELDS.stream().filter(f -> LONGEST.containsKey(f.key()) && row.get(f.key()).length() > LONGEST.get(f.key())).findFirst()
                .map(f -> f.label() + " : " + LONGEST.get(f.key()) + " caractères au plus.").orElse(null);
    }

    /** HYDRA first, then the lines above that would be created too. */
    private ImportRow compare(Authentication auth, ImportRow row, List<ImportRow> above) {
        String tax = TunisianIds.normalizeMf(row.get("taxId"));
        List<Candidate> known = duplicates.candidates(auth, row.get("name"), row.get("taxId"));
        for (Candidate c : known) {
            boolean twoTaxIds = !tax.isEmpty() && c.taxId() != null && !tax.equals(TunisianIds.normalizeMf(c.taxId()));
            if (SAME_TAX.equals(c.reason())) return row.with(State.EXISTS, SAME_TAX + " que « " + c.name() + " ».");
            if (SAME_NAME.equals(c.reason()) && !twoTaxIds) return row.with(State.EXISTS, "« " + c.name() + " » est déjà dans HYDRA.");
        }
        String key = PartyIdentity.nameKey(row.get("name"));
        List<String> close = new ArrayList<>(known.stream().map(c -> "« " + c.name() + " »").toList());
        for (ImportRow a : above) {
            if (a.state() != State.NEW && a.state() != State.SIMILAR) continue;
            String other = TunisianIds.normalizeMf(a.get("taxId")), like = PartyIdentity.similarity(key, PartyIdentity.nameKey(a.get("name")));
            boolean sameTax = !tax.isEmpty() && tax.equals(other), twoTaxIds = !tax.isEmpty() && !other.isEmpty() && !sameTax;
            if (sameTax || SAME_NAME.equals(like) && !twoTaxIds) return row.with(State.EXISTS, "Même tiers que la ligne " + a.line() + ".");
            if (like != null) close.add("« " + a.get("name") + " » (ligne " + a.line() + ")");
        }
        return close.isEmpty() ? row : row.with(State.SIMILAR, "Ressemble à " + String.join(", ", close.stream().limit(3).toList()) + ".");
    }

    /** null = a word HYDRA does not know. */
    private static String type(String raw, String byDefault) {
        String w = WordMatch.letters(raw);
        if (w.isEmpty()) return "SUB".equals(byDefault) || "OTHER".equals(byDefault) ? byDefault : "SUPPLIER";
        if (w.startsWith("fourni") || w.equals("supplier")) return "SUPPLIER";
        if (w.startsWith("soustrait") || w.equals("st") || w.equals("sub")) return "SUB";
        return w.startsWith("autre") || w.startsWith("client") || w.equals("other") ? "OTHER" : null;
    }

    @Override
    public List<Made> create(Authentication auth, ImportRow row, boolean confirmed) {
        var made = parties.create(auth, new PartyService.CreatePartyRequest(row.get("name"), row.get("type"), row.get("phone"), row.get("taxId"),
                confirmed ? "import Excel, ligne " + row.line() + ", confirmé par la personne" : null));
        if (!(row.get("address") + row.get("city") + row.get("rne")).isBlank()) {
            addresses.save(auth, made.id(), new PartyAddressService.Request(row.get("address"), row.get("city"), row.get("rne"), row.get("taxId")));
        }
        return List.of(new Made("PARTY", made.id(), made.name()));
    }

    @Override
    public String used(Authentication auth, Made m) { return duplicates.isUsed(m.id()) ? "est déjà dans une commande, un paiement ou un autre papier" : null; }

    /** Somebody may have deleted it by hand: nothing is left to take back. */
    @Override
    public void undo(Authentication auth, Made m) {
        if (duplicates.exists(m.id())) parties.deleteOrDeactivate(auth, m.id());
    }
}
