package tn.hydra.letter.dated;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.AccessDeniedException;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T238 (docs/modules/letter/papiers.md): the papers that end on a day, in one list. The cautions and the guarantees are read where they live, with their own rights. */
@Service
public class DatedPapers {

    /** source OWN: written here. CAUTION, GUARANTEE: read from the market or the contract, targetId opens it. days: before the end, negative = ended. state ENDED, SOON or FINE. */
    public record Row(UUID id, String source, UUID targetId, UUID projectId, String project, String kind, String who, String reference, LocalDate endsOn, int remindDays, String note, long days, String state,
                      boolean canWrite, int version, boolean hasPaper) {}

    public record Choice(UUID id, String name) {}

    /** writes: the chantiers where this person may add a paper. canAdd: this person may also add a paper of the company. names: the suppliers and the subcontractors, for who writes: a paper with one of these names is said before this one is paid (T410). */
    public record Page(List<Row> items, long total, long ended, long soon, List<Choice> sites, List<Choice> writes, boolean canAdd, List<String> names) {}

    public record Filter(UUID projectId, String kind, String state, String q) {}

    /** id is made by the sender: pressed twice = one paper. */
    public record Write(UUID id, UUID projectId, String kind, String who, String reference, LocalDate endsOn, Integer remindDays, String note, int version) {}

    public record Todo(long count, long late, LocalDate oldest) {}

    static final Map<String, String> KINDS = Map.of("INSURANCE", "Assurance", "TAX", "Attestation fiscale", "SOCIAL", "Attestation CNSS", "APPROVAL", "Agrément de l'entreprise", "MACHINE", "Visite d'un engin",
            "PERMIT", "Autorisation", "OTHER", "Autre papier", "CAUTION", "Caution bancaire", "GUARANTEE", "Garantie d'un sous-traitant");
    private static final Map<String, String> STATES = Map.of("ENDED", "Fini", "SOON", "Finit bientôt", "FINE", "Bon");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int REMIND = 30;

