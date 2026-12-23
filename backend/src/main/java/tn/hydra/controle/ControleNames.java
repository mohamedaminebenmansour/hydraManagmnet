package tn.hydra.controle;

import java.util.List;
import java.util.Map;

/**
 * ControleNames — the names of ONE company's cash Excel: its sheets, accounts, projects,
 * partners and subcontractors. The rules stay in the code, the names stay out of the
 * repository, in a private JSON file (see {@link ControleNamesConfig}).
 *
 * <p>The invented example {@code backend/src/test/resources/controle/noms-exemple.json}
 * shows every field. tools/controle/convert.py and analyse.py read the same file.
 *
 * @param company        owner of the site boxes
 * @param banks          accounts of the « Caisse Central » sheet, found by their label
 * @param sites          one sheet per site box
 * @param partners       one sheet per box of a partner
 * @param subcontractors one sheet per subcontractor account
 * @param projects       text of the Excel (lower case) → project
 * @param persons        text found in a « ST … » cell → person, first match wins
 * @param modes          start of a payment mode → its name, after the general modes
 * @param costs          text found in a designation → poste, before the general postes
 * @param receipts       text found in an entry → its nature
 * @param notDuplicate   starts of designations that may repeat on the same day
 * @param internalRows   rows of « Caisse Central » that are transfers between accounts
 * @param notAnArticle   texts of the article column that say nothing (a company name)
 * @param rubriques      article → header of the recap, when the Excel writes it differently
 */
public record ControleNames(
        String company, List<Bank> banks, List<Site> sites, List<Partner> partners,
        List<Subcontractor> subcontractors, Map<String, String> projects, List<Word> persons,
        List<Word> modes, List<Word> costs, List<Word> receipts, List<String> notDuplicate,
        List<Integer> internalRows, List<String> notAnArticle, Map<String, String> rubriques) {

    public record Bank(String label, String id, String name, String kind, String owner, String note) {}
    public record Site(String sheet, String id, String project) {}
    public record Partner(String sheet, String id, String project, String owner) {}
    public record Subcontractor(String sheet, String person, String project) {}
    /** {@code text} is looked for in lower case. */
    public record Word(String text, String name) {}

    /** No private file: an Excel cannot be read, everything else works. */
    public static final ControleNames NONE = new ControleNames(
            null, null, null, null, null, null, null, null, null, null, null, null, null, null);

    public ControleNames {
        company = company == null ? "" : company;
        banks = orEmpty(banks);
        sites = orEmpty(sites);
        partners = orEmpty(partners);
        subcontractors = orEmpty(subcontractors);
        projects = projects == null ? Map.of() : Map.copyOf(projects);
        persons = orEmpty(persons);
        modes = orEmpty(modes);
        costs = orEmpty(costs);
        receipts = orEmpty(receipts);
        notDuplicate = orEmpty(notDuplicate);
        internalRows = orEmpty(internalRows);
        notAnArticle = orEmpty(notAnArticle);
        rubriques = rubriques == null ? Map.of() : Map.copyOf(rubriques);
    }

    public boolean missing() {
        return company.isEmpty();
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : List.copyOf(list);
    }
}
