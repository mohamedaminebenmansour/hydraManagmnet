package tn.hydra.project;

import tn.hydra.common.NotedEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T306 (docs/modules/project/fin-de-chantier.md): what is still written on a chantier, and what is still open on it. Counts and words, no amount. */
@Component
public class SiteEndQuery {

    /** Table → one, several. A new table that points at a chantier needs its line here: SiteEndTest says it. */
    static final Map<String, String[]> WRITTEN = Map.ofEntries(
            w("ticket", "signalement", "signalements"), w("process_instance", "circuit de visa", "circuits de visa"),
            w("project_process_template", "règle de validation", "règles de validation"), w("cash_pot", "caisse", "caisses"),
            w("cash_movement", "opération d'argent", "opérations d'argent"), w("stock_move", "mouvement de stock", "mouvements de stock"),
            w("purchase_order", "commande", "commandes"), w("bon_livraison", "livraison", "livraisons"), w("facture", "facture", "factures"),
            w("period_close", "mois clôturé", "mois clôturés"), w("bank_line", "ligne de banque", "lignes de banque"),
            w("cost_key", "coût réparti", "coûts répartis"), w("site_entry", "saisie du chantier", "saisies du chantier"),
            w("cash_forecast_item", "prévision d'argent", "prévisions d'argent"), w("sub_contract", "contrat de sous-traitant", "contrats de sous-traitant"), w("sub_proposal", "envoi d'un sous-traitant", "envois des sous-traitants"), w("final_cost_word", "montant dit pour la fin", "montants dits pour la fin"), w("warning_word", "réponse à une alerte", "réponses à des alertes"),
            w("cash_batch", "relevé de caisse", "relevés de caisse"), w("mkt_market", "marché", "marchés"), w("control_pass", "contrôle accepté", "contrôles acceptés"),
            w("article_test_need", "essai demandé", "essais demandés"), w("quality_test", "essai", "essais"), w("item_need", "besoin de matériel", "besoins de matériel"),
            w("mkt_stop", "arrêt de chantier", "arrêts de chantier"), w("let_letter", "courrier", "courriers"), w("site_day", "journée", "journées"),
            w("stock_exit", "sortie de stock", "sorties de stock"), w("extra_work", "travail en plus", "travaux en plus"),
            w("site_test", "épreuve", "épreuves"), w("money_request", "demande d'argent", "demandes d'argent"), w("price_request", "demande de prix", "demandes de prix"),
            w("supplier_quote", "offre de prix", "offres de prix"), w("site_team", "équipe d'ouvriers", "équipes d'ouvriers"),
            w("site_request", "demande du chantier", "demandes du chantier"), w("sub_supply_term", "fourniture au sous-traitant", "fournitures au sous-traitant"),
            w("month_compare", "mois comparé", "mois comparés"), w("machine_breakdown", "panne", "pannes"), w("voice_setting", "réglage des messages", "réglages des messages"),
            w("site_message", "message", "messages"), w("fuel_word", "réponse sur le gasoil", "réponses sur le gasoil"), w("support_access", "accès du support", "accès du support"),
            w("crew_week_check", "semaine d'équipe vérifiée", "semaines d'équipe vérifiées"), w("site_week_task", "tâche de la semaine", "tâches de la semaine"),
            w("site_meeting", "réunion", "réunions"), w("site_meeting_decision", "décision de réunion", "décisions de réunion"),
            w("material_approval", "matériau à agréer", "matériaux à agréer"), w("dated_paper", "papier avec une date", "papiers avec une date"),
            w("ticket_spot", "endroit d'un signalement", "endroits de signalements"), w("lin_line", "conduite", "conduites"), w("lin_check", "morceau vérifié", "morceaux vérifiés"), w("wrk_step", "travail dit sans plan", "travaux dits sans plan"), w("lin_rock_mark", "limite de rocher", "limites de rocher"), w("lin_seen", "point lu sur la carte", "points lus sur la carte"),
            w("lin_special", "point particulier", "points particuliers"), w("pce_plan", "plan de pièces", "plans de pièces"), w("plc_problem", "problème sur la carte", "problèmes sur la carte"),
            w("paper_proof", "preuve sur papier", "preuves sur papier"), w("bordereau_version", "bordereau", "bordereaux"), w("project_article", "article", "articles"),
            w("groupement", "groupement", "groupements"), w("site_day_close", "journée fermée", "journées fermées"),
            w("fuel_exit", "sortie de gasoil confirmée", "sorties de gasoil confirmées"));

