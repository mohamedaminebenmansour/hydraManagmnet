package tn.hydra.ticket;

import org.springframework.stereotype.Component;
import tn.hydra.guard.CompanyLists;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T344 (PB3): the one list of problem kinds, for the tickets, the map, the voices and the phone. The company edits it in « Contrôles ». */
@Component
public class ProblemKinds {

    /** code: what the screens and the phone send back. label: the word of the company today. */
    public record Kind(String code, String label) {}

    private final CompanyLists lists;

    public ProblemKinds(CompanyLists lists) { this.lists = lists; }

    /** What can be chosen today, in the order of the company. */
    public List<Kind> offered(UUID org) {
        return lists.active(org, CompanyLists.Kind.PROBLEM_KIND).stream().map(ProblemKinds::kind).toList();
    }

    /** The code, or the word that the map sends. A kind taken off is still understood: a phone without network kept the old list. Null: nobody knows it. */
    public Kind of(UUID org, String said) {
        if (said == null || said.isBlank()) return null;
        String s = said.trim();
        List<Kind> all = lists.read(org, CompanyLists.Kind.PROBLEM_KIND).stream().map(ProblemKinds::kind).toList();
        return all.stream().filter(k -> k.code().equalsIgnoreCase(s)).findFirst().or(() -> all.stream().filter(k -> k.label().equals(s)).findFirst()).orElseGet(() -> {
            String old = TicketType.PROBLEME.categoryLabel(s.toUpperCase());
            return old == null ? null : new Kind(s.toUpperCase(), old);
        });
    }

    Map<String, String> choices(UUID org) {
        Map<String, String> out = new LinkedHashMap<>();
        offered(org).forEach(k -> out.put(k.code(), k.label()));
        return out;
    }

    /** What the column « category » keeps: a kind added by the company is « Autre » there, its word is beside. */
    static String category(Kind k) { return CompanyLists.firstWord(k.code()) == null ? "AUTRE" : k.code(); }

    private static Kind kind(CompanyLists.Item i) { return new Kind(i.code() != null ? i.code() : i.id().toString(), i.label()); }
}
