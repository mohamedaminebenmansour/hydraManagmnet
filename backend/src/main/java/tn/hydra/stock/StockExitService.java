package tn.hydra.stock;

import jakarta.persistence.EntityManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * T117 (docs/modules/stock/sortie.md SX1 to SX8): one exit of the store, with its article, who received it, and for a loss the cause and a photo.
 * Each line is a move of the ledger, written by {@link StockService#postMove} with all its rules; everything is written, or nothing.
 */
@Service
public class StockExitService {

    public record NewLine(UUID itemId, BigDecimal quantity) {}

    /** projectId: needed for the central store only. wholeSite: the person said « tout le chantier », so articleId is empty on purpose. partyId: a subcontractor of the chantier. */
    public record NewExit(UUID id, String kind, UUID locationId, UUID projectId, LocalDate day, List<NewLine> lines, UUID articleId, Boolean wholeSite, UUID partyId,
                          String receiver, UUID causeId, String note) {}

    static final int MAX_PHOTOS = 5;
    private static final int MAX_LINES = 40;

    private final JdbcTemplate jdbc;
    private final StockService stock;
    private final StockExitQuery query;
    private final HolderPlaces holders;
    private final CompanyLists lists;
    private final PaperFiles papers;
    private final EventLogService audit;
    private final EntityManager em;

    public StockExitService(JdbcTemplate jdbc, StockService stock, StockExitQuery query, HolderPlaces holders, CompanyLists lists, PaperFiles papers, EventLogService audit, EntityManager em) {
        this.jdbc = jdbc;
        this.stock = stock;
        this.query = query;
        this.holders = holders;
        this.lists = lists;
        this.papers = papers;
        this.audit = audit;
        this.em = em;
    }

    /** The same exit sent twice by a bad network is one exit: its id comes from the screen. */
    @Transactional
    public void post(Authentication auth, NewExit e, List<MultipartFile> photos) {
        AppUser me = query.me(auth);
        List<MultipartFile> files = photos == null ? List.of() : photos;
        if (e == null || e.id() == null || e.locationId() == null) throw new BadRequestException("EXIT_INVALID", "Choisissez le dépôt.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 129))", e.locationId().toString());   // two exits of one store, one after the other
        if (!jdbc.queryForList("select 1 from stock_exit where id = ? and org_id = ? and created_by = ?", e.id(), me.getOrgId(), me.getId()).isEmpty()) return;
        UUID project = query.projectOf(me, e.locationId(), e.projectId());
        boolean loss = "LOSS".equals(e.kind());
        if (!loss && !"WORK".equals(e.kind())) throw new BadRequestException("EXIT_KIND", "Choisissez : pour le travail, ou une perte.");
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), day = e.day() == null ? today : e.day();
        if (day.isAfter(today)) throw new BadRequestException("EXIT_DAY", "Une sortie ne se dit pas à l'avance.");
        checkLines(e.lines());
        if (loss) checkLoss(me, e, files); else checkWork(me, e, project);
        if (files.size() > MAX_PHOTOS) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_PHOTOS + " photos au maximum.");
        if (e.articleId() != null && jdbc.queryForList("select 1 from bordereau_article where org_id = ? and project_id = ? and article_key = ? and not stopped limit 1", me.getOrgId(), project, e.articleId().toString()).isEmpty()) {
            throw new BadRequestException("EXIT_ARTICLE", "Cet article n'est pas dans le bordereau actif du chantier, ou il est arrêté.");
        }
        String note = blank(e.note());
        if (note != null && note.length() > 500) throw new BadRequestException("EXIT_NOTE", "La note a 500 lettres au plus.");
        jdbc.update("""
                insert into stock_exit (id, org_id, project_id, location_id, kind, exit_date, article_id, receiver, cause_id, note, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), me.getOrgId(), project, e.locationId(), e.kind(), day, e.articleId(), loss || e.partyId() != null ? null : blank(e.receiver()), e.causeId(), note, me.getId());
        // EM1: a costly material given to a subcontractor is still ours: it moves into his hands. The rest leaves the stock, as for our own teams.
        UUID hands = loss || e.partyId() == null || e.lines().stream().noneMatch(l -> followed(l.itemId())) ? null : holders.place(me, project, e.partyId());
        List<UUID> moves = e.lines().stream().map(l -> {
            boolean his = hands != null && followed(l.itemId());
            return stock.postMove(auth, new StockService.PostMoveRequest(his ? "TRANSFER" : "OUT", l.quantity(), null, day, e.locationId(), his ? hands : null, l.itemId(), null,
                    loss ? null : e.partyId(), null, note, null, null, null, project)).id();
        }).toList();
        em.flush();
        moves.forEach(m -> jdbc.update("insert into stock_exit_line (move_id, exit_id, org_id) values (?, ?, ?)", m, e.id(), me.getOrgId()));
        for (MultipartFile f : files) {
            UUID doc = papers.keep(auth, project, "03_EXEC.PHOTOS", loss ? "Perte de matériel" : "Sortie de matériel", DocType.PHOTO, f);
            jdbc.update("insert into stock_exit_photo (document_id, exit_id, org_id) values (?, ?, ?)", doc, e.id(), me.getOrgId());
        }
        audit.log("STOCK_EXIT_CREATED", "stock_exit", e.id(), "{\"kind\":\"" + e.kind() + "\",\"lines\":" + moves.size() + "}");
    }

    private boolean followed(UUID itemId) {
        return !jdbc.queryForList("select 1 from stock_item i join item_family f on f.id = i.family_id where i.id = ? and f.to_count", itemId).isEmpty();
    }

    private static void checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > MAX_LINES) throw new BadRequestException("EXIT_LINES", "Ajoutez au moins un matériel (" + MAX_LINES + " au plus).");
        Set<UUID> seen = new HashSet<>();
        for (NewLine l : lines) {
            if (l.itemId() == null || l.quantity() == null || l.quantity().signum() <= 0) throw new BadRequestException("EXIT_QUANTITY", "Chaque matériel a une quantité plus grande que 0.");
            if (l.quantity().stripTrailingZeros().scale() > 3) throw new BadRequestException("EXIT_QUANTITY", "Une quantité a 3 chiffres après la virgule au plus.");
            if (!seen.add(l.itemId())) throw new BadRequestException("EXIT_TWICE", "Un matériel est écrit deux fois. Gardez une seule ligne.");
        }
    }

    private void checkWork(AppUser me, NewExit e, UUID project) {
        if (e.causeId() != null) throw new BadRequestException("EXIT_CAUSE", "Une cause se dit pour une perte.");
        if (e.articleId() == null && !Boolean.TRUE.equals(e.wholeSite())) throw new BadRequestException("EXIT_ARTICLE_REQUIRED", "Dites pour quel article, ou choisissez « Tout le chantier ».");
        String who = blank(e.receiver());
        if (e.partyId() == null && (who == null || who.length() < 2 || who.length() > 80)) throw new BadRequestException("EXIT_RECEIVER", "Écrivez qui a pris le matériel.");
        if (e.partyId() != null && query.teams(me, project).stream().noneMatch(t -> t.id().equals(e.partyId()))) {
            throw new BadRequestException("EXIT_TEAM", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
        }
    }

    private void checkLoss(AppUser me, NewExit e, List<MultipartFile> files) {
        if (e.causeId() == null || lists.active(me.getOrgId(), CompanyLists.Kind.LOSS_CAUSE).stream().noneMatch(c -> e.causeId().equals(c.id()))) {
            throw new BadRequestException("EXIT_CAUSE_REQUIRED", "Choisissez la cause de la perte.");
        }
        if (files.isEmpty()) throw new BusinessRuleException("EXIT_PHOTO_REQUIRED", "Ajoutez une photo de la perte. Pour un vol : le lieu, ou la déclaration.");
    }

    /** « 1200,5 »: a French reader sees « 200.000 » as two hundred thousand. */
    static String number(BigDecimal q) { return q == null || q.signum() == 0 ? "0" : q.stripTrailingZeros().toPlainString().replace('.', ','); }

    static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