    private static Map.Entry<String, String[]> w(String table, String one, String several) { return Map.entry(table, new String[]{one, several}); }

    /** HYDRA makes the box of a chantier alone, the first time somebody opens a page of money: nobody holds it, nothing moved in it. */
    private static final String UNUSED_BOX = """
            type = 'PROJECT' and holder_id is null and float_amount is null and count_every_days is null
            and not exists (select 1 from cash_movement m where cash_pot.id in (m.from_pot_id, m.to_pot_id)) and not exists (select 1 from cash_count c where c.pot_id = cash_pot.id)""";

    /** What the creation writes alone (folders, COMMUN, store, team) is not work. The rest is. */
    private static final String STOPS = WRITTEN.keySet().stream().sorted()
            .map(t -> "select '" + t + "' as what, count(*) as n from " + t + " where " + ("bank_line".equals(t) ? "proposed_project_id" : "project_id") + " = p.id" + ("cash_pot".equals(t) ? " and not (" + UNUSED_BOX + ")" : ""))
            .collect(Collectors.joining(" union all ", "select x.what, x.n from (select ?::uuid as id) p cross join lateral (", """
                     union all select 'document', count(*) from document d join doc_folder f on f.id = d.folder_id where f.project_id = p.id
                     union all select 'ouvrage', count(*) from ouvrage where project_id = p.id and type <> 'COMMUN'
                    ) x where x.n > 0 order by x.n desc, x.what
                    """));

    private static final Map<String, String[]> MORE = Map.of("document", new String[]{"document (ou document supprimé)", "documents (avec ceux supprimés)"}, "ouvrage", new String[]{"ouvrage", "ouvrages"});

    private final JdbcTemplate jdbc;

    public SiteEndQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** What stops the deletion: « 2 commandes ». Empty: nothing was written. */
    List<String> stops(UUID project) {
        return jdbc.query(STOPS, (rs, i) -> said(WRITTEN.getOrDefault(rs.getString(1), MORE.get(rs.getString(1))), rs.getLong(2)), project);
    }

    /** The box that HYDRA made alone leaves with the chantier. */
    void dropUnusedBox(UUID project) { jdbc.update("delete from cash_pot where project_id = ? and " + UNUSED_BOX, project); }

    /** What stays unfinished, said before closing. It does not stop the closing. */
    List<String> open(UUID project) {
        List<String> out = new ArrayList<>();
        jdbc.query("""
                select (select count(*) from purchase_order where project_id = p.id and status in ('DRAFT', 'PENDING_APPROVAL', 'CONFIRMED')),
                       (select count(*) from process_instance where project_id = p.id and status = 'RUNNING'),
                       (select count(*) from ticket where project_id = p.id and status in ('OPEN', 'IN_PROGRESS', 'DRAFT', 'IN_REVIEW')),
                       (select count(*) from site_request where project_id = p.id and status = 'PENDING'),
                       (select count(*) from site_entry e where e.project_id = p.id and """ + NotedEntry.waits("e") + """
                       ),
                       (select count(*) from bon_livraison where project_id = p.id and status = 'DRAFT'),
                       (select count(*) from mkt_decompte d join mkt_market m on m.id = d.market_id where m.project_id = p.id and d.status = 'DRAFT' and d.archived_at is null)
                  from project p where p.id = ?
                """, rs -> {
            add(out, "commande pas terminée", "commandes pas terminées", rs.getLong(1));
            add(out, "visa en cours", "visas en cours", rs.getLong(2));
            add(out, "signalement ouvert", "signalements ouverts", rs.getLong(3));
            add(out, "demande du chantier sans réponse", "demandes du chantier sans réponse", rs.getLong(4));
            add(out, "saisie à traiter", "saisies à traiter", rs.getLong(5));
            add(out, "livraison en brouillon", "livraisons en brouillon", rs.getLong(6));
            add(out, "décompte pas émis", "décomptes pas émis", rs.getLong(7));
        }, project);
        return out;
    }

    private static void add(List<String> out, String one, String several, long n) {
        if (n > 0) out.add(said(new String[]{one, several}, n));
    }

    private static String said(String[] words, long n) { return n + " " + words[n == 1 ? 0 : 1]; }
}
