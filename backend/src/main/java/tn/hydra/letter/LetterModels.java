package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** T95 (LR6): the model texts. The company changes them; HYDRA only writes the first ones, once. */
@Service
public class LetterModels {

    /** code: what a screen asks for; null for a model the company added. answerDays null: no answer is awaited. */
    public record Model(UUID id, String code, String label, String subject, String body, Integer answerDays, boolean active, String subjectAr, String bodyAr) {
        Model(UUID id, String code, String label, String subject, String body, Integer answerDays, boolean active) { this(id, code, label, subject, body, answerDays, active, null, null); }
    }

    /** subjectAr, bodyAr: only for the models that have an Arabic text; null keeps what is written. */
    public record ModelRequest(String label, String subject, String body, Integer answerDays, boolean active, String subjectAr, String bodyAr) {}

    private static final String HELLO = "Madame, Monsieur,\n\n", BYE = "\n\nVeuillez agréer, Madame, Monsieur, l'expression de nos salutations distinguées.",
            HELLO_AR = "تحية طيبة وبعد،\n\n", BYE_AR = "\n\nوتفضلوا بقبول فائق الاحترام والتقدير.";

    /** The first texts. No article of the law is written here when its application to the contract is not sure: the contract is named instead. */
    private static final List<Model> FIRST = List.of(
            new Model(null, "STOP", "Demande d'arrêt et de jours", "Demande d'arrêt des travaux à partir du {premier jour}",
                    HELLO + "Dans le cadre du marché {marché} relatif au projet « {chantier} », nous vous informons que les travaux {période}, à l'endroit suivant : {lieu}.\n\n"
                    + "Cause : {cause}. {mesure}\n\nNous vous demandons d'établir un ordre de service d'arrêt à compter du {premier jour} et d'ajouter les jours perdus au délai du marché. Les preuves sont jointes à la présente." + BYE, 10, true),
            new Model(null, "RESERVES", "Réserves sur un ordre de service", "Réserves sur l'ordre de service {ordre}",
                    HELLO + "Nous avons reçu le {ordre reçu le} l'ordre de service {ordre}, relatif au marché {marché}, projet « {chantier} ».\n\nNous l'exécutons avec les réserves suivantes :\n- \n\n"
                    + "Nous vous demandons de bien vouloir en tenir compte et nous restons à votre disposition pour une réunion." + BYE, 15, true),
            new Model(null, "ADVANCE", "Demande d'avance", "Demande de l'avance prévue au marché {marché}",
                    HELLO + "Conformément au cahier des charges du marché {marché}, projet « {chantier} », nous vous demandons le versement de l'avance, soit {montant} TND. La caution bancaire demandée est jointe à la présente." + BYE, 15, true),
            new Model(null, "PRICE_UPDATE", "Demande d'actualisation des prix", "Demande d'actualisation des prix du marché {marché}",
                    HELLO + "Le délai entre la remise de notre offre et l'ordre de service de commencement du marché {marché}, projet « {chantier} », dépasse la durée prévue. Nous vous demandons l'actualisation des prix, "
                    + "selon la formule du cahier des charges, soit {montant} TND. Notre calcul est joint à la présente." + BYE, 15, true),
            new Model(null, "LATE_INTEREST", "Demande d'intérêts de retard", "Retard de paiement, marché {marché}",
                    HELLO + "Des décomptes du marché {marché}, projet « {chantier} », sont payés ou restent à payer après le délai prévu. Nous vous demandons le règlement des sommes dues et des intérêts de retard, soit {montant} TND d'intérêts à ce jour.\n\n{détail}" + BYE, 15, true),
            new Model(null, "INDEMNITY", "Demande d'indemnité pour retard du client", "Demande d'indemnité, marché {marché}",
                    HELLO + "L'exécution du marché {marché}, projet « {chantier} », a été retardée pour des raisons qui ne dépendent pas de notre entreprise. Motif : {motif}\n\nNous vous demandons une indemnité de {montant} TND. "
                    + "Notre demande chiffrée et ses preuves sont jointes à la présente." + BYE, 30, true),
            new Model(null, "EXTRA_WORK", "Demande de travaux supplémentaires", "Travaux supplémentaires, marché {marché}",
                    HELLO + "Dans le cadre du marché {marché}, projet « {chantier} », nous avons exécuté des travaux qui ne sont pas prévus au marché :\n\n{détail}\n\nMontant total hors taxes : {montant} TND.\n\n"
                    + "Nous vous demandons de confirmer ces travaux et de les régulariser par un ordre de service ou un avenant. Les photos et les ordres reçus sont joints à la présente." + BYE, 15, true),
            new Model(null, "DELIVERY", "Bordereau d'envoi de pièces", "Envoi de pièces, projet « {chantier} »",
                    HELLO + "Nous vous transmettons, pour le marché {marché}, les pièces suivantes :\n- \n\nNous vous prions de nous retourner une copie de la présente avec votre cachet et la date de réception." + BYE, null, true),
            // T191 (docs/modules/letter/relancer.md RL1): facts only, no article of law, no penalty.
            new Model(null, "REMIND_BILL", "Relance : décompte pas payé", "Décompte n° {décompte} du marché {marché} : nous attendons {attente}",
                    HELLO + "Le décompte n° {décompte} du marché {marché}, projet « {chantier} », {dépôt}. Il reste {montant} TND à recevoir. Nous attendions {attente} au plus tard le {attendu le} ; à ce jour, {jours} après, rien ne nous est parvenu.{rappel}\n\n"
                    + "Nous vous demandons de nous indiquer la date du paiement, ou ce qui manque au dossier." + BYE, null, true,
                    "كشف الحساب عدد {décompte} للصفقة {marché}: في انتظار {attente}",
                    HELLO_AR + "نحيطكم علما بأن كشف الحساب عدد {décompte} المتعلق بالصفقة {marché}، مشروع «{chantier}»، {dépôt}. المبلغ المتبقي هو {montant} دينار. كنا ننتظر {attente} في أجل أقصاه يوم {attendu le}، وإلى اليوم، أي بعد {jours}، لم يصلنا أي شيء.{rappel}\n\n"
                    + "الرجاء إعلامنا بتاريخ الخلاص، أو بما ينقص الملف." + BYE_AR),
            new Model(null, "REMIND_ORDER", "Relance : commande pas livrée", "Commande {commande} : livraison attendue",
                    HELLO + "Notre commande {commande} du {commandé le}, pour le projet « {chantier} », devait être livrée le {attendu le}. À ce jour, {jours} après, il nous manque :\n{reste}{rappel}\n\n"
                    + "Nous vous demandons de nous indiquer la date de livraison." + BYE, null, true,
                    "الطلبية {commande}: تسليم منتظر",
                    HELLO_AR + "كان من المنتظر تسليم طلبيتنا {commande} المؤرخة في {commandé le}، الخاصة بمشروع «{chantier}»، يوم {attendu le}. وإلى اليوم، أي بعد {jours}، ما زال ينقصنا:\n{reste}{rappel}\n\n"
                    + "الرجاء إعلامنا بتاريخ التسليم." + BYE_AR),
            new Model(null, "REMIND_START", "Relance : sous-traitant qui ne commence pas", "Contrat {contrat} : début des travaux attendu",
                    HELLO + "Le contrat {contrat}, projet « {chantier} », prévoit le début de vos travaux le {attendu le}. À ce jour, {jours} après, nous n'avons vu aucun travail sur le chantier.{rappel}\n\n"
                    + "Nous vous demandons de nous indiquer le jour où vos équipes seront présentes, et ce qui vous manque pour commencer." + BYE, null, true,
                    "العقد {contrat}: انطلاق الأشغال منتظر",
                    HELLO_AR + "ينص العقد {contrat}، مشروع «{chantier}»، على انطلاق أشغالكم يوم {attendu le}. وإلى اليوم، أي بعد {jours}، لم نلاحظ أي أشغال في الحضيرة.{rappel}\n\n"
                    + "الرجاء إعلامنا باليوم الذي ستحضر فيه فرقكم، وبما ينقصكم للانطلاق." + BYE_AR),
            new Model(null, "REMIND_STOPPED", "Relance : sous-traitant qui s'est arrêté", "Contrat {contrat} : reprise des travaux attendue",
                    HELLO + "Dans le cadre du contrat {contrat}, projet « {chantier} », le dernier travail de vos équipes que nous avons vu date du {dernier travail}. Depuis, soit {jours}, nous n'avons vu aucun travail.{rappel}\n\n"
                    + "Nous vous demandons de nous indiquer le jour de la reprise, et la raison de cet arrêt." + BYE, null, true,
                    "العقد {contrat}: استئناف الأشغال منتظر",
                    HELLO_AR + "في إطار العقد {contrat}، مشروع «{chantier}»، كانت آخر أشغال لاحظناها لفرقكم يوم {dernier travail}. ومنذ {jours} لم نلاحظ أي أشغال.{rappel}\n\n"
                    + "الرجاء إعلامنا بيوم استئناف الأشغال وبسبب هذا التوقف." + BYE_AR));

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public LetterModels(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public List<Model> of(UUID org) {
        List<Model> found = read(org);
        List<String> has = found.stream().map(Model::code).toList();                                   // a company of before T191 gets the new texts, and keeps its own
        if (has.containsAll(FIRST.stream().map(Model::code).toList())) return found;
        for (int i = 0; i < FIRST.size(); i++) {
            Model m = FIRST.get(i);
            if (has.contains(m.code())) continue;
            jdbc.update("insert into let_model (org_id, code, label, subject, body, answer_days, sort_order, subject_ar, body_ar) values (?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict do nothing",
                    org, m.code(), m.label(), m.subject(), m.body(), m.answerDays(), i + 1, m.subjectAr(), m.bodyAr());
        }
        return read(org);
    }

    private List<Model> read(UUID org) {
        return jdbc.query("select id, code, label, subject, body, answer_days, active, subject_ar, body_ar from let_model where org_id = ? order by sort_order, label",
                (rs, n) -> new Model(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getObject(6, Integer.class), rs.getBoolean(7), rs.getString(8), rs.getString(9)), org);
    }

    /** id null: a new model. A model is never deleted: it is no longer proposed. The letters already written keep their own text. */
    @Transactional
    public UUID save(AppUser me, UUID id, ModelRequest r) {
        String label = LetterService.need(r.label(), 2, 80, "Le nom du modèle").replaceAll("\\s+", " ");
        String subject = LetterService.need(r.subject(), 2, 300, "L'objet"), body = LetterService.need(r.body(), 2, 8000, "Le texte");
        LetterService.days(r.answerDays());
        String subjectAr = LetterService.text(r.subjectAr(), 300, "L'objet en arabe"), bodyAr = LetterService.text(r.bodyAr(), 8000, "Le texte en arabe");
        if (!jdbc.queryForList("select 1 from let_model where org_id = ? and lower(trim(label)) = lower(?) and id is distinct from ?", me.getOrgId(), label, id).isEmpty()) {
            throw new BusinessRuleException("LETTER_MODEL_EXISTS", "Un modèle porte déjà ce nom.");
        }
        UUID saved = id;
        if (id == null) {
            saved = jdbc.queryForObject("""
                    insert into let_model (org_id, label, subject, body, answer_days, active, sort_order, updated_by)
                    values (?, ?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 1 from let_model where org_id = ?), ?) returning id
                    """, UUID.class, me.getOrgId(), label, subject, body, r.answerDays(), r.active(), me.getOrgId(), me.getId());
        } else if (jdbc.update("update let_model set label = ?, subject = ?, body = ?, answer_days = ?, active = ?, subject_ar = coalesce(?, subject_ar), body_ar = coalesce(?, body_ar), updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                label, subject, body, r.answerDays(), r.active(), subjectAr, bodyAr, me.getId(), id, me.getOrgId()) == 0) {
            throw new ResourceNotFoundException("LETTER_MODEL_NOT_FOUND", "Modèle introuvable.");
        }
        audit.log("LETTER_MODEL_SAVED", "let_model", saved, "{}");
        return saved;
    }
}
