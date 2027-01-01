package tn.hydra.guard;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** CT5: the short lists a company edits itself: kinds of test (TEST), clauses of a subcontract (CLAUSE), causes of a loss of material (LOSS_CAUSE), of a work that is not in the contract (EXTRA_CAUSE), reasons of an imposed brand (BRAND_REASON), and those of « Avancement »: steps, reasons to jump, kinds of problem, difficult places. An item is stopped, never deleted. */
@Service
public class CompanyLists {

    public enum Kind { TEST, CLAUSE, LOSS_CAUSE, EXTRA_CAUSE, BRAND_REASON, WEEK_CAUSE, LINE_STEP, JUMP_REASON, PROBLEM_KIND, SPECIAL_KIND, TANK_STEP, STATION_STEP, OTHER_STEP }

    /** T394: the steps of each big work, shown on the phone with a picture, in their order. */
    public static final java.util.Set<Kind> STEPS = java.util.EnumSet.of(Kind.LINE_STEP, Kind.TANK_STEP, Kind.STATION_STEP, Kind.OTHER_STEP);

    /** id null: a value of the first day, before the company opened its list. code: a kind of problem of the first day. picture: chosen by the company for a step; null = {@link #shown()}. */
    public record Item(UUID id, String label, String words, boolean stopped, Nature nature, String code, String picture) {
        /** What HYDRA shows on the phone when the company chooses nothing. */
        public String getByRule() { return StepPictures.of(label); }
        public String shown() { return picture != null ? picture : StepPictures.of(label); }
    }

    /** SQ2 (LINE_STEP only): WORK is deduced from what follows it, PROOF never is, COVER hides the rest. */
    public enum Nature { WORK, PROOF, COVER }

    private static final List<Item> TESTS = List.of(
            first("Pression", "conduite, canalisation, tuyau, pehd, pvc, fonte, refoulement, adduction"),
            first("Étanchéité", "réservoir, bassin, bâche, cuve, château d'eau, station de pompage"),
            first("Désinfection", "eau potable, réservoir, aep"),
            first("Béton 28 jours", "béton armé, béton de structure, radier, voile, coupole"),
            first("Compactage", "remblai, compactage"));
    private static final List<Item> CLAUSES = List.of(first("Fournitures : qui fournit quoi", null), first("Déductions", null), first("Retenue de garantie", null),
            first("Pénalités de retard", null), first("Assurances", null));
    private static final List<Item> LOSS_CAUSES = List.of(first("Casse au transport ou au déchargement", null), first("Casse à la pose", null), first("Vol", null),
            first("Abîmé au dépôt", null), first("Mauvaise coupe, chute", null), first("Introuvable à l'inventaire", null));

    private static final List<Item> EXTRA_CAUSES = List.of(first("Demande du client", null), first("Terrain différent du plan", null), first("Réseau existant non signalé", null),
            first("Plan modifié ou incomplet", null), first("Remise en état après une autre entreprise", null), first("Demande d'un riverain ou de la commune", null));

    private static final List<Item> BRAND_REASONS = List.of(first("Imposée par le cahier des charges du client", null), first("Non interchangeable avec une autre marque", null),
            first("Garantie, certification ou réception", null), first("Dimensions ou raccordement particuliers", null));

    /** T235: why a work promised for the week was not done. */
    private static final List<Item> WEEK_CAUSES = List.of(first("Matériel pas livré", null), first("Engin en panne", null), first("Pluie", null), first("Travail d'avant pas fini", null), first("Personnes absentes", null),
            first("Accès ou autorisation", null), first("Plan ou réponse attendue", null), first("Trop prévu", null));

    /** T253: the steps of a line of pipe or road, in their order. */
    private static final List<Item> LINE_STEPS = List.of(first("Tranchée", null), first("Pose", null), first("Essai", null), first("Remblai", null));

    /** T394: when the office has drawn no piece, or for what is not concrete. The company adds its own. */
    private static final List<Item> TANK_STEPS = List.of(first("Terrassement", null), first("Ferraillage", null), first("Coffrage", null), first("Béton coulé", null), first("Étanchéité", null), first("Essai d'étanchéité", null), first("Finition", null));
    private static final List<Item> STATION_STEPS = List.of(first("Terrassement", null), first("Béton", null), first("Maçonnerie", null), first("Pompes et équipement", null), first("Tuyauterie", null), first("Électricité", null), first("Essai", null));
    private static final List<Item> OTHER_STEPS = List.of(first("Terrassement", null), first("Béton", null), first("Maçonnerie", null), first("Montage", null), first("Essai", null), first("Finition", null));

