package tn.hydra.market;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.WordMatch;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.market.MarketQuery.Line;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T96 (docs/modules/market/preuves-avant-facturation.md PF3, PF5): the attachement the client signed, with the cumul of each article. It is the reference:
 * a décompte that says something else is told so, before or after it is issued. An issued décompte never changes (MK5): the next one takes the difference.
 */
@Service
public class SignedAttachment {

    public record SignRequest(LocalDate signedOn, String signatory, String inNameOf, String reference, List<DecompteService.Qty> lines) {}

    /** One article whose cumul is not the one signed. */
    public record Difference(String key, String designation, String unit, BigDecimal signed, BigDecimal billed) {}

    public record Paper(UUID id, UUID decompteId, int number, boolean issued, LocalDate signedOn, String signatory, String inNameOf, String reference, UUID documentId,
                        String by, boolean ourName, List<DecompteService.Qty> lines, List<Difference> differences) {}

    /** ours: the names our papers may carry. canWrite: this person may record a paper. */
    public record Page(List<Paper> papers, List<String> ours, boolean canWrite) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;
    private final PaperFiling files;
    private final EventLogService audit;

    public SignedAttachment(JdbcTemplate jdbc, MarketAccess access, MarketQuery query, PaperFiling files, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.files = files;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        List<String> ours = ours(me.getOrgId());
        Map<UUID, Map<String, BigDecimal>> lines = new HashMap<>();
        jdbc.query("""
                select l.signed_id, l.article_key, l.quantity from mkt_signed_line l join mkt_signed s on s.id = l.signed_id join mkt_decompte d on d.id = s.decompte_id
                 where s.org_id = ? and d.market_id = ? and s.cancelled_at is null
                """, rs -> { lines.computeIfAbsent(rs.getObject(1, UUID.class), k -> new HashMap<>()).put(rs.getString(2), rs.getBigDecimal(3)); }, me.getOrgId(), marketId);
        Map<UUID, Cumul> cumuls = cumuls(me, h);
        Map<String, Line> names = names(me, h);
        List<Paper> papers = jdbc.query("""
                select s.id, s.decompte_id, d.number, d.status = 'ISSUED', s.signed_on, s.signatory, s.in_name_of, s.reference, s.document_id, coalesce(u.full_name, u.email)
                  from mkt_signed s join mkt_decompte d on d.id = s.decompte_id and d.archived_at is null join app_user u on u.id = s.created_by
                 where s.org_id = ? and d.market_id = ? and s.cancelled_at is null order by d.number
                """, (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class), decompte = rs.getObject(2, UUID.class);
            Map<String, BigDecimal> signed = lines.getOrDefault(id, Map.of());
            return new Paper(id, decompte, rs.getInt(3), rs.getBoolean(4), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7), rs.getString(8), rs.getObject(9, UUID.class),
                    rs.getString(10), ourName(ours, rs.getString(7)), signed.entrySet().stream().map(e -> new DecompteService.Qty(e.getKey(), e.getValue())).toList(),
                    differences(signed, cumuls.getOrDefault(decompte, Cumul.EMPTY), names));
        }, me.getOrgId(), marketId);
        return new Page(papers, ours, access.has(me, MarketAccess.WRITE) && access.sees(me, h.projectId(), MarketAccess.WRITE));
    }

    /** lines: the cumul of each article as signed; an article left out was signed with zero. */
    @Transactional
    public UUID sign(AppUser me, UUID decompteId, SignRequest r) {
        Header h = access.headerOfDecompte(me, decompteId, MarketAccess.WRITE);
        if (r == null || r.signedOn() == null || r.signedOn().isAfter(LocalDate.now(MarketAccess.TUNIS)) || r.signedOn().getYear() < 2000) {
            throw new BadRequestException("SIGNED_DATE_INVALID", "Indiquez le jour de la signature, pas dans le futur.");
        }
        String who = text(r.signatory(), 120, "Le nom du signataire");
        if (who == null || who.length() < 2) throw new BadRequestException("SIGNED_BY_MISSING", "Écrivez qui a signé pour le client.");
        if (r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("SIGNED_LINES_MISSING", "Recopiez au moins une quantité signée.");
        Map<String, Line> known = names(me, h);
        Map<String, BigDecimal> signed = new HashMap<>();
        for (DecompteService.Qty q : r.lines()) {
            if (q.quantity() == null) continue;
            if (!known.containsKey(q.key())) throw new BadRequestException("MKT_LINE_UNKNOWN", "Article inconnu : rechargez la page.");
            if (q.quantity().signum() < 0 || q.quantity().compareTo(MAX) >= 0 || q.quantity().stripTrailingZeros().scale() > 4 || signed.put(q.key(), q.quantity()) != null) {
                throw new BadRequestException("MKT_QTY_INVALID", "Une quantité signée est positive ou nulle, avec quatre décimales au plus, une fois par article.");
            }
        }
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into mkt_signed (org_id, decompte_id, signed_on, signatory, in_name_of, reference, created_by) values (?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), decompteId, Date.valueOf(r.signedOn()), who, text(r.inNameOf(), 200, "Le nom de l'entreprise"),
                    text(r.reference(), 80, "La référence"), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SIGNED_EXISTS", "Ce décompte a déjà son attachement signé : annulez-le d'abord, avec un motif.");
        }
        signed.forEach((key, q) -> jdbc.update("insert into mkt_signed_line (org_id, signed_id, article_key, quantity) values (?, ?, ?, ?)", me.getOrgId(), id, key, q));
        audit.log("MARKET_ATTACHMENT_SIGNED", "mkt_decompte", decompteId, "{}");
        return id;
    }

    @Transactional
    public void scan(Authentication auth, AppUser me, UUID signedId, MultipartFile file) {
        Header h = headerOfPaper(me, signedId);
        if (Boolean.TRUE.equals(jdbc.queryForObject("select document_id is not null from mkt_signed where id = ?", Boolean.class, signedId))) {
            throw new BusinessRuleException("SCAN_EXISTS", "Cet attachement a déjà son fichier.");
        }
        UUID document = files.file(auth, h.projectId(), "03_EXEC.ATTACHEMENTS", "Attachement signé " + h.reference(), DocType.SITUATION, file);
        jdbc.update("update mkt_signed set document_id = ? where id = ? and org_id = ?", document, signedId, me.getOrgId());
    }

    @Transactional
    public void cancel(AppUser me, UUID signedId, String reason) {
        headerOfPaper(me, signedId);
        String why = text(reason, 300, "Le motif");
        if (why == null || why.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif.");
        jdbc.update("update mkt_signed set cancelled_by = ?, cancelled_at = now(), cancel_reason = ? where id = ?", me.getId(), why, signedId);
        audit.log("MARKET_ATTACHMENT_SIGNATURE_CANCELLED", "mkt_signed", signedId, "{}");
    }

    /** The paper of the open draft of this market, null when there is none. after: the cumul the draft would give. */
    Paper ofDraft(AppUser me, Header h, Map<String, BigDecimal> after, List<Line> lines) {
        Map<String, Line> names = new HashMap<>();
        Map<String, BigDecimal> before = new HashMap<>();
        for (Line l : lines) {
            names.put(l.key(), l);
            before.put(l.key(), l.done());
        }
        return jdbc.query("""
                select s.id, s.decompte_id, d.number, s.signed_on, s.signatory, s.in_name_of, s.reference, s.document_id
                  from mkt_signed s join mkt_decompte d on d.id = s.decompte_id
                 where s.org_id = ? and d.market_id = ? and d.status = 'DRAFT' and d.archived_at is null and s.cancelled_at is null
                """, (rs, n) -> {
            Map<String, BigDecimal> signed = new HashMap<>();
            jdbc.query("select article_key, quantity from mkt_signed_line where signed_id = ?", x -> { signed.put(x.getString(1), x.getBigDecimal(2)); }, rs.getObject(1, UUID.class));
            return new Paper(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getInt(3), false, rs.getDate(4).toLocalDate(), rs.getString(5), rs.getString(6), rs.getString(7),
                    rs.getObject(8, UUID.class), null, ourName(ours(me.getOrgId()), rs.getString(6)), List.of(), differences(signed, new Cumul(before, after), names));
        }, me.getOrgId(), h.id()).stream().findFirst().orElse(null);
    }

    /** Our raison sociale and trade name, and our groupements. */
    private List<String> ours(UUID orgId) {
        return jdbc.queryForList("""
                select x.name from (
                  select raison_sociale as name from company_profile where org_id = ? union select nom_commercial from company_profile where org_id = ?
                  union select nom from groupement where org_id = ? and archived_at is null) x
                 where length(trim(coalesce(x.name, ''))) > 1 order by 1
                """, String.class, orgId, orgId, orgId);
    }

    /** Nothing written, or no name known on our side: nothing to say. */
    private static boolean ourName(List<String> ours, String written) {
        if (written == null || ours.isEmpty()) return true;
        String w = WordMatch.letters(written);
        return ours.stream().map(WordMatch::letters).anyMatch(o -> !o.isEmpty() && (w.equals(o) || w.contains(o)));
    }

    /** before: without this décompte. after: with it. */
    private record Cumul(Map<String, BigDecimal> before, Map<String, BigDecimal> after) {
        static final Cumul EMPTY = new Cumul(Map.of(), Map.of());
    }

    /** An article the paper does not name was not measured this time: its signed cumul is the one before. */
    private static List<Difference> differences(Map<String, BigDecimal> signed, Cumul billed, Map<String, Line> names) {
        List<Difference> out = new ArrayList<>();
        names.forEach((key, l) -> {
            BigDecimal b = billed.after().getOrDefault(key, BigDecimal.ZERO), s = signed.getOrDefault(key, billed.before().getOrDefault(key, BigDecimal.ZERO));
            if (s.compareTo(b) != 0) out.add(new Difference(key, l.designation(), l.unit(), s, b));
        });
        return out;
    }

    /** The cumul of each décompte: its own quantities and those of the ones before. */
    private Map<UUID, Cumul> cumuls(AppUser me, Header h) {
        Map<UUID, Cumul> out = new HashMap<>();
        Map<String, BigDecimal> running = new HashMap<>();
        Map<Integer, List<MarketQuery.Billed>> byNumber = new HashMap<>();
        for (MarketQuery.Billed b : query.billed(me, h.id())) byNumber.computeIfAbsent(b.number(), k -> new ArrayList<>()).add(b);
        for (DecompteRow d : query.decomptes(me, h.id())) {
            Map<String, BigDecimal> before = new HashMap<>(running);
            byNumber.getOrDefault(d.number(), List.of()).forEach(b -> running.merge(b.key(), b.quantity(), BigDecimal::add));
            out.put(d.id(), new Cumul(before, new HashMap<>(running)));
        }
        return out;
    }

    private Map<String, Line> names(AppUser me, Header h) {
        Map<String, Line> out = new java.util.LinkedHashMap<>();
        for (Line l : query.lines(me, h)) out.put(l.key(), l);
        return out;
    }

    private Header headerOfPaper(AppUser me, UUID signedId) {
        UUID decompte = jdbc.queryForList("select decompte_id from mkt_signed where id = ? and org_id = ? and cancelled_at is null", UUID.class, signedId, me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("SIGNED_NOT_FOUND", "Attachement signé introuvable."));
        return access.headerOfDecompte(me, decompte, MarketAccess.WRITE);
    }

    private static String text(String s, int max, String what) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("TEXT_TOO_LONG", what + " a " + max + " caractères au plus.");
        return s.trim();
    }
}
