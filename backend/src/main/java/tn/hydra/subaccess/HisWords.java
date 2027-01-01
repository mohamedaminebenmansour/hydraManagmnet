package tn.hydra.subaccess;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.field.WorkPictures;
import tn.hydra.ticket.ProblemKinds;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T384 (CS15): the words that a subcontractor may choose from. Words of HYDRA, and those that the company already wrote on his own contracts: never the list of the company, which can hold a name or a machine of somebody else.
 */
@Component
public class HisWords {

    /** As in {@code MobileStart}: name is what the app sends back. */
    public record Look(String name, String picture, String ar, String en) {}

    public record Words(List<Look> trades, List<String> machines, List<ProblemKinds.Kind> problems) {}

    private static final List<String> TRADES = List.of("Maçon", "Manœuvre", "Poseur", "Conducteur d'engin", "Chauffeur", "Coffreur", "Ferrailleur", "Soudeur", "Plombier", "Électricien", "Chef d'équipe", "Topographe", "Gardien");
    private static final List<String> MACHINES = List.of("Pelle", "Tractopelle", "Marteau", "Camion", "Compacteur", "Chargeuse", "Grue", "Bétonnière", "Pompe", "Groupe électrogène", "Compresseur", "Poste à souder");

    private final JdbcTemplate jdbc;
    private final ProblemKinds kinds;

    public HisWords(JdbcTemplate jdbc, ProblemKinds kinds) {
        this.jdbc = jdbc;
        this.kinds = kinds;
    }

    Words of(SubPerson me) {
        List<Look> trades = names(me, "PEOPLE", TRADES).stream().map(n -> {
            WorkPictures.Trade t = WorkPictures.trade(n);
            return new Look(n, t.picture(), t.ar(), t.en());
        }).toList();
        return new Words(trades, names(me, "MACHINE", MACHINES), kinds.offered(me.orgId()));
    }

    /** His own first. One name for « Maçon » and « maçon »: the one already written. */
    private List<String> names(SubPerson me, String kind, List<String> ours) {
        Map<String, String> out = new LinkedHashMap<>();
        jdbc.queryForList("""
                select distinct r.name from site_day_line l join site_resource r on r.id = l.resource_id join sub_contract c on c.id = l.contract_id
                 where l.org_id = ? and c.party_id = ? and r.kind = ? and r.archived_at is null order by r.name
                """, String.class, me.orgId(), me.partyId(), kind).forEach(n -> out.putIfAbsent(n.toLowerCase(), n));
        ours.forEach(n -> out.putIfAbsent(n.toLowerCase(), n));
        return List.copyOf(out.values());
    }
}
