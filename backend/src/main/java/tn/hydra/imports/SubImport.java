package tn.hydra.imports;

import tn.hydra.organization.UsualConditions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.PartyDuplicateService;
import tn.hydra.cash.PartyService;
import tn.hydra.common.WordMatch;
import tn.hydra.imports.ImportDesk.Place;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.subcontract.ContractImport;
import tn.hydra.subcontract.SubcontractAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T455 (IX12): the subcontractors at work on the first day: one line is one contract on one chantier, with the work already done and the money already paid. It writes
 * the contract (one line « Travaux du contrat ») and its « situation de départ » (T55), with the services of their pages.
 */
@Component
class SubImport implements ListImport {

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("name", "Sous-traitant", List.of("sous traitant", "nom", "raison sociale", "entreprise", "societe", "tacheron")),
            new ImportField("site", "Chantier", List.of("chantier", "projet", "affaire")),
            new ImportField("contract", "Montant du contrat HT", List.of("montant du contrat ht", "montant du contrat", "montant ht", "marche ht", "contrat ht", "montant")),
            new ImportField("works", "Travaux faits HT", List.of("travaux faits ht", "travaux faits", "travaux ht", "realise ht", "realise", "situation ht")),
            new ImportField("paid", "Déjà payé TTC", List.of("deja paye ttc", "deja paye", "paye ttc", "paye", "avances", "regle")),
            new ImportField("vat", "TVA %", List.of("tva", "taux tva")),
            new ImportField("retention", "Retenue de garantie %", List.of("retenue de garantie", "retenue", "rg")),
            new ImportField("reference", "N° de contrat", List.of("n de contrat", "no de contrat", "numero de contrat", "n contrat", "reference", "contrat")),
            new ImportField("title", "Objet", List.of("objet", "travaux", "lot", "designation")),
            new ImportField("signed", "Signé le", List.of("signe le", "date du contrat", "date de signature", "date contrat")),
            new ImportField("day", "Au", List.of("au", "arrete au", "situation au", "date")));

    private final JdbcTemplate jdbc;
    private final ImportDesk desk;
    private final PartyService parties;
    private final PartyDuplicateService duplicates;
    private final ContractImport contracts;

    SubImport(JdbcTemplate jdbc, ImportDesk desk, PartyService parties, PartyDuplicateService duplicates, ContractImport contracts) {
        this.jdbc = jdbc;
        this.desk = desk;
        this.parties = parties;
        this.duplicates = duplicates;
        this.contracts = contracts;
    }

    @Override public String kind() { return "subs"; }

    @Override public List<String> rights() { return List.of(SubcontractAccess.WRITE, SubcontractAccess.VALIDATE); }

    @Override public String title() { return "Sous-traitants"; }

    @Override public List<ImportField> fields() { return FIELDS; }

    /** One reading of a line, ready for the services. */
    private record Read(Place site, UUID party, ContractImport.Start start, String wrong) {}

    @Override
    public List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType) {
        AppUser me = desk.me(auth);
        List<Place> sites = desk.sites(me, SubcontractAccess.VALIDATE);
        Map<String, Integer> pairs = new LinkedHashMap<>(), references = new LinkedHashMap<>();
        List<ImportRow> out = new ArrayList<>();
        for (ImportRow raw : rows) {
            ImportRow row = new ImportRow(raw.line(), raw.values(), State.NEW, null);
            Read r = read(auth, me, sites, row);
            if (r.wrong() != null) { out.add(row.with(State.ERROR, r.wrong())); continue; }
            ContractImport.Start s = r.start();
            Integer pair = pairs.putIfAbsent(WordMatch.letters(row.get("name")) + "@" + r.site().id(), row.line());
            Integer ref = s.reference() == null ? null : references.putIfAbsent(s.reference().toLowerCase(java.util.Locale.ROOT), row.line());
            String already = r.party() == null ? null : contracts.active(me, r.party(), r.site().id());
            if (pair != null) out.add(row.with(State.ERROR, "Même sous-traitant et même chantier que la ligne " + pair + " : un seul contrat par chantier, additionnez-les."));
            else if (already != null) out.add(row.with(State.EXISTS, "Il a déjà un contrat sur ce chantier : " + already + "."));
            else if (ref != null || s.reference() != null && contracts.referenceTaken(me, s.reference())) out.add(row.with(State.ERROR, "Le n° de contrat « " + s.reference() + " » est déjà pris" + (ref != null ? " à la ligne " + ref : "") + "."));
            else out.add(row.with(State.NEW, said(s, r.party() == null)));
        }
        return out;
    }

    private static String said(ContractImport.Start s, boolean unknown) {
        BigDecimal left = s.left();
        return (unknown ? "Nouveau sous-traitant. " : "") + "TVA " + plain(s.vat()) + " %, retenue " + plain(s.retention()) + " %. "
                + (left.signum() < 0 ? "Il a reçu " + ImportDesk.text(left.negate()) + " TND de plus que son dû : une avance." : "Reste à lui payer : " + ImportDesk.text(left) + " TND.");
    }

    private static String plain(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }

    private Read read(Authentication auth, AppUser me, List<Place> sites, ImportRow row) {
        if (row.get("name").isBlank()) return wrong("Le nom est vide.");
        Place site = ImportDesk.named(sites, row.get("site"));
        if (site == null) return wrong("Chantier inconnu : « " + row.get("site") + " »." + (sites.isEmpty() ? " Créez-le d'abord." : " HYDRA connaît : " + String.join(", ", sites.stream().limit(4).map(Place::name).toList()) + "."));
        BigDecimal contract = ImportDesk.amount(row.get("contract")), works = ImportDesk.amount(row.get("works")), paid = ImportDesk.amount(row.get("paid"));
        if (contract == null || contract.signum() <= 0) return wrong("Montant du contrat illisible ou pas plus grand que zéro.");
        if (works == null || works.signum() < 0) return wrong("Montant des travaux faits illisible.");
        if (paid == null || paid.signum() < 0) return wrong("Montant déjà payé illisible.");
        if (works.compareTo(contract) > 0) return wrong("Les travaux faits dépassent le contrat de " + ImportDesk.text(works.subtract(contract)) + " TND. Corrigez le montant du contrat, avec ses avenants.");
        BigDecimal vat = rate(row.get("vat"), "19"), retention = rate(row.get("retention"), row.get("retention").isBlank() ? UsualConditions.of(jdbc, me.getOrgId()).subRetention().toPlainString() : "0");
        if (vat == null || vat.compareTo(new BigDecimal("30")) > 0) return wrong("La TVA est entre 0 et 30 %.");
        if (retention == null || retention.compareTo(new BigDecimal("20")) > 0) return wrong("La retenue de garantie est entre 0 et 20 %.");
        LocalDate day = ImportDesk.day(row.get("day"), ImportDesk.today()), signed = ImportDesk.day(row.get("signed"), null);
        if (day == null || signed == null && !row.get("signed").isBlank()) return wrong("Date illisible, ou pas encore arrivée.");
        if (signed != null && signed.isAfter(day)) return wrong("Le contrat est signé après le jour de la situation.");
        String title = row.get("title").isBlank() ? "Travaux du contrat" : row.get("title"), reference = row.get("reference").isBlank() ? null : row.get("reference");
        if (title.length() > 160 || title.length() < 2) return wrong("L'objet a de 2 à 160 caractères.");
        if (reference != null && reference.length() > 40) return wrong("Le n° de contrat a 40 caractères au plus.");
        var start = new ContractImport.Start(reference, title, signed, day, contract, works, paid, vat, retention);
        return party(auth, me, row, site, start);
    }

    /** The same company, or a new one. A name that looks like another one is not guessed: money is behind it. */
    private Read party(Authentication auth, AppUser me, ImportRow row, Place site, ContractImport.Start start) {
        List<PartyDuplicateService.Candidate> known = duplicates.candidates(auth, row.get("name"), null);
        List<PartyDuplicateService.Candidate> same = known.stream().filter(c -> "Même nom".equals(c.reason())).toList();
        if (same.size() > 1) return wrong("Deux tiers ont ce nom : regroupez-les d'abord dans « Tiers ».");
        if (same.size() == 1) {
            if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from party where id = ? and org_id = ? and is_sub and active)", Boolean.class, same.getFirst().id(), me.getOrgId()))) return new Read(site, same.getFirst().id(), start, null);
            return wrong("« " + same.getFirst().name() + " » est dans HYDRA, mais pas comme sous-traitant actif : changez-le d'abord sur sa fiche.");
        }
        if (!known.isEmpty()) return wrong("Ressemble à « " + known.getFirst().name() + " ». Écrivez le même nom si c'est lui, ou créez-le d'abord dans « Tiers ».");
        return ImportDesk.may(auth, "PARTY_MANAGE") ? new Read(site, null, start, null) : wrong("Ce sous-traitant n'est pas dans HYDRA : créez-le d'abord dans « Tiers ».");
    }

    private static Read wrong(String why) { return new Read(null, null, null, why); }

    /** « 19 », « 19 % », and « 0,19 » as Excel keeps a cell written in percent. */
    private static BigDecimal rate(String raw, String none) {
        if (raw.isBlank()) return new BigDecimal(none);
        BigDecimal v = ImportDesk.amount(raw.replace("%", ""));
        return v == null || v.signum() < 0 ? null : v.signum() > 0 && v.compareTo(BigDecimal.ONE) < 0 ? v.movePointRight(2) : v;
    }

    @Override
    public List<Made> create(Authentication auth, ImportRow row, boolean confirmed) {
        AppUser me = desk.me(auth);
        Read r = read(auth, me, desk.sites(me, SubcontractAccess.VALIDATE), row);
        List<Made> made = new ArrayList<>();
        UUID party = r.party();
        if (party == null) {
            party = parties.create(auth, new PartyService.CreatePartyRequest(row.get("name"), "SUB", null, null, null)).id();
            made.add(new Made("PARTY", party, row.get("name")));
        }
        made.addFirst(new Made("CONTRACT", contracts.create(me, party, r.site().id(), r.start()), row.get("name") + " · " + r.site().name()));
        return made;
    }

    @Override
    public String used(Authentication auth, Made m) { return "CONTRACT".equals(m.record()) ? contracts.used(desk.me(auth), m.id()) : null; }

    /** The contract goes first. The company that came with it is left without a role when a paper still names it. */
    @Override
    public void undo(Authentication auth, Made m) {
        if ("CONTRACT".equals(m.record())) contracts.undo(desk.me(auth), m.id());
        else if (duplicates.exists(m.id())) parties.deleteOrDeactivate(auth, m.id());
    }
}