    /** T266: why a piece of a line is left behind. */
    private static final List<Item> JUMP_REASONS = List.of(first("Rocher", null), first("Réseau existant", null), first("Traversée à préparer", null), first("Accès refusé ou fermé", null), first("Matériel manquant", null),
            first("Deux équipes", null), first("Demande du client", null));

    /** T267, T344: the kinds of problem, the same for the tickets, the map, the voices and the phone. The code never changes: the company changes the word. */
    private static final List<Item> PROBLEM_KINDS = List.of(coded("MATERIEL_MANQUANT", "Matériel manquant"), coded("PANNE_ENGIN", "Panne d'engin"), coded("EQUIPE_ABSENTE", "Équipe absente"), coded("RESEAU_TROUVE", "Réseau existant trouvé"),
            coded("ROCHER", "Rocher"), coded("EAU_TRANCHEE", "Eau dans la tranchée"), coded("EBOULEMENT", "Tranchée qui s'éboule"), coded("JOINT", "Joint ou soudure"),
            coded("ESSAI_RATE", "Essai raté"), coded("TUYAU_ABIME", "Tuyau abîmé"), coded("FUITE", "Fuite"), coded("ACCES_TERRAIN", "Accès / riverains"),
            coded("ERREUR_PLAN", "Erreur de plan"), coded("METEO", "Météo"), coded("AUTRE", "Autre"));

