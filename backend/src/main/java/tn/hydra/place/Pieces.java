package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T255, T256 (docs/modules/place/pieces.md): a structure cut into pieces, and the steps finished on each one. Quantities of the plan, never an amount; « coulé » is not « accepté ». */
@Service
public class Pieces {

    static final List<String> STEPS = List.of("STEEL", "FORM", "POUR", "DONE");
    private static final Set<String> KINDS = Set.of("BASE", "WALL", "ROOF", "OTHER"), SHAPES = Set.of("ROUND", "SQUARE", "FREE");

    /** pictured: a photo shows it, even when it is still on the way from the phone (photo null). */
    public record Done(UUID id, String step, LocalDate day, String who, String photo, String why, boolean mine, boolean pictured) {}

    /** below: names of the pieces under this one that are not poured yet. */
    public record Piece(UUID id, String label, String kind, int level, BigDecimal steelKg, BigDecimal formM2, BigDecimal concreteM3, List<Done> steps, List<String> below) {}

    /** kind: which big work it is for the site (T393). */
    public record Structure(UUID id, UUID ouvrageId, String name, String shape, int version, List<Piece> pieces, WorkKind kind) {}

    public record WritePiece(UUID id, String label, String kind, int level, BigDecimal steelKg, BigDecimal formM2, BigDecimal concreteM3) {}

    public record Write(UUID id, UUID ouvrageId, String shape, Integer version, List<WritePiece> pieces) {}

    /** why: asked when the steel has no photo before the pour, or when a piece under this one is not poured. entryId: the entry of the phone that says it, with its photo (T259). */
    public record Finish(UUID id, String step, LocalDate day, String why, UUID entryId) {}

    private record StepRow(UUID piece, Done done) {}

    private record Held(UUID project, UUID plan, Piece piece, String structure) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final PlacePhotos photos;
    private final EventLogService audit;

    public Pieces(JdbcTemplate jdbc, PlaceAccess access, PlacePhotos photos, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.photos = photos;
        this.audit = audit;
    }

