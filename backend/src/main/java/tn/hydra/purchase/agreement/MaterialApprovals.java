package tn.hydra.purchase.agreement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** T237 (docs/modules/purchase/agrements.md): the material shown to the client, and the answer. Reading follows the orders; writing follows who prepares them. */
@Service
public class MaterialApprovals {

    /** state TO_SEND, WAITING, or the answer. days: how long the client has had it, null = nothing waits. */
    public record Row(UUID id, UUID projectId, String project, UUID itemId, String item, String brand, String reference, LocalDate sentOn, String state, LocalDate answeredOn, String note, Long days, boolean canWrite, int version, boolean hasPaper) {}

    public record Choice(UUID id, String name) {}

    /** writes: the chantiers where this person may add a line. */
    public record Page(List<Row> items, long total, List<Choice> sites, List<Choice> writes) {}

    public record Filter(UUID projectId, String state, String q) {}

    /** id is made by the sender: pressed twice = one line. */
    public record NewLine(UUID id, UUID projectId, UUID itemId, String brand, String reference, LocalDate sentOn, String note) {}

    /** answer null: the client has not answered. */
    public record Change(String brand, String reference, LocalDate sentOn, String answer, LocalDate answeredOn, String note, int version) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final Set<String> ANSWERS = Set.of("ACCEPTED", "NOTED", "REFUSED");
    private static final Map<String, String> WORDS = Map.of("TO_SEND", "À envoyer", "WAITING", "Chez le client", "ACCEPTED", "Accepté", "NOTED", "Accepté avec remarques", "REFUSED", "Refusé");
    private static final String STATE = "case when a.answer is not null then a.answer when a.sent_on is null then 'TO_SEND' else 'WAITING' end";
    private static final String FROM = """
             from material_approval a join project p on p.id = a.project_id join stock_item i on i.id = a.item_id
             where a.org_id = ? and (? or hydra_sees_project(a.project_id, ?, 'PURCHASE_READ')) and (?::uuid is null or a.project_id = ?::uuid)
               and (?::text is null or strpos(lower(i.name || ' ' || coalesce(a.brand, '') || ' ' || coalesce(a.reference, '') || ' ' || p.name), lower(?::text)) > 0)
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PaperFiles papers;

    public MaterialApprovals(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, PaperFiles papers) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.papers = papers;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int rows = Math.clamp(size, 1, 200);
        List<Object> args = args(me, f);
        String where = FROM + state(f, args);
        Long total = jdbc.queryForObject("select count(*)" + where, Long.class, args.toArray());
        return new Page(read(me, where, args, rows, (long) Math.max(page, 0) * rows), total == null ? 0 : total, sites(me, "PURCHASE_READ"), sites(me, "PURCHASE_WRITE"));
    }

    @Transactional(readOnly = true)
    public byte[] excel(AppUser me, Filter f) {
        List<Object> args = args(me, f);
        String where = FROM + state(f, args);
        List<Object[]> out = new ArrayList<>();
        for (Row r : read(me, where, args, 100_000, 0)) out.add(new Object[] {r.project(), r.item(), r.brand(), r.reference(), WORDS.get(r.state()), r.sentOn(), r.answeredOn(), r.note()});
        return ExcelTable.write("Agréments", new String[] {"Chantier", "Matériel", "Marque ou fournisseur", "Dossier", "État", "Envoyé le", "Réponse le", "Remarque"}, out);
    }

    @Transactional
    public void add(AppUser me, NewLine n) {
        if (n == null || n.id() == null || n.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        writer(me, n.projectId());
        if (n.itemId() == null || jdbc.queryForList("select 1 from stock_item where id = ? and org_id = ?", n.itemId(), me.getOrgId()).isEmpty()) throw new BadRequestException("APPROVAL_ITEM", "Choisissez l'article.");
        if (n.sentOn() != null) day(n.sentOn());
        int made = jdbc.update("insert into material_approval (id, org_id, project_id, item_id, brand, reference, sent_on, note, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing",
                n.id(), me.getOrgId(), n.projectId(), n.itemId(), words(n.brand(), 120), words(n.reference(), 60), date(n.sentOn()), words(n.note(), 500), me.getId());
        if (made > 0) audit.log("MATERIAL_APPROVAL_ADDED", "material_approval", n.id(), "{}");
    }

    @Transactional
    public void change(AppUser me, UUID id, Change c) {
        writer(me, project(me, id));
        if (c == null) throw new BadRequestException("APPROVAL_EMPTY", "Rien n'est écrit.");
        if (c.answer() != null) {
            if (!ANSWERS.contains(c.answer())) throw new BadRequestException("APPROVAL_ANSWER", "Réponse inconnue.");
            if (c.sentOn() == null) throw new BadRequestException("APPROVAL_SENT", "Dites d'abord quand le dossier est parti chez le client.");
            if (c.answeredOn() == null) throw new BadRequestException("APPROVAL_DAY", "Dites le jour de la réponse.");
            day(c.answeredOn());
            if (c.answeredOn().isBefore(c.sentOn())) throw new BadRequestException("APPROVAL_ORDER", "La réponse ne peut pas être avant l'envoi.");
            if (!"ACCEPTED".equals(c.answer()) && words(c.note(), 500) == null) throw new BadRequestException("APPROVAL_NOTE", "Écrivez ce que le client a dit.");
        }
        if (c.sentOn() != null) day(c.sentOn());
        int n = jdbc.update("""
                update material_approval set brand = ?, reference = ?, sent_on = ?, answer = ?, answered_on = ?, note = ?, updated_by = ?, updated_at = now(), version = version + 1
                 where id = ? and org_id = ? and version = ?
                """, words(c.brand(), 120), words(c.reference(), 60), date(c.sentOn()), c.answer(), c.answer() == null ? null : date(c.answeredOn()), words(c.note(), 500), me.getId(), id, me.getOrgId(), c.version());
        if (n == 0) throw stale();
        audit.log("MATERIAL_APPROVAL_CHANGED", "material_approval", id, "{\"answer\":" + (c.answer() == null ? "null" : "\"" + c.answer() + "\"") + "}");
    }

    /** T246 (AG7): the paper of the line. A new one takes its place; the old one stays in the documents of the chantier. */
    @Transactional
    public void keepPaper(Authentication auth, UUID id, MultipartFile file) {
        AppUser me = me(auth);
        UUID project = project(me, id);
        writer(me, project);
        String item = jdbc.queryForObject("select i.name from material_approval a join stock_item i on i.id = a.item_id where a.id = ? and a.org_id = ? for no key update of a", String.class, id, me.getOrgId());
        UUID doc = papers.keep(auth, project, "02_TECH.FICHES", "Agrément : " + (item.length() > 180 ? item.substring(0, 180) : item), DocType.AUTRE, file);
        jdbc.update("update material_approval set document_id = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?", doc, me.getId(), id, me.getOrgId());
        audit.log("MATERIAL_APPROVAL_PAPER", "material_approval", id, "{}");
    }

    /** Read with the right of the line. */
    @Transactional(readOnly = true)
    public DownloadFile paper(Authentication auth, UUID id) {
        AppUser me = me(auth);
        return papers.open(me.getOrgId(), jdbc.queryForList("select document_id from material_approval where id = ? and org_id = ? and document_id is not null and (? or hydra_sees_project(project_id, ?, 'PURCHASE_READ'))",
                UUID.class, id, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()).stream().findFirst().orElseThrow(MaterialApprovals::notFound));
    }

    /** An answer of the client is a fact: it is corrected, never removed. */
    @Transactional
    public void remove(AppUser me, UUID id, int version) {
        writer(me, project(me, id));
        if (jdbc.queryForObject("select answer from material_approval where id = ? and org_id = ? for update", String.class, id, me.getOrgId()) != null) {
            throw new BusinessRuleException("APPROVAL_ANSWERED", "Le client a déjà répondu : cette ligne se corrige, elle ne se retire pas.");
        }
        if (jdbc.update("delete from material_approval where id = ? and org_id = ? and version = ?", id, me.getOrgId(), version) == 0) throw stale();
        audit.log("MATERIAL_APPROVAL_REMOVED", "material_approval", id, "{}");
    }

    /** For an order: the items shown to the client of this chantier that are not accepted, each with where it is. An item never shown is not said: HYDRA cannot know that it had to be. */
    @Transactional(readOnly = true)
    public Map<UUID, String> notAccepted(UUID orgId, UUID projectId, Collection<UUID> items) {
        Map<UUID, String> out = new LinkedHashMap<>();
        if (items.isEmpty()) return out;
        jdbc.query("""
                select a.item_id, case when bool_or(a.sent_on is not null and a.answer is null) then 'WAITING' when bool_or(a.sent_on is null) then 'TO_SEND' else 'REFUSED' end
                  from material_approval a where a.org_id = ? and a.project_id = ? and a.item_id = any (?) group by a.item_id having not bool_or(coalesce(a.answer, '') in ('ACCEPTED', 'NOTED'))
                """, rs -> { out.put(rs.getObject(1, UUID.class), WORDS.get(rs.getString(2)).toLowerCase(java.util.Locale.FRENCH)); }, orgId, projectId, items.toArray(new UUID[0]));
        return out;
    }

    private List<Row> read(AppUser me, String where, List<Object> args, int size, long from) {
        List<Object> all = new ArrayList<>(List.of(Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getId()));
        all.addAll(args);
        all.add(size);
        all.add(from);
        LocalDate today = LocalDate.now(TUNIS);
        return jdbc.query("select a.id, a.project_id, p.name, a.item_id, i.name, a.brand, a.reference, a.sent_on, " + STATE + ", a.answered_on, a.note, "
                + "(? or hydra_sees_project(a.project_id, ?, 'PURCHASE_WRITE') and hydra_has_permission(?, 'PURCHASE_WRITE')), a.version, a.document_id is not null" + where
                + " order by array_position(array['WAITING','TO_SEND','REFUSED','NOTED','ACCEPTED'], " + STATE + "), a.sent_on nulls last, i.name, a.id limit ? offset ?", (rs, n) -> {
            LocalDate sent = rs.getObject(8, LocalDate.class);
            String state = rs.getString(9);
            return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getString(7), sent, state,
                    rs.getObject(10, LocalDate.class), rs.getString(11), "WAITING".equals(state) ? ChronoUnit.DAYS.between(sent, today) : null, rs.getBoolean(12), rs.getInt(13), rs.getBoolean(14));
        }, all.toArray());
    }

    private static List<Object> args(AppUser me, Filter f) {
        String q = f.q() == null || f.q().isBlank() ? null : f.q().trim();
        List<Object> out = new ArrayList<>();
        java.util.Collections.addAll(out, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), f.projectId(), f.projectId(), q, q);
        return out;
    }

    private static String state(Filter f, List<Object> args) {
        if (f.state() == null || !WORDS.containsKey(f.state())) return "";
        args.add(f.state());
        return " and " + STATE + " = ?";
    }

    private List<Choice> sites(AppUser me, String perm) {
        return jdbc.query("select id, name from project p where org_id = ? and (? or hydra_sees_project(p.id, ?, ?) and hydra_has_permission(?, ?)) order by name", (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)),
                me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm, me.getId(), perm);
    }

    private UUID project(AppUser me, UUID id) {
        return jdbc.queryForList("select project_id from material_approval where id = ? and org_id = ?", UUID.class, id, me.getOrgId()).stream().findFirst().orElseThrow(MaterialApprovals::notFound);
    }

    private void writer(AppUser me, UUID projectId) {
        if (sites(me, "PURCHASE_WRITE").stream().noneMatch(s -> s.id().equals(projectId))) throw notFound();
    }

    private static void day(LocalDate d) {
        if (d.isAfter(LocalDate.now(TUNIS)) || d.getYear() < 2000) throw new BadRequestException("APPROVAL_DATE", "Vérifiez cette date : elle ne peut pas être dans le futur.");
    }

    private static Date date(LocalDate d) { return d == null ? null : Date.valueOf(d); }

    private static String words(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : " + max + " lettres au plus.");
        return t;
    }

    private static BusinessRuleException stale() { return new BusinessRuleException("APPROVAL_CHANGED", "Quelqu'un vient de changer cette ligne : rechargez la page."); }

    private static ResourceNotFoundException notFound() { return new ResourceNotFoundException("APPROVAL_NOT_FOUND", "Chantier ou agrément introuvable."); }
}