    /** T271: a difficult place of a line. Its words: what must be ready before the work arrives. */
    private static final List<Item> SPECIAL_KINDS = List.of(first("Traversée de route", "autorisation, signalisation, déviation ou plaques, matériaux de réfection"),
            first("Traversée d'oued", "autorisation, pompe, protection du tuyau, période sèche"), first("Rocher", "brise-roche ou trancheuse, sable pour le lit"),
            first("Réseau existant", "plan du réseau, accord du propriétaire du réseau, sondage à la main"), first("Eau dans le sol", "pompe, endroit où rejeter l'eau, blindage"),
            first("Raccordement", "niveaux relevés aux deux bouts, pièces de raccord, date de coupure"), first("Coude ou té à buter", "coffrage, béton de la butée, jours de séchage"),
            first("Passage profond", "blindage, échelle, engin adapté"));

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public CompanyLists(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** Reads only: safe anywhere. */
    public List<Item> read(UUID orgId, Kind kind) {
        List<Item> own = jdbc.query("select id, label, words, stopped_at is not null, nature, code, picture from company_list_item where org_id = ? and list = ? order by sort_order, label",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), kind == Kind.LINE_STEP ? nature(rs.getString(5), rs.getString(2)) : null, rs.getString(6), rs.getString(7)), orgId, kind.name());
        return own.isEmpty() ? firstDay(kind) : own;
    }

    private static Nature nature(String said, String label) {
        if (said != null) return Nature.valueOf(said);
        String name = label.toLowerCase(java.util.Locale.ROOT);
        return name.startsWith("essai") || name.startsWith("test") ? Nature.PROOF : name.startsWith("remblai") ? Nature.COVER : Nature.WORK;
    }

    public List<Item> active(UUID orgId, Kind kind) {
        return read(orgId, kind).stream().filter(i -> !i.stopped()).toList();
    }

    /** The list with its ids: the values of the first day are written the first time somebody opens it. */
    @Transactional
    public List<Item> open(UUID orgId, Kind kind) {
        List<Item> now = read(orgId, kind);
        if (now.getFirst().id() != null) return now;
        int order = 10;
        for (Item i : now) {
            jdbc.update("insert into company_list_item (org_id, list, label, words, sort_order, code) values (?, ?, ?, ?, ?, ?) on conflict do nothing", orgId, kind.name(), i.label(), i.words(), order, i.code());
            order += 10;
        }
        return read(orgId, kind);
    }

    @Transactional
    public void save(AppUser me, Kind kind, UUID id, String label, String words, boolean stopped) { save(me, kind, id, label, words, stopped, null, null); }

    /** SQ1: one place higher in the list. */
    @Transactional
    public void raise(AppUser me, Kind kind, UUID id) {
        List<UUID> ids = new java.util.ArrayList<>(open(me.getOrgId(), kind).stream().map(Item::id).toList());
        int at = ids.indexOf(id);
        if (at < 0) throw new ResourceNotFoundException("LIST_ITEM_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page.");
        if (at == 0) return;
        java.util.Collections.swap(ids, at, at - 1);
        for (int i = 0; i < ids.size(); i++) jdbc.update("update company_list_item set sort_order = ? where id = ? and org_id = ? and sort_order <> ?", (i + 1) * 10, ids.get(i), me.getOrgId(), (i + 1) * 10);
        audit.log("COMPANY_LIST_CHANGED", "organization", me.getOrgId(), "{\"list\":\"" + kind + "\"}");
    }

    /** id null: a new item. nature null: unchanged. picture (a step only): null = unchanged, empty = HYDRA chooses again. */
    @Transactional
    public void save(AppUser me, Kind kind, UUID id, String label, String words, boolean stopped, Nature nature, String picture) {
        open(me.getOrgId(), kind);
        String is = nature == null || kind != Kind.LINE_STEP ? null : nature.name();
        String name = label == null ? "" : label.trim().replaceAll("\\s+", " "), w = words == null || words.isBlank() ? null : words.trim();
        if (name.length() < 2 || name.length() > 80) throw new BadRequestException("LIST_LABEL_INVALID", "Le nom a de 2 à 80 caractères.");
        String pic = picture == null || !STEPS.contains(kind) ? null : picture.trim();
        if (pic != null && !pic.isEmpty() && !StepPictures.KNOWN.contains(pic)) throw new BadRequestException("LIST_PICTURE", "Choisissez une image de la liste.");
        if (w != null && w.length() > 300) throw new BadRequestException("LIST_WORDS_TOO_LONG", "Les mots ont 300 caractères au plus.");
        if (stopped && kind == Kind.PROBLEM_KIND && active(me.getOrgId(), kind).stream().allMatch(i -> i.id().equals(id)))
            throw new BusinessRuleException("LIST_LAST_ITEM", "Gardez au moins une sorte : sans elle, personne ne peut signaler un problème.");
        try {
            if (id == null) {
                jdbc.update("insert into company_list_item (org_id, list, label, words, sort_order, created_by, nature, picture) values (?, ?, ?, ?, 1000, ?, ?, nullif(?, ''))", me.getOrgId(), kind.name(), name, w, me.getId(), is, pic);
            } else if (jdbc.update("""
                    update company_list_item set label = ?, words = ?, stopped_at = case when ? then coalesce(stopped_at, now()) end, nature = coalesce(?, nature), picture = nullif(coalesce(?, picture), '') where id = ? and org_id = ? and list = ?
                    """, name, w, stopped, is, pic, id, me.getOrgId(), kind.name()) == 0) {
                throw new ResourceNotFoundException("LIST_ITEM_NOT_FOUND", "Cette ligne n'existe plus : rechargez la page.");
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("LIST_LABEL_TAKEN", "« " + name + " » est déjà dans la liste.");
        }
        audit.log("COMPANY_LIST_CHANGED", "organization", me.getOrgId(), "{\"list\":\"" + kind + "\"}");
    }

    private static List<Item> firstDay(Kind kind) {
        return switch (kind) { case TEST -> TESTS; case CLAUSE -> CLAUSES; case LOSS_CAUSE -> LOSS_CAUSES; case EXTRA_CAUSE -> EXTRA_CAUSES; case BRAND_REASON -> BRAND_REASONS; case WEEK_CAUSE -> WEEK_CAUSES; case LINE_STEP -> LINE_STEPS;
            case JUMP_REASON -> JUMP_REASONS; case PROBLEM_KIND -> PROBLEM_KINDS; case SPECIAL_KIND -> SPECIAL_KINDS; case TANK_STEP -> TANK_STEPS; case STATION_STEP -> STATION_STEPS; case OTHER_STEP -> OTHER_STEPS; };
    }

    private static Item first(String label, String words) {
        return new Item(null, label, words, false, nature(null, label), null, null);
    }

    private static Item coded(String code, String label) { return new Item(null, label, null, false, null, code, null); }

    /** The first word of a kind of problem, or null: a code added by nobody. */
    public static String firstWord(String code) {
        return PROBLEM_KINDS.stream().filter(i -> i.code().equals(code)).map(Item::label).findFirst().orElse(null);
    }
}
