package tn.hydra.cash.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.MovementNature;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T25 (docs/modules/cash/caisse-chantier.md): reads the relevés de caisse. Every check of the validation (CB3–CB6, CB10) is calculated here once, shown
 * on the page and applied again by {@link BatchValidation} inside its transaction: the screen and the server never disagree.
 */
@Component
public class BatchQuery {

    /** A box of a chantier whose holder wrote « bons de caisse » not yet in a relevé (CB2). draftId: the relevé being prepared. */
    public record Waiting(UUID potId, String potName, UUID holderId, String holderName, UUID projectId, String projectName,
                          long tickets, BigDecimal total, long withoutAmount, LocalDate oldest, UUID draftId) {}

    /** refill: NONE, SKIPPED, TO_SEND, ROAD, RECEIVED, CANCELLED. */
    public record Row(UUID id, String kind, String number, String status, UUID potId, String potName, String holderName,
                      UUID projectId, String projectName, UUID partyId, String partyName, long tickets, BigDecimal ticketTotal,
                      BigDecimal retained, String refill, BigDecimal refillAmount, LocalDate createdOn, Instant validatedAt, String validatedBy) {}

    public record Filter(String status, String kind, String q) {}

    public record Page(List<Waiting> waiting, List<Row> items, long total, BigDecimal retainedTotal, List<String> sentence, boolean canDraft) {}

    /** marks: CAP, NO_PHOTO, SAME_PHOTO, TYPED, NO_AMOUNT. */
    public record Line(UUID id, UUID entryId, boolean typed, LocalDate date, String label, String partyName, String nature, BigDecimal amount,
                       boolean retained, BigDecimal retainedAmount, BigDecimal counted, String reason, UUID photoId, UUID mediaId, String author,
                       List<String> marks, UUID movementId, String movementNumber, String deliveryRefs) {}

    public record Check(String code, boolean ok, String text) {}

    public record File(UUID documentId, String title) {}

    public record Source(UUID potId, String name, String type) {}

    public record Detail(Row head, UUID holderId, BigDecimal balance, BigDecimal floatAmount, BigDecimal cap, BigDecimal openAdvance,
                         List<Line> lines, BigDecimal ticketTotal, BigDecimal retainedTotal, BigDecimal refusedTotal, long aboveCap,
                         List<Check> checks, List<File> files, UUID refillFromPotId, List<Source> sources, UUID refillMovementId,
                         BigDecimal selfPostLimit, boolean canEdit, boolean canValidate, boolean canSendRefill, List<String> natures, Map<UUID, List<String>> deliveries) {}

    /** What the validation needs, read under the lock of the relevé. */
    record Facts(UUID id, UUID orgId, String kind, String status, UUID potId, UUID projectId, UUID partyId, UUID holderId) {}