    /** The chantier is already checked. */
    List<Structure> of(AppUser me, UUID site) {
        UUID org = me.getOrgId();
        Map<UUID, List<Done>> done = jdbc.query("""
                select s.piece_id, s.id, s.step, s.done_on, coalesce(u.full_name, u.email), s.document_id, s.why, s.created_by = ?,
                       (select m.id from site_media m join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%' where m.org_id = s.org_id and m.entry_id = s.entry_id order by m.created_at limit 1),
                       s.document_id is not null or s.entry_id is not null from pce_step s join pce_piece i on i.id = s.piece_id join pce_plan p on p.id = i.plan_id
                  join app_user u on u.id = s.created_by where s.org_id = ? and p.project_id = ? and s.cancelled_at is null and s.id not in (select hydra_step_away(?)) order by array_position(array['STEEL','FORM','POUR','DONE'], s.step)
                """, (rs, i) -> new StepRow(rs.getObject(1, UUID.class), new Done(rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5), PlacePhotos.url(rs.getObject(6, UUID.class), rs.getObject(9, UUID.class)),
                rs.getString(7), rs.getBoolean(8), rs.getBoolean(10))), me.getId(), org, site, org).stream().collect(Collectors.groupingBy(StepRow::piece, Collectors.mapping(StepRow::done, Collectors.toList())));
        record Row(UUID plan, Piece piece) {}
        Map<UUID, List<Piece>> pieces = jdbc.query("""
                select i.plan_id, i.id, i.label, i.kind, i.level, i.steel_kg, i.form_m2, i.concrete_m3 from pce_piece i join pce_plan p on p.id = i.plan_id where i.org_id = ? and p.project_id = ? order by i.position
                """, (rs, i) -> new Row(rs.getObject(1, UUID.class), new Piece(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                done.getOrDefault(rs.getObject(2, UUID.class), List.of()), List.of())), org, site).stream().collect(Collectors.groupingBy(Row::plan, Collectors.mapping(Row::piece, Collectors.toList())));
        return jdbc.query("select p.id, p.ouvrage_id, o.name, p.shape, p.version, o.type from pce_plan p join ouvrage o on o.id = p.ouvrage_id where p.org_id = ? and p.project_id = ? order by coalesce(o.sort_order, 9999), o.name",
                (rs, i) -> new Structure(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getInt(5), under(pieces.getOrDefault(rs.getObject(1, UUID.class), List.of())), WorkKind.ofType(rs.getString(6))), org, site);
    }

    /** Said by another phone, or by the office, while this one had no network. */
    boolean already(AppUser me, UUID pieceId, String step) { return has(held(me, pieceId).piece(), step); }

    /** « Réservoir — Voile 3 ». */
    String name(AppUser me, UUID site, UUID pieceId) {
        Held h = held(me, pieceId);
        if (!h.project().equals(site)) throw gone();
        return h.structure() + " — " + h.piece().label();
    }

    /** PC5: only the level just under counts: under it, somebody already answered. */
    static List<Piece> under(List<Piece> all) {
        return all.stream().map(p -> {
            int next = all.stream().mapToInt(Piece::level).filter(l -> l < p.level()).max().orElse(-1);
            List<String> below = all.stream().filter(x -> x.level() == next && !has(x, "POUR")).map(Piece::label).toList();
            return new Piece(p.id(), p.label(), p.kind(), p.level(), p.steelKg(), p.formM2(), p.concreteM3(), p.steps(), below);
        }).toList();
    }

    private static boolean has(Piece p, String step) { return p.steps().stream().anyMatch(s -> s.step().equals(step)); }

    /** Structures of the chantier that are not cut yet. A pipe is a line, not a piece. */
    List<PlaceAccess.Choice> free(AppUser me, UUID site) {
        return jdbc.query("""
                select o.id, o.name from ouvrage o where o.org_id = ? and o.project_id = ? and o.type not in ('CONDUITE', 'BRANCHEMENTS', 'COMMUN') and not exists (select 1 from pce_plan p where p.ouvrage_id = o.id)
                 order by coalesce(o.sort_order, 9999), o.name
                """, (rs, i) -> new PlaceAccess.Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), site);
    }

    // ---- The plan ----

    @Transactional
    public void save(AppUser me, Write w) {
        if (w == null || w.id() == null || w.ouvrageId() == null) throw new BadRequestException("OUVRAGE_REQUIRED", "Choisissez l'ouvrage.");
        if (w.shape() == null || !SHAPES.contains(w.shape())) throw new BadRequestException("PIECE_SHAPE", "Choisissez une forme.");
        List<WritePiece> pieces = w.pieces() == null ? List.of() : w.pieces();
        if (pieces.isEmpty() || pieces.size() > 60) throw new BadRequestException("PIECE_MANY", "De 1 à 60 morceaux.");
        UUID site = jdbc.queryForList("select project_id from ouvrage where id = ? and org_id = ?", UUID.class, w.ouvrageId(), me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("OUVRAGE_NOT_FOUND", "Cet ouvrage n'existe plus : rechargez la page."));
        access.require(me, site, PlaceAccess.PLAN);
        checked(pieces);
        if (w.version() == null) {
            if (jdbc.update("insert into pce_plan (id, org_id, project_id, ouvrage_id, shape, created_by) values (?, ?, ?, ?, ?, ?) on conflict do nothing", w.id(), me.getOrgId(), site, w.ouvrageId(), w.shape(), me.getId()) == 0) {
                if (!jdbc.queryForList("select 1 from pce_plan where id = ? and org_id = ? and ouvrage_id = ?", w.id(), me.getOrgId(), w.ouvrageId()).isEmpty()) return;
                throw new BusinessRuleException("PIECE_PLAN_EXISTS", "Cet ouvrage a déjà ses morceaux : rechargez la page.");
            }
        } else if (jdbc.update("update pce_plan set shape = ?, updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and ouvrage_id = ? and version = ?", w.shape(), me.getId(), w.id(), me.getOrgId(),
                w.ouvrageId(), w.version()) == 0) {
            throw new BusinessRuleException("PIECE_PLAN_CHANGED", "Quelqu'un vient de changer ces morceaux : rechargez la page.");
        }
        List<UUID> old = jdbc.queryForList("select id from pce_piece where plan_id = ? and org_id = ?", UUID.class, w.id(), me.getOrgId()), kept = pieces.stream().map(WritePiece::id).toList();
        for (UUID id : old) {
            if (kept.contains(id)) continue;
            if (!jdbc.queryForList("select 1 from pce_step where piece_id = ? and org_id = ? and cancelled_at is null limit 1", id, me.getOrgId()).isEmpty()) {
                throw new BusinessRuleException("PIECE_USED", "Un morceau qui a déjà une étape terminée ne se retire pas.");
            }
            if (!jdbc.queryForList("select 1 from pce_step where piece_id = ? and org_id = ? union all select 1 from plc_problem where piece_id = ? and org_id = ? union all select 1 from lin_special where piece_id = ? and org_id = ? limit 1",
                    id, me.getOrgId(), id, me.getOrgId(), id, me.getOrgId()).isEmpty()) {
                throw new BusinessRuleException("PIECE_USED", "Un morceau qui a un problème, un endroit difficile ou une étape retirée garde son histoire : il ne se retire pas.");
            }
            jdbc.update("delete from pce_piece where id = ? and org_id = ?", id, me.getOrgId());
        }
        for (int i = 0; i < pieces.size(); i++) put(me, w.id(), pieces.get(i), i + 1, old.contains(pieces.get(i).id()));
        audit.log("PIECES_PLANNED", "pce_plan", w.id(), "{\"pieces\":" + pieces.size() + "}");
    }

    private void put(AppUser me, UUID plan, WritePiece p, int position, boolean there) {
        String label = PlaceAccess.words(p.label(), 60);
        if (there) jdbc.update("update pce_piece set position = ?, label = ?, kind = ?, level = ?, steel_kg = ?, form_m2 = ?, concrete_m3 = ? where id = ? and org_id = ? and plan_id = ?", position, label, p.kind(), p.level(), p.steelKg(),
                p.formM2(), p.concreteM3(), p.id(), me.getOrgId(), plan);
        else jdbc.update("insert into pce_piece (id, org_id, plan_id, position, label, kind, level, steel_kg, form_m2, concrete_m3) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", p.id(), me.getOrgId(), plan, position, label, p.kind(), p.level(),
                p.steelKg(), p.formM2(), p.concreteM3());
    }

    private static void checked(List<WritePiece> pieces) {
        Set<String> names = new HashSet<>();
        Set<UUID> ids = new HashSet<>();
        for (WritePiece p : pieces) {
            String label = PlaceAccess.words(p.label(), 60);
            if (p.id() == null || !ids.add(p.id()) || label == null) throw new BadRequestException("PIECE_NAME", "Chaque morceau a un nom.");
            if (!names.add(label.toLowerCase(Locale.ROOT))) throw new BadRequestException("PIECE_NAME", "Deux morceaux s'appellent « " + label + " ».");
            if (p.kind() == null || !KINDS.contains(p.kind()) || p.level() < 0 || p.level() > 20) throw new BadRequestException("PIECE_KIND", "« " + label + " » : choisissez radier, voile, couverture ou autre.");
            for (BigDecimal q : new BigDecimal[] {p.steelKg(), p.formM2(), p.concreteM3()}) {
                if (q != null && (q.signum() < 0 || q.doubleValue() > 9_999_999)) throw new BadRequestException("PIECE_QUANTITY", "« " + label + " » : une quantité est zéro ou plus.");
            }
        }
    }

    // ---- The work ----

    @Transactional
    public void finish(Authentication auth, AppUser me, UUID pieceId, Finish f, MultipartFile photo) { finish(auth, me, pieceId, f, photo, null); }

    /** unsaid: the reason written when one is missing and the person cannot be asked any more: it was said without network (HL5). Null: the reason is asked. */
    void finish(Authentication auth, AppUser me, UUID pieceId, Finish f, MultipartFile photo, String unsaid) {
        if (f == null || f.id() == null || f.step() == null || !STEPS.contains(f.step())) throw new BadRequestException("PIECE_STEP", "Choisissez l'étape terminée.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "pce_piece:" + pieceId);
        Held h = held(me, pieceId);
        access.require(me, h.project(), PlaceAccess.SAY);
        if (h.piece().steps().stream().anyMatch(s -> s.id().equals(f.id()))) return;
        if (has(h.piece(), f.step())) throw new BusinessRuleException("PIECE_STEP_DONE", "Cette étape est déjà notée sur « " + h.piece().label() + " ».");
        if ("DONE".equals(f.step()) && !has(h.piece(), "POUR")) throw new BusinessRuleException("PIECE_NOT_POURED", "« " + h.piece().label() + " » n'est pas encore coulé.");
        LocalDate day = PlaceAccess.day(f.day());
        String why = PlaceAccess.words(f.why(), 200);
        if ("POUR".equals(f.step()) && (why == null || why.length() < 3)) {
            if (unsaid != null) {
                if (!h.piece().below().isEmpty() || h.piece().steps().stream().noneMatch(s -> s.step().equals("STEEL") && s.pictured())) why = unsaid;
            } else if (!h.piece().below().isEmpty()) throw new BusinessRuleException("PIECE_BELOW", "Pas encore coulé dessous : " + String.join(", ", h.piece().below().stream().limit(3).toList()) + ". Dites pourquoi, ou vérifiez le morceau.");
            if (unsaid == null && h.piece().steps().stream().noneMatch(s -> s.step().equals("STEEL") && s.pictured())) {
                throw new BusinessRuleException("PIECE_NO_STEEL_PHOTO", "Aucune photo du ferraillage : après le béton, personne ne pourra plus le voir. Retirez « Ferraillage fini » et dites-le de nouveau avec la photo, ou écrivez pourquoi il n'y en a pas.");
            }
        }
        if (f.entryId() != null && jdbc.queryForList("select 1 from site_entry where id = ? and org_id = ? and project_id = ? and kind = 'WORK' and status <> 'REFUSED'", f.entryId(), me.getOrgId(), h.project()).isEmpty()) {
            throw new BadRequestException("ENTRY_NOT_FOUND", "Cette photo n'est pas sur ce chantier.");
        }
        UUID document = photos.keep(auth, h.project(), h.structure() + " — " + h.piece().label() + ", " + word(f.step()), photo);
        jdbc.queryForList("select id from pce_step where piece_id = ? and step = ? and org_id = ? and cancelled_at is null", UUID.class, pieceId, f.step(), me.getOrgId()).forEach(old -> takeBack(me, old, f.step()));   // refused by the office: this one takes its place
        jdbc.update("insert into pce_step (id, org_id, piece_id, step, done_on, document_id, why, created_by, entry_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?)", f.id(), me.getOrgId(), pieceId, f.step(), Date.valueOf(day), document,
                why == null || why.length() < 3 ? null : why, me.getId(), f.entryId());
        audit.log("PIECE_STEP_DONE", "pce_step", f.id(), "{\"step\":\"" + f.step() + "\"}");
    }

    /** A correction has come: what the entries before it said is no longer there, whatever stands on it. placed: the correction says a place too, so the piece that the office gave to the old photo goes as well. */
    void replace(AppUser me, UUID corrected, boolean placed) {
        record Old(UUID id, String step) {}
        jdbc.query("""
                with recursive up as (select ?::uuid as id union select e.corrects_id from up join site_entry e on e.id = up.id where e.corrects_id is not null)
                select s.id, s.step from pce_step s where s.org_id = ? and s.cancelled_at is null and (s.id in (select id from up) and s.created_by = ? or ? and s.entry_id in (select id from up))
                """, (rs, i) -> new Old(rs.getObject(1, UUID.class), rs.getString(2)), corrected, me.getOrgId(), me.getId(), placed).forEach(o -> takeBack(me, o.id(), o.step()));
    }

    @Transactional
    public void cancel(AppUser me, UUID id) {
        UUID pieceId = jdbc.queryForList("select piece_id from pce_step where id = ? and org_id = ? and cancelled_at is null", UUID.class, id, me.getOrgId()).stream().findFirst().orElseThrow(Pieces::gone);
        Held h = held(me, pieceId);
        Done d = h.piece().steps().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow(Pieces::gone);
        if (!d.mine() && !access.may(me, h.project(), PlaceAccess.PLAN)) throw new AccessDeniedException("Taken back by who said it, or by who checks the chantier");
        if ("POUR".equals(d.step()) && has(h.piece(), "DONE")) throw new BusinessRuleException("PIECE_FINISHED", "Ce morceau est noté « fini » : retirez d'abord cette étape.");
        takeBack(me, id, d.step());
    }

    private void takeBack(AppUser me, UUID id, String step) {
        jdbc.update("update pce_step set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ? and cancelled_at is null", me.getId(), id, me.getOrgId());
        audit.log("PIECE_STEP_CANCELLED", "pce_step", id, "{\"step\":\"" + step + "\"}");
    }

    private Held held(AppUser me, UUID pieceId) {
        record Row(UUID project, UUID plan) {}
        Row r = jdbc.query("select p.project_id, p.id from pce_piece i join pce_plan p on p.id = i.plan_id where i.id = ? and i.org_id = ? and hydra_sees_project(p.project_id, ?, 'SITE_DAY_READ')",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), pieceId, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(Pieces::gone);
        Structure s = of(me, r.project()).stream().filter(x -> x.id().equals(r.plan())).findFirst().orElseThrow(Pieces::gone);
        return new Held(r.project(), r.plan(), s.pieces().stream().filter(p -> p.id().equals(pieceId)).findFirst().orElseThrow(Pieces::gone), s.name());
    }

    static String word(String step) { return switch (step) { case "STEEL" -> "ferraillage"; case "FORM" -> "coffrage"; case "POUR" -> "béton coulé"; default -> "fini"; }; }

    private static ResourceNotFoundException gone() { return new ResourceNotFoundException("PIECE_NOT_FOUND", "Ce morceau n'existe plus : rechargez la page."); }
}
