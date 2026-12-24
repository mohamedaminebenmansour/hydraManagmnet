package tn.hydra.market.extra;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.extra.ExtraRules.State;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T122 (TP1 to TP7): the site writes down a work that is not in the contract; the office gives its price or says it will not be asked. It writes no money. */
@Service
public class ExtraService {

    /** id: chosen by the screen, so a record sent twice by a bad network is one record. askedBy null: nobody asked, it was found on the site. sure: the person saw the same work of that day and says it is another one. */
    public record NewExtra(UUID id, UUID projectId, LocalDate day, UUID causeId, String what, String place, UUID articleId, BigDecimal quantity, String unit, String askedBy, String orderRef,
                           UUID partyId, String note, Boolean sure, Integer version) {}

    static final int MAX_FILES = 5, MAX_IN_ALL = 20;
    private static final BigDecimal BIG = new BigDecimal("1000000000");
    private static final Set<State> OPEN = Set.of(State.TO_PRICE, State.TO_ASK);

    private final JdbcTemplate jdbc;
    private final ExtraQuery query;
    private final ExtraSettings settings;
    private final CompanyLists lists;
    private final PaperFiles papers;
    private final EventLogService audit;

    public ExtraService(JdbcTemplate jdbc, ExtraQuery query, ExtraSettings settings, CompanyLists lists, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.settings = settings;
        this.lists = lists;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public UUID create(Authentication auth, AppUser me, NewExtra e, List<MultipartFile> photos) {
        if (e == null || e.id() == null || e.projectId() == null) throw new BadRequestException("EXTRA_PROJECT", "Choisissez le chantier.");
        if (query.projects(me).stream().noneMatch(p -> p.id().equals(e.projectId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 134))", e.projectId().toString());
        if (!jdbc.queryForList("select 1 from extra_work where id = ? and org_id = ? and created_by = ?", e.id(), me.getOrgId(), me.getId()).isEmpty()) return e.id();
        check(me, e);
        List<MultipartFile> files = photos == null ? List.of() : photos;
        if (files.size() > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " photos au maximum.");
        if (files.isEmpty() && settings.of(me.getOrgId()).needPhoto()) throw new BusinessRuleException("EXTRA_PHOTO_REQUIRED", "Ajoutez une photo : demain le travail sera peut-être caché, et le client demandera une preuve.");
        if (!Boolean.TRUE.equals(e.sure())) twin(me, e);
        jdbc.update("insert into extra_work (id, org_id, project_id, day, cause_id, what, place, article_id, quantity, unit, asked_by, order_ref, party_id, note, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                e.id(), me.getOrgId(), e.projectId(), e.day(), e.causeId(), e.what().trim(), blank(e.place()), e.articleId(), e.quantity(), e.unit().trim(), blank(e.askedBy()), blank(e.orderRef()), e.partyId(), blank(e.note()), me.getId());
        for (MultipartFile f : files) keep(auth, me, e.id(), e.projectId(), "Travail en plus", DocType.PHOTO, f);
        audit.log("EXTRA_NOTED", "extra_work", e.id(), "{\"files\":" + files.size() + "}");
        return e.id();
    }

    /** A mistake is corrected until the client is asked. The history keeps what was written first. */
    @Transactional
    public void change(AppUser me, UUID id, NewExtra e) {
        ExtraQuery.Row r = open(me, id, false);
        NewExtra same = new NewExtra(id, r.projectId(), e.day(), e.causeId(), e.what(), e.place(), e.articleId(), e.quantity(), e.unit(), e.askedBy(), e.orderRef(), e.partyId(), e.note(), true, e.version());
        check(me, same);
        saved(jdbc.update("""
                update extra_work set day = ?, cause_id = ?, what = ?, place = ?, article_id = ?, quantity = ?, unit = ?, asked_by = ?, order_ref = ?, party_id = ?, note = ?,
                       version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and claim_id is null and cancelled_at is null
                """, e.day(), e.causeId(), e.what().trim(), blank(e.place()), e.articleId(), e.quantity(), e.unit().trim(), blank(e.askedBy()), blank(e.orderRef()), e.partyId(), blank(e.note()), me.getId(), id, me.getOrgId(), e.version()));
        audit.log("EXTRA_CHANGED", "extra_work", id, "{}");
    }

    /** The photo of the next day, or the written order that arrives later: also after the request left. */
    @Transactional
    public void addFile(Authentication auth, AppUser me, UUID id, String orderRef, MultipartFile f) {
        ExtraQuery.Row r = seen(me, id, false);
        if (r.state() == State.CANCELLED) throw new BusinessRuleException("EXTRA_STATE", "Ce travail est annulé.");
        if (r.files().size() >= MAX_IN_ALL) throw new BusinessRuleException("EXTRA_FILES", "Ce travail a déjà " + MAX_IN_ALL + " fichiers.");
        String ref = text(orderRef, 80, "Le numéro de l'ordre");
        keep(auth, me, id, r.projectId(), ref == null ? "Travail en plus" : "Ordre du client pour un travail en plus", ref == null ? DocType.PHOTO : DocType.AUTRE, f);
        if (ref != null) jdbc.update("update extra_work set order_ref = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?", ref, me.getId(), id, me.getOrgId());
        audit.log("EXTRA_FILE_ADDED", "extra_work", id, "{}");
    }

    /** price null: the price of the article again. */
    @Transactional
    public void price(AppUser me, UUID id, BigDecimal price, Integer version) {
        open(me, id, true);
        if (!query.seesPrices(me)) throw new AccessDeniedException("Price: " + id);
        if (price != null && (price.signum() <= 0 || price.compareTo(BIG) > 0 || price.stripTrailingZeros().scale() > 3)) throw new BadRequestException("EXTRA_PRICE", "Le prix est plus grand que zéro, 3 décimales au plus.");
        saved(jdbc.update("update extra_work set price = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and claim_id is null", price, me.getId(), id, me.getOrgId(), version));
        audit.log("EXTRA_PRICED", "extra_work", id, "{}");
    }

    /** reason null: the company changes its mind and asks again. */
    @Transactional
    public void drop(AppUser me, UUID id, String reason, Integer version) {
        ExtraQuery.Row r = seen(me, id, true);
        if (reason != null && !OPEN.contains(r.state())) throw state(r);
        if (reason == null && (r.state() != State.DROPPED || r.claimId() != null)) throw state(r);
        saved(jdbc.update("update extra_work set drop_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and claim_id is null and cancelled_at is null",
                reason == null ? null : why(reason), me.getId(), id, me.getOrgId(), version));
        audit.log(reason == null ? "EXTRA_TAKEN_BACK" : "EXTRA_DROPPED", "extra_work", id, "{}");
    }

    /** Written by mistake: the author, or who follows the market. Never erased. */
    @Transactional
    public void cancel(AppUser me, UUID id, String reason, Integer version) {
        ExtraQuery.Row r = open(me, id, false);
        if (!r.canFollow() && jdbc.queryForList("select 1 from extra_work where id = ? and created_by = ?", id, me.getId()).isEmpty()) {
            throw new BusinessRuleException("EXTRA_NOT_YOURS", "Seule la personne qui l'a noté, ou le responsable du marché, peut l'annuler.");
        }
        saved(jdbc.update("update extra_work set cancelled_at = now(), cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and claim_id is null and cancelled_at is null",
                why(reason), me.getId(), id, me.getOrgId(), version));
        audit.log("EXTRA_CANCELLED", "extra_work", id, "{}");
    }

    // ---- Checks ----

    private void check(AppUser me, NewExtra e) {
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        if (e.day() == null || e.day().isAfter(today)) throw new BadRequestException("EXTRA_DAY", "Dites le jour du travail. Il ne peut pas être dans le futur.");
        if (e.day().isBefore(today.minusYears(3))) throw new BadRequestException("EXTRA_DAY", "Vérifiez l'année.");
        if (e.causeId() == null || lists.read(me.getOrgId(), CompanyLists.Kind.EXTRA_CAUSE).stream().noneMatch(c -> e.causeId().equals(c.id()))) throw new BadRequestException("EXTRA_CAUSE", "Choisissez pourquoi ce travail n'était pas prévu.");
        String what = text(e.what(), 300, "Le travail");
        if (what == null || what.length() < 3) throw new BadRequestException("EXTRA_WHAT", "Dites quel travail, en quelques mots.");
        if (e.quantity() == null || e.quantity().signum() <= 0 || e.quantity().compareTo(BIG) > 0 || e.quantity().stripTrailingZeros().scale() > 3) throw new BadRequestException("EXTRA_QUANTITY", "La quantité est plus grande que zéro, 3 décimales au plus.");
        if (text(e.unit(), 20, "L'unité") == null) throw new BadRequestException("EXTRA_UNIT", "Dites l'unité : ml, m3, heure…");
        String who = text(e.askedBy(), 80, "Le nom");
        if (who != null && who.length() < 2) throw new BadRequestException("EXTRA_WHO", "Écrivez le nom de la personne qui a demandé.");
        text(e.place(), 120, "Le lieu");
        text(e.orderRef(), 80, "Le numéro de l'ordre");
        text(e.note(), 500, "La note");
        ExtraQuery.Start start = query.start(me, e.projectId());
        if (e.articleId() != null && start.articles().stream().noneMatch(a -> a.id().equals(e.articleId()))) throw new BadRequestException("EXTRA_ARTICLE", "Cet article n'est pas dans le bordereau actif du chantier, ou il est arrêté.");
        if (e.partyId() != null && start.teams().stream().noneMatch(t -> t.id().equals(e.partyId()))) throw new BadRequestException("EXTRA_TEAM", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
    }

    /** TP3: two people of one site often write the same work. */
    private void twin(AppUser me, NewExtra e) {
        record Noted(String what, BigDecimal quantity, String unit, String who, boolean sameArticle) {}
        List<Noted> same = jdbc.query("""
                select e.what, e.quantity, e.unit, coalesce(u.full_name, u.email), e.article_id = ? and e.quantity = ? from extra_work e join app_user u on u.id = e.created_by
                 where e.org_id = ? and e.project_id = ? and e.day = ? and e.cancelled_at is null order by e.created_at
                """, (rs, n) -> new Noted(rs.getString(1), rs.getBigDecimal(2), rs.getString(3), rs.getString(4), rs.getBoolean(5)), e.articleId(), e.quantity(), me.getOrgId(), e.projectId(), e.day())
                .stream().filter(x -> x.sameArticle() || ExtraRules.sameWords(x.what(), e.what())).toList();
        if (!same.isEmpty()) throw new BusinessRuleException("EXTRA_TWIN", "Déjà noté ce jour-là par " + same.getFirst().who() + " : « " + same.getFirst().what() + " », "
                + same.getFirst().quantity().stripTrailingZeros().toPlainString().replace('.', ',') + " " + same.getFirst().unit() + ". Si c'est un autre travail, confirmez.");
    }

    private ExtraQuery.Row seen(AppUser me, UUID id, boolean follow) {
        jdbc.queryForList("select id from extra_work where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        ExtraQuery.Row r = query.one(me, id);
        if (follow ? !r.canFollow() : !r.canWrite() && !r.canFollow()) throw new AccessDeniedException("Extra: " + id);
        return r;
    }

    private ExtraQuery.Row open(AppUser me, UUID id, boolean follow) {
        ExtraQuery.Row r = seen(me, id, follow);
        if (!OPEN.contains(r.state())) throw state(r);
        return r;
    }

    private static BusinessRuleException state(ExtraQuery.Row r) {
        return new BusinessRuleException("EXTRA_STATE", "Ce travail est « " + ExtraRules.word(r.state()) + " » : ce changement n'est plus possible." + (r.claimId() == null ? "" : " Annulez d'abord la demande au client."));
    }

    private void keep(Authentication auth, AppUser me, UUID id, UUID project, String title, DocType type, MultipartFile f) {
        UUID doc = papers.keep(auth, project, type == DocType.PHOTO ? "03_EXEC.PHOTOS" : "01_ADMIN.OS", title, type, f);
        jdbc.update("insert into extra_work_file (document_id, extra_id, org_id, created_by) values (?, ?, ?, ?)", doc, id, me.getOrgId(), me.getId());
    }

    private static String why(String s) {
        String t = text(s, 300, "La raison");
        if (t == null || t.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi, en quelques mots.");
        return t;
    }

    private static String text(String s, int max, String name) {
        String t = blank(s);
        if (t != null && t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", name + " : " + max + " caractères au plus.");
        return t;
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static void saved(int rows) {
        if (rows == 0) throw new BusinessRuleException("EXTRA_OLD_VERSION", "Une autre personne vient de changer ce travail. Rechargez la page, puis recommencez.");
    }
}