    /** Every paper this person may read. Arguments: owner, user, today, company (who()). A chantier closed or not, a paper that ends is said. */
    private static final String ALL = """
            with me as materialized (select ? as owner, ?::uuid as id, ?::date as today, ?::uuid as org),
            may as materialized (select me.*, me.owner or hydra_has_permission(me.id, 'LETTER_WRITE') as writes, me.owner or hydra_has_permission(me.id, 'MARKET_READ') as markets,
                                        me.owner or hydra_has_permission(me.id, 'SUBCONTRACT_READ') as subs from me),
            -- VI-6: the right is the one of the chantier: asked once for each, never once per paper
            sites as materialized (select r.id, may.owner or hydra_sees_project(r.id, may.id, 'LETTER_READ') as reads, may.owner or may.writes and hydra_sees_project(r.id, may.id, 'LETTER_WRITE') as writes
                                     from project r cross join may where r.org_id = may.org),
            papers as (
              select d.id, 'OWN' as source, null::uuid as target, d.project_id, d.kind, d.who, d.reference, d.ends_on, d.remind_days::int as remind_days, d.note, d.version,
                     may.writes and (d.project_id is null or o.writes) as can_write, d.document_id is not null as has_paper
                from dated_paper d cross join may left join sites o on o.id = d.project_id where d.org_id = may.org and d.closed_at is null and (d.project_id is null or o.reads)
              union all
              select c.id, 'CAUTION', m.id, m.project_id, 'CAUTION', coalesce(c.bank, 'Banque non saisie'), c.reference, c.expected_on, 30, 'Mainlevée attendue ce jour', c.version, false, false
                from mkt_caution c join mkt_market m on m.id = c.market_id cross join may
               where may.markets and c.org_id = may.org and c.released_on is null and c.expected_on is not null and (may.owner or hydra_sees_project(m.project_id, may.id, 'MARKET_READ'))
              union all
              select g.id, 'GUARANTEE', s.id, s.project_id, 'GUARANTEE', y.name, s.reference, g.until, 30, null, g.version, false, false
                from sub_guarantee g join sub_contract s on s.id = g.contract_id join party y on y.id = s.party_id cross join may
               where may.subs and g.org_id = may.org and g.answer = 'GIVEN' and g.until is not null and s.archived_at is null and (may.owner or hydra_sees_project(s.project_id, may.id, 'SUBCONTRACT_READ'))
            ), seen as (
              select x.*, p.name as project, x.ends_on - may.today as days, case when x.ends_on < may.today then 'ENDED' when x.ends_on - may.today <= x.remind_days then 'SOON' else 'FINE' end as state
                from papers x cross join may left join project p on p.id = x.project_id
            )
            """;
    private static final String WHERE = """
             where (?::uuid is null or project_id = ?::uuid) and (?::text is null or kind = ?::text)
               and (?::text is null or strpos(lower(who || ' ' || coalesce(reference, '') || ' ' || coalesce(project, '') || ' ' || coalesce(note, '')), lower(?::text)) > 0)
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PaperFiles files;

    public DatedPapers(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, PaperFiles files) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.files = files;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int rows = Math.clamp(size, 1, 200);
        List<Object> args = args(me, f);
        long[] n = jdbc.queryForObject(ALL + "select count(*), count(*) filter (where state = 'ENDED'), count(*) filter (where state = 'SOON') from seen" + WHERE,
                (rs, i) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)}, args.toArray());
        String state = f.state() != null && STATES.containsKey(f.state()) ? f.state() : null;
        long total = state == null ? n[0] : "ENDED".equals(state) ? n[1] : "SOON".equals(state) ? n[2] : n[0] - n[1] - n[2];
        return new Page(read(args, state, rows, (long) Math.max(page, 0) * rows), total, n[1], n[2], sites(me, "LETTER_READ"), sites(me, "LETTER_WRITE"), writes(me), names(me));
    }

    private List<String> names(AppUser me) {
        return writes(me) ? jdbc.queryForList("select distinct trim(name) from party where org_id = ? and merged_into is null and active and (type in ('SUB', 'SUPPLIER') or is_sub or is_supplier) order by 1", String.class, me.getOrgId()) : List.of();
    }

    @Transactional(readOnly = true)
    public byte[] excel(AppUser me, Filter f) {
        List<Object[]> out = new ArrayList<>();
        for (Row r : read(args(me, f), f.state() != null && STATES.containsKey(f.state()) ? f.state() : null, 100_000, 0)) {
            out.add(new Object[] {KINDS.get(r.kind()), r.who(), r.reference(), r.project() == null ? "Toute l'entreprise" : r.project(), r.endsOn(), STATES.get(r.state()), r.note()});
        }
        return ExcelTable.write("Papiers", new String[] {"Papier", "De qui", "Numéro", "Chantier", "Finit le", "État", "Note"}, out);
    }

    /** « À faire »: only the papers this person can renew here. Another page already says the others. */
    @Transactional(readOnly = true)
    public Todo todo(AppUser me) {
        return jdbc.queryForObject(ALL + "select count(*), count(*) filter (where state = 'ENDED'), min(ends_on) from seen where source = 'OWN' and can_write and state <> 'FINE'",
                (rs, i) -> new Todo(rs.getLong(1), rs.getLong(2), rs.getObject(3, LocalDate.class)), who(me).toArray());
    }

    /** One paper written here that this person may read, else null. */
    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        List<Object> args = who(me);
        args.add(id);
        return jdbc.query(ALL + "select * from seen where source = 'OWN' and id = ?", (rs, i) -> row(rs), args.toArray()).stream().findFirst().orElse(null);
    }

    @Transactional
    public void add(AppUser me, Write w) {
        if (w == null || w.id() == null) throw new BadRequestException("PAPER_EMPTY", "Rien n'est écrit.");
        site(me, w.projectId());
        check(w);
        int made = jdbc.update("insert into dated_paper (id, org_id, project_id, kind, who, reference, ends_on, remind_days, note, created_by, party_id) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, hydra_party_named(?, ?)) on conflict (id) do nothing",
                w.id(), me.getOrgId(), w.projectId(), w.kind(), words(w.who(), 120), words(w.reference(), 60), Date.valueOf(w.endsOn()), remind(w), words(w.note(), 300), me.getId(), me.getOrgId(), words(w.who(), 120));
        if (made > 0) audit.log("DATED_PAPER_ADDED", "dated_paper", w.id(), "{\"until\":\"" + w.endsOn() + "\"}");
    }

    /** Also how a paper is renewed: its new day is written. */
    @Transactional
    public void change(AppUser me, UUID id, Write w) {
        Row old = mine(me, id);
        if (w == null) throw new BadRequestException("PAPER_EMPTY", "Rien n'est écrit.");
        site(me, w.projectId());
        check(w);
        int n = jdbc.update("update dated_paper set party_id = case when who = ? then party_id else hydra_party_named(org_id, ?) end, project_id = ?, kind = ?, who = ?, reference = ?, ends_on = ?, remind_days = ?, note = ?, updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and version = ? and closed_at is null",
                words(w.who(), 120), words(w.who(), 120), w.projectId(), w.kind(), words(w.who(), 120), words(w.reference(), 60), Date.valueOf(w.endsOn()), remind(w), words(w.note(), 300), me.getId(), id, me.getOrgId(), w.version());
        if (n == 0) throw stale();
        audit.log(w.endsOn().isAfter(old.endsOn()) ? "DATED_PAPER_RENEWED" : "DATED_PAPER_CHANGED", "dated_paper", id, "{\"until\":\"" + w.endsOn() + "\"}");
    }

    /** T246 (DP8): the paper itself. A paper of the whole company is kept with the documents of the head office. */
    @Transactional
    public void keepPaper(Authentication auth, UUID id, MultipartFile file) {
        AppUser me = me(auth);
        Row r = mine(me, id);
        UUID project = r.projectId() != null ? r.projectId() : jdbc.queryForList("select id from project where org_id = ? and kind = 'SIEGE' limit 1", UUID.class, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleException("PAPER_NO_PLACE", "Votre entreprise n'a pas de siège où ranger ce papier : choisissez un chantier."));
        String title = KINDS.get(r.kind()) + " : " + r.who();
        UUID doc = files.keep(auth, project, "INSURANCE".equals(r.kind()) ? "01_ADMIN.ASSURANCES" : "01_ADMIN.COURRIER", title, DocType.AUTRE, file);
        jdbc.update("update dated_paper set document_id = ?, updated_by = ?, updated_at = now() where id = ? and org_id = ?", doc, me.getId(), id, me.getOrgId());
        audit.log("DATED_PAPER_PAPER", "dated_paper", id, "{}");
    }

    /** Read with the right of the line, not of the folder. */
    @Transactional(readOnly = true)
    public DownloadFile paper(Authentication auth, UUID id) {
        AppUser me = me(auth);
        Row r = one(me, id);
        if (r == null || !r.hasPaper()) throw new ResourceNotFoundException("PAPER_NOT_FOUND", "Ce papier n'existe plus : rechargez la page.");
        return files.open(me.getOrgId(), jdbc.queryForObject("select document_id from dated_paper where id = ? and org_id = ?", UUID.class, id, me.getOrgId()));
    }

    /** Not followed any more: a machine is sold, a chantier is over. The line is kept. */
    @Transactional
    public void close(AppUser me, UUID id, int version) {
        mine(me, id);
        if (jdbc.update("update dated_paper set closed_at = now(), updated_by = ?, updated_at = now(), version = version + 1 where id = ? and org_id = ? and version = ? and closed_at is null", me.getId(), id, me.getOrgId(), version) == 0) throw stale();
        audit.log("DATED_PAPER_CLOSED", "dated_paper", id, "{}");
    }

    private Row mine(AppUser me, UUID id) {
        Row r = one(me, id);
        if (r == null) throw new ResourceNotFoundException("PAPER_NOT_FOUND", "Ce papier n'existe plus : rechargez la page.");
        if (!r.canWrite()) throw new AccessDeniedException("This paper is not written by this person");
        return r;
    }

    private void site(AppUser me, UUID project) {
        if (project != null && sites(me, "LETTER_WRITE").stream().noneMatch(s -> s.id().equals(project))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
    }

    private static void check(Write w) {
        if (w.kind() == null || !KINDS.containsKey(w.kind()) || "CAUTION".equals(w.kind()) || "GUARANTEE".equals(w.kind())) throw new BadRequestException("PAPER_KIND", "Choisissez quel papier.");
        String who = words(w.who(), 120);
        if (who == null || who.length() < 2) throw new BadRequestException("PAPER_WHO", "Dites de qui est ce papier : votre entreprise, un sous-traitant, un engin.");
        if (w.endsOn() == null) throw new BadRequestException("PAPER_DAY", "Dites quel jour ce papier finit.");
        if (w.endsOn().getYear() < 2000 || w.endsOn().isAfter(LocalDate.now(TUNIS).plusYears(20))) throw new BadRequestException("PAPER_DAY", "Vérifiez cette date.");
        if (remind(w) < 1 || remind(w) > 180) throw new BadRequestException("PAPER_REMIND", "Prévenir de 1 à 180 jours avant.");
    }

    private static int remind(Write w) { return w.remindDays() == null ? REMIND : w.remindDays(); }

    private List<Row> read(List<Object> args, String state, int size, long from) {
        List<Object> all = new ArrayList<>(args);
        java.util.Collections.addAll(all, state, state, size, from);
        return jdbc.query(ALL + "select * from seen" + WHERE + " and (?::text is null or state = ?::text) order by ends_on, who, id limit ? offset ?", (rs, i) -> row(rs), all.toArray());
    }

    private static Row row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("source"), rs.getObject("target", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project"), rs.getString("kind"), rs.getString("who"),
                rs.getString("reference"), rs.getObject("ends_on", LocalDate.class), rs.getInt("remind_days"), rs.getString("note"), rs.getLong("days"), rs.getString("state"), rs.getBoolean("can_write"), rs.getInt("version"), rs.getBoolean("has_paper"));
    }

    private static List<Object> who(AppUser me) {
        return new ArrayList<>(List.of(Boolean.TRUE.equals(me.getIsOwner()), me.getId(), Date.valueOf(LocalDate.now(TUNIS)), me.getOrgId()));
    }

    private static List<Object> args(AppUser me, Filter f) {
        String q = f.q() == null || f.q().isBlank() ? null : f.q().trim(), kind = f.kind() == null || f.kind().isBlank() ? null : f.kind();
        List<Object> out = who(me);
        java.util.Collections.addAll(out, f.projectId(), f.projectId(), kind, kind, q, q);
        return out;
    }

    private boolean writes(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'LETTER_WRITE')", Boolean.class, me.getId()));
    }

    private List<Choice> sites(AppUser me, String perm) {
        return jdbc.query("select id, name from project p where org_id = ? and (? or hydra_sees_project(p.id, ?, ?) and hydra_has_permission(?, ?)) order by name", (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)),
                me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), perm, me.getId(), perm);
    }

    private static String words(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : " + max + " lettres au plus.");
        return t;
    }

    private static BusinessRuleException stale() { return new BusinessRuleException("PAPER_CHANGED", "Quelqu'un vient de changer ce papier : rechargez la page."); }
}