    static final String ROW_SQL = """
            select b.id, b.kind, b.number, b.status, b.pot_id, p.name as pot_name, coalesce(h.full_name, h.email) as holder_name,
                   b.project_id, j.name as project_name, b.party_id, t.name as party_name,
                   (select count(*) from cash_batch_line l where l.batch_id = b.id) as tickets,
                   (select coalesce(sum(l.amount), 0) from cash_batch_line l where l.batch_id = b.id) as ticket_total,
                   (select coalesce(sum(coalesce(l.retained_amount, l.amount)), 0) from cash_batch_line l where l.batch_id = b.id and l.retained) as retained,
                   case when b.kind = 'ADVANCE' or b.status <> 'VALIDATED' then 'NONE' when b.refill_skipped then 'SKIPPED'
                        when rm.id is null then 'NONE' when rm.status = 'DRAFT' then 'TO_SEND' when rm.status = 'IN_TRANSIT' then 'ROAD'
                        when rm.status = 'POSTED' then 'RECEIVED' else 'CANCELLED' end as refill,
                   rm.amount as refill_amount, (b.created_at at time zone 'Africa/Tunis')::date as created_on, b.validated_at,
                   coalesce(v.full_name, v.email) as validated_by_name
              from cash_batch b
              join cash_pot p on p.id = b.pot_id
              join project j on j.id = b.project_id
              left join app_user h on h.id = p.holder_id
              left join party t on t.id = b.party_id
              left join app_user v on v.id = b.validated_by
              left join cash_movement rm on rm.id = b.refill_movement_id
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final TicketDeliveries tickets;

    public BatchQuery(JdbcTemplate jdbc, AppUserRepository users, TicketDeliveries tickets) {
        this.tickets = tickets;
        this.jdbc = jdbc;
        this.users = users;
    }

    // ---- the list ----

    @Transactional(readOnly = true)
    public Page list(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        List<Waiting> waiting = waiting(me);
        Object[] where = where(me, f);
        List<Row> all = jdbc.query(ROW_SQL + where[0] + " order by b.status = 'DRAFT' desc, coalesce(b.validated_at, b.created_at) desc, b.id",
                (rs, i) -> row(rs), (Object[]) where[1]);
        int from = Math.min(Math.max(page, 0) * size, all.size());
        List<Row> items = all.subList(from, Math.min(from + size, all.size()));
        BigDecimal retained = all.stream().map(Row::retained).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Page(waiting, items, all.size(), retained, sentence(waiting, all), can(auth, "PERM_CASH_DRAFT"));
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, Filter f) {
        AppUser me = me(auth);
        Object[] where = where(me, f);
        List<Object[]> rows = new ArrayList<>();
        for (Row r : jdbc.query(ROW_SQL + where[0] + " order by coalesce(b.validated_at, b.created_at) desc, b.id", (rs, i) -> row(rs), (Object[]) where[1])) {
            rows.add(new Object[] {r.number() == null ? "Brouillon" : r.number(), BatchWords.status(r.status()), BatchWords.kind(r.kind()), r.potName(),
                    r.holderName(), r.projectName(), r.partyName(), r.tickets(), r.ticketTotal(), r.retained(), BatchWords.refill(r.refill()),
                    r.createdOn(), r.validatedAt() == null ? null : LocalDate.ofInstant(r.validatedAt(), BatchWords.TUNIS), r.validatedBy()});
        }
        return ExcelTable.write("Relevés de caisse", new String[] {"Numéro", "État", "Type", "Caisse", "Porteur", "Chantier", "Personne", "Tickets",
                "Total des tickets", "Retenu", "Recharge", "Créé le", "Validé le", "Validé par"}, rows);
    }

    private List<Waiting> waiting(AppUser me) {
        return jdbc.query("""
                select p.id, p.name, p.holder_id, coalesce(h.full_name, h.email) as holder_name, p.project_id, j.name as project_name,
                       count(e.id) as tickets, coalesce(sum(e.amount), 0) as total, count(e.id) filter (where e.amount is null) as without_amount,
                       min(e.captured_at at time zone 'Africa/Tunis')::date as oldest,
                       (select b.id from cash_batch b where b.pot_id = p.id and b.status = 'DRAFT' and b.kind = 'BOX') as draft_id
                  from cash_pot p
                  join project j on j.id = p.project_id
                  left join app_user h on h.id = p.holder_id
                  join site_entry e on e.org_id = p.org_id and e.kind = 'CASH' and e.status = 'PENDING' and e.project_id = p.project_id
                                   and (p.holder_id is null or e.author_id = p.holder_id)
                                   and (e.amount is null or e.amount <= coalesce((select c.cash_ticket_cap from company_profile c where c.org_id = p.org_id), 500))
                                   and not exists (select 1 from cash_batch_line l where l.entry_id = e.id)
                 where p.org_id = ? and p.type = 'PROJECT' and p.active and hydra_sees_pot(p.id, ?)
                 group by p.id, p.name, p.holder_id, h.full_name, h.email, p.project_id, j.name
                 order by min(e.captured_at), p.name
                """, (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getObject(5, UUID.class), rs.getString(6), rs.getLong(7), rs.getBigDecimal(8), rs.getLong(9), rs.getDate(10).toLocalDate(),
                rs.getObject(11, UUID.class)), me.getOrgId(), me.getId());
    }

    private static Object[] where(AppUser me, Filter f) {
        StringBuilder w = new StringBuilder(" where b.org_id = ? and hydra_sees_pot(b.pot_id, ?)");
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), me.getId()));
        String status = f == null ? null : blank(f.status());
        if (status == null) w.append(" and b.status <> 'CANCELLED'");
        else { w.append(" and b.status = ?"); args.add(status); }
        String kind = f == null ? null : blank(f.kind());
        if (kind != null) { w.append(" and b.kind = ?"); args.add(kind); }
        String q = f == null ? null : blank(f.q());
        if (q != null) {
            w.append(" and concat_ws(' ', b.number, p.name, j.name, t.name, h.full_name) ilike ?");
            args.add("%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return new Object[] {w.toString(), args.toArray()};
    }

    private static List<String> sentence(List<Waiting> waiting, List<Row> all) {
        List<String> s = new ArrayList<>();
        long tickets = waiting.stream().mapToLong(Waiting::tickets).sum();
        if (waiting.isEmpty()) s.add("Aucun ticket de caisse n'attend : tout est vérifié.");
        else s.add(BatchWords.count(waiting.size(), "caisse a", "caisses ont") + " des tickets à vérifier ("
                + BatchWords.count(tickets, "ticket", "tickets") + ", " + BatchWords.money(waiting.stream().map(Waiting::total)
                .reduce(BigDecimal.ZERO, BigDecimal::add)) + " TND).");
        long drafts = all.stream().filter(r -> "DRAFT".equals(r.status())).count();
        if (drafts > 0) s.add(BatchWords.count(drafts, "relevé est", "relevés sont") + " en préparation.");
        long toSend = all.stream().filter(r -> "TO_SEND".equals(r.refill())).count();
        if (toSend > 0) s.add(BatchWords.count(toSend, "recharge attend", "recharges attendent") + " d'être envoyée" + (toSend > 1 ? "s." : "."));
        return s;
    }

    // ---- one relevé ----

    @Transactional(readOnly = true)
    public Detail detail(Authentication auth, UUID id) {
        AppUser me = me(auth);
        Row head = jdbc.query(ROW_SQL + " where b.id = ? and b.org_id = ? and hydra_sees_pot(b.pot_id, ?)", (rs, i) -> row(rs), id, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("BATCH_NOT_FOUND", "Relevé introuvable"));
        Facts facts = facts(id, me.getOrgId(), false);
        Map<String, Object> pot = jdbc.queryForMap("select float_amount, holder_id from cash_pot where id = ?", head.potId());
        BigDecimal cap = cap(me.getOrgId());
        List<Line> lines = lines(id, cap);
        BigDecimal open = "ADVANCE".equals(head.kind()) ? openAdvance(me.getOrgId(), head.partyId()) : null;
        List<File> files = files(id);
        boolean draft = "DRAFT".equals(head.status());
        List<Check> checks = draft ? checks(auth, me, facts, lines, files.size(), cap) : List.of();
        boolean canValidate = draft && can(auth, "PERM_CASH_POST") && checks.stream().allMatch(Check::ok);
        Map<String, Object> refill = jdbc.queryForMap("select refill_from_pot_id, refill_movement_id from cash_batch where id = ?", id);
        UUID refillId = (UUID) refill.get("refill_movement_id");
        boolean canSend = "TO_SEND".equals(head.refill()) && can(auth, "PERM_CASH_POST");
        UUID from = refill.get("refill_from_pot_id") != null ? (UUID) refill.get("refill_from_pot_id") : "BOX".equals(head.kind()) ? usualSource(head.potId()) : null;
        BigDecimal ticketTotal = lines.stream().map(l -> l.amount() == null ? BigDecimal.ZERO : l.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal retained = lines.stream().filter(Line::retained).map(l -> l.counted() == null ? BigDecimal.ZERO : l.counted()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refused = lines.stream().filter(l -> !l.retained()).map(l -> l.amount() == null ? BigDecimal.ZERO : l.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Detail(head, (UUID) pot.get("holder_id"), balance(head.potId()), (BigDecimal) pot.get("float_amount"), cap, open, lines, ticketTotal,
                retained, refused, draft && "BOX".equals(head.kind()) ? aboveCap(id, cap) : 0, checks, files, from,
                draft && "BOX".equals(head.kind()) ? sources(me, head.potId()) : List.of(), refillId, selfPostLimit(me.getOrgId()),
                draft && can(auth, "PERM_CASH_DRAFT"), canValidate, canSend, natures(), tickets.of(me, id));
    }

    Facts facts(UUID id, UUID orgId, boolean lock) {
        return jdbc.query("""
                select b.id, b.org_id, b.kind, b.status, b.pot_id, b.project_id, b.party_id, p.holder_id
                  from cash_batch b join cash_pot p on p.id = b.pot_id where b.id = ? and b.org_id = ?
                """ + (lock ? " for update of b" : ""), (rs, i) -> new Facts(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getObject(8, UUID.class)),
                id, orgId).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("BATCH_NOT_FOUND", "Relevé introuvable"));
    }

    List<Line> lines(UUID id, BigDecimal cap) {
        return jdbc.query("""
                select l.id, l.entry_id, l.typed_by is not null as typed, l.ticket_date, l.label, l.party_name, l.nature, l.amount, l.retained,
                       l.retained_amount, l.reason, coalesce(u.full_name, u.email) as author, l.movement_id, cm.number, array_to_string(l.delivery_refs, ', ') as refs,
                       (select m.document_id from site_media m where m.entry_id = l.entry_id and m.kind = 'PHOTO' order by m.created_at, m.id limit 1) as photo,
                       (select m.id from site_media m where m.entry_id = l.entry_id and m.kind = 'PHOTO' order by m.created_at, m.id limit 1) as media,
                       exists (select 1 from site_media m2 join site_media m3 on m3.org_id = m2.org_id and m3.sha256 = m2.sha256 and m3.entry_id <> m2.entry_id
                                where m2.entry_id = l.entry_id and m2.kind = 'PHOTO') as same_photo
                  from cash_batch_line l
                  left join site_entry e on e.id = l.entry_id
                  left join app_user u on u.id = coalesce(e.author_id, l.typed_by)
                  left join cash_movement cm on cm.id = l.movement_id
                 where l.batch_id = ? order by l.ticket_date, l.created_at, l.id
                """, (rs, i) -> {
            BigDecimal amount = rs.getBigDecimal("amount");
            BigDecimal kept = rs.getBigDecimal("retained_amount");
            BigDecimal counted = kept != null ? kept : amount;
            boolean typed = rs.getBoolean("typed");
            UUID photo = rs.getObject("photo", UUID.class);
            Set<String> marks = new LinkedHashSet<>();
            if (counted != null && counted.compareTo(cap) > 0) marks.add("CAP");
            if (counted == null) marks.add("NO_AMOUNT");
            if (typed) marks.add("TYPED");
            else if (photo == null) marks.add("NO_PHOTO");
            if (rs.getBoolean("same_photo")) marks.add("SAME_PHOTO");
            return new Line(rs.getObject("id", UUID.class), rs.getObject("entry_id", UUID.class), typed, rs.getDate("ticket_date").toLocalDate(),
                    rs.getString("label"), rs.getString("party_name"), rs.getString("nature"), amount, rs.getBoolean("retained"), kept, counted,
                    rs.getString("reason"), photo, rs.getObject("media", UUID.class), rs.getString("author"), List.copyOf(marks), rs.getObject("movement_id", UUID.class), rs.getString("number"),
                    rs.getString("refs"));
        }, id);
    }

    /**
     * CB3–CB6, CB10: what must be true before « Valider le relevé ». ok=false blocks; the text says what to do. The same list is applied by the validation.
     */
    List<Check> checks(Authentication auth, AppUser me, Facts b, List<Line> lines, int files, BigDecimal cap) {
        List<Check> c = new ArrayList<>();
        List<Line> kept = lines.stream().filter(Line::retained).toList();
        c.add(new Check("LINES", !lines.isEmpty(), lines.isEmpty() ? "Le relevé n'a aucun ticket." : BatchWords.count(lines.size(), "ticket", "tickets") + " dans le relevé."));
        long noAmount = kept.stream().filter(l -> l.counted() == null).count();
        c.add(new Check("AMOUNT", noAmount == 0, noAmount == 0 ? "Chaque ticket retenu a son montant."
                : BatchWords.count(noAmount, "ticket retenu n'a", "tickets retenus n'ont") + " pas de montant : lisez-le sur la photo."));
        long noNature = kept.stream().filter(l -> l.nature() == null).count();
        c.add(new Check("NATURE", noNature == 0, noNature == 0 ? "Chaque ticket retenu a sa nature."
                : BatchWords.count(noNature, "ticket retenu n'a", "tickets retenus n'ont") + " pas de nature."));
        long noReason = lines.stream().filter(l -> blank(l.reason()) == null && (!l.retained()
                || l.amount() != null && l.retainedAmount() != null && l.retainedAmount().compareTo(l.amount()) < 0)).count();
        c.add(new Check("REASON", noReason == 0, noReason == 0 ? "Chaque refus et chaque montant réduit a son motif."
                : BatchWords.count(noReason, "ticket refusé ou réduit attend", "tickets refusés ou réduits attendent") + " son motif : le porteur doit pouvoir comprendre."));
        long above = kept.stream().filter(l -> l.counted() != null && l.counted().compareTo(cap) > 0).count();
        c.add(new Check("CAP", above == 0, above == 0 ? "Aucun ticket retenu au-dessus du plafond de " + BatchWords.money(cap) + " TND."
                : BatchWords.count(above, "ticket retenu dépasse", "tickets retenus dépassent") + " le plafond de " + BatchWords.money(cap)
                + " TND : refusez-le et passez par un bon pour paiement."));
        boolean typed = lines.stream().anyMatch(Line::typed);
        c.add(new Check("PHOTO", !typed || files > 0, !typed ? "Les tickets viennent du terrain, avec leur photo."
                : files > 0 ? "Les photos des tickets saisis au bureau sont jointes." : "Ajoutez la photo des tickets saisis au bureau."));
        BigDecimal total = kept.stream().map(l -> l.counted() == null ? BigDecimal.ZERO : l.counted()).reduce(BigDecimal.ZERO, BigDecimal::add);
        if ("BOX".equals(b.kind())) {
            BigDecimal balance = balance(b.potId());
            boolean ok = total.compareTo(balance) <= 0;
            c.add(new Check("MONEY", ok, ok ? "La caisse couvre le relevé (" + BatchWords.money(balance) + " TND en caisse)."
                    : "La caisse n'a que " + BatchWords.money(balance) + " TND ; le relevé en retient " + BatchWords.money(total)
                    + ". Décochez des tickets, ou décidez d'abord l'écart du dernier comptage."));
        } else {
            BigDecimal open = openAdvance(b.orgId(), b.partyId());
            boolean ok = total.compareTo(open) <= 0;
            c.add(new Check("MONEY", ok, ok ? "Le relevé reste dans l'avance ouverte (" + BatchWords.money(open) + " TND)."
                    : "Le relevé dépasse l'avance de " + BatchWords.money(total.subtract(open)) + " TND : payez le reste par un paiement."));
        }
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        boolean holder = me.getId().equals(b.holderId());
        boolean typer = lines.stream().anyMatch(l -> l.typed() && typedBy(l.id(), me.getId()));
        String who = holder ? "Vous tenez cette caisse" : typer ? "Vous avez saisi des tickets de ce relevé" : null;
        c.add(new Check("PERSON", who == null || owner, who == null ? "Une deuxième personne valide : le porteur a déclaré, vous vérifiez."
                : owner ? who + " : en tant que gérant vous pouvez valider, ce sera noté." : who + " : une autre personne doit valider."));
        if (!can(auth, "PERM_CASH_POST")) c.add(new Check("RIGHT", false, "Valider un relevé demande le droit de valider les opérations de caisse."));
        return c;
    }

    private boolean typedBy(UUID lineId, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from cash_batch_line where id = ? and typed_by = ?)", Boolean.class, lineId, user));
    }

    long aboveCap(UUID batchId, BigDecimal cap) {
        Long n = jdbc.queryForObject("""
                select count(*) from cash_batch b join cash_pot p on p.id = b.pot_id
                  join site_entry e on e.org_id = b.org_id and e.kind = 'CASH' and e.status = 'PENDING' and e.project_id = b.project_id
                                   and (p.holder_id is null or e.author_id = p.holder_id) and e.amount > ?
                 where b.id = ? and not exists (select 1 from cash_batch_line l where l.entry_id = e.id)
                """, Long.class, cap, batchId);
        return n == null ? 0 : n;
    }

    private List<File> files(UUID id) {
        return jdbc.query("""
                select d.id, d.title from cash_batch_document x join document d on d.id = x.document_id where x.batch_id = ? order by x.created_at, d.id
                """, (rs, i) -> new File(rs.getObject(1, UUID.class), rs.getString(2)), id);
    }

    /** CB7: the accounts a refill may come from: the other accounts this person sees, the usual one first. */
    private List<Source> sources(AppUser me, UUID box) {
        UUID usual = usualSource(box);
        return jdbc.query("""
                select p.id, p.name, p.type from cash_pot p
                 where p.org_id = ? and p.active and p.id <> ? and hydra_sees_pot(p.id, ?)
                 order by p.id = ? desc, p.type = 'COMPANY' desc, p.type = 'BANK' desc, p.name
                """, (rs, i) -> new Source(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), box, me.getId(), usual);
    }

    /** CB7: the account that sent the last money to this box; else the office box; else nothing is proposed (T188: a company without an office box could not open its relevés). */
    UUID usualSource(UUID box) {
        return jdbc.queryForList("""
                select coalesce(
                  (select m.from_pot_id from cash_movement m where m.to_pot_id = p.id and m.movement_type = 'TRANSFER'
                      and m.status in ('POSTED', 'IN_TRANSIT') and m.reverses_id is null order by m.movement_date desc, m.created_at desc limit 1),
                  (select c.id from cash_pot c where c.org_id = p.org_id and c.type = 'COMPANY' and c.active and c.id <> p.id order by c.created_at limit 1))
                  from cash_pot p where p.id = ?
                """, UUID.class, box).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    // ---- shared figures ----

    /** The balance of a box: the legs of the view cash_pot_leg, as everywhere (DB-06). */
    BigDecimal balance(UUID pot) {
        BigDecimal b = jdbc.queryForObject("select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", BigDecimal.class, pot);
        return b == null ? BigDecimal.ZERO : b;
    }

    /** CB9: what this person still owes on advances: given − returned − justified, read in money_flow (D158). */
    BigDecimal openAdvance(UUID org, UUID party) {
        BigDecimal b = jdbc.queryForObject("""
                select coalesce(sum(case f.branch when 'OUT' then f.amount else -f.amount end), 0) from money_flow f
                 where f.org_id = ? and f.party_id = ? and f.money_kind = 'ADVANCE' and f.branch in ('IN', 'OUT')
                """, BigDecimal.class, org, party);
        return b == null ? BigDecimal.ZERO : b;
    }

    BigDecimal cap(UUID org) {
        return jdbc.queryForList("select cash_ticket_cap from company_profile where org_id = ?", BigDecimal.class, org).stream().findFirst()
                .orElse(new BigDecimal("500.000"));
    }

    BigDecimal selfPostLimit(UUID org) {
        return jdbc.queryForList("select cash_self_post_limit from company_profile where org_id = ?", BigDecimal.class, org).stream()
                .filter(java.util.Objects::nonNull).findFirst().orElse(new BigDecimal("1000.000"));
    }

    /** The natures a ticket may have: neither feeding a box nor a count gap. */
    static List<String> natures() {
        List<String> n = new ArrayList<>();
        for (MovementNature m : MovementNature.values()) if (m != MovementNature.ALIM_CAISSE && m != MovementNature.ECART_CAISSE) n.add(m.name());
        return n;
    }

    private static Row row(ResultSet rs) throws SQLException {
        Timestamp at = rs.getTimestamp("validated_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("number"), rs.getString("status"), rs.getObject("pot_id", UUID.class),
                rs.getString("pot_name"), rs.getString("holder_name"), rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getObject("party_id", UUID.class), rs.getString("party_name"), rs.getLong("tickets"), rs.getBigDecimal("ticket_total"),
                rs.getBigDecimal("retained"), rs.getString("refill"), rs.getBigDecimal("refill_amount"), rs.getDate("created_on").toLocalDate(),
                at == null ? null : at.toInstant(), rs.getString("validated_by_name"));
    }

    static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> permission.equals(a.getAuthority()));
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
