package tn.hydra.evidence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.LineEvidence;
import tn.hydra.subcontract.LineEvidence.Evidence;
import tn.hydra.subcontract.LineEvidence.File;
import tn.hydra.subcontract.LineEvidence.Item;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T452 (docs/modules/cash/voir-la-preuve.md VP1 to VP5): « Voir la preuve » on a line of money: the paper of an invoice, what stands behind an operation, the signed attachement of a décompte.
 * Who reads the line opens its paper, without the right to the folder where the paper is kept. A line without a paper says so.
 */
@Service
public class MoneyEvidence {

    /** path: its part of the address. */
    public enum Kind {
        INVOICE("invoices"), OPERATION("operations"), BILL("bills");

        private final String path;

        Kind(String path) { this.path = path; }
    }

    static final int MOST = 200;

    private record Row(UUID line, UUID record, String what, String who, LocalDate day, String note, UUID doc, String name, String mime) {}

    private final JdbcTemplate jdbc;
    private final PaperFiles files;
    private final AppUserRepository users;

    public MoneyEvidence(JdbcTemplate jdbc, PaperFiles files, AppUserRepository users) {
        this.users = users;
        this.jdbc = jdbc;
        this.files = files;
    }

    /** One answer for each line that this person reads; the others are not in the list. */
    @Transactional(readOnly = true)
    public List<Evidence> of(Authentication auth, Kind kind, List<UUID> ids) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (ids.size() > MOST) throw new BadRequestException("EVIDENCE_TOO_MANY", "Trop de lignes demandées : " + MOST + " au plus.");
        Map<UUID, String> missing = new LinkedHashMap<>();
        jdbc.query(switch (kind) {
            case INVOICE -> SEEN_INVOICES;
            case OPERATION -> SEEN_OPERATIONS;
            case BILL -> SEEN_BILLS;
        }, rs -> { missing.put(rs.getObject(1, UUID.class), rs.getString(2)); }, kind == Kind.OPERATION ? new Object[] {me.getOrgId(), ids.toArray(UUID[]::new), me.getId(), me.getId()}
                : kind == Kind.INVOICE ? new Object[] {me.getOrgId(), ids.toArray(UUID[]::new), me.getId(), me.getId(), me.getId(), me.getId()} : new Object[] {me.getOrgId(), ids.toArray(UUID[]::new), me.getId(), me.getId()});
        if (missing.isEmpty()) return List.of();
        Map<UUID, Map<UUID, Item>> out = new LinkedHashMap<>();
        for (Row r : jdbc.query(switch (kind) { case INVOICE -> INVOICES; case OPERATION -> OPERATIONS; case BILL -> BILLS; }, (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getObject(5, LocalDate.class), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9)), (Object) missing.keySet().toArray(UUID[]::new))) {
            Item item = out.computeIfAbsent(r.line(), k -> new LinkedHashMap<>()).computeIfAbsent(r.record(), k -> new Item(r.what(), r.who(), r.day(), r.note(), new ArrayList<>()));
            if (r.doc() != null && item.files().stream().noneMatch(f -> f.url().equals(url(kind, r.line(), r.doc())))) {
                item.files().add(new File(r.name(), url(kind, r.line(), r.doc()), r.mime() != null && r.mime().startsWith("image/")));
            }
        }
        return missing.entrySet().stream().map(e -> {
            List<Item> items = List.copyOf(out.getOrDefault(e.getKey(), Map.of()).values());
            int papers = items.stream().mapToInt(i -> i.files().size()).sum();
            return new Evidence(e.getKey().toString(), papers, papers > 0 ? null : e.getValue(), 0, items);
        }).toList();
    }

    /** VP4: a file opens only when it is behind a line that this person reads. */
    @Transactional(readOnly = true)
    public DownloadFile file(Authentication auth, Kind kind, UUID line, UUID document) {
        String url = url(kind, line, document);
        if (of(auth, kind, List.of(line)).stream().flatMap(e -> e.items().stream()).flatMap(i -> i.files().stream()).noneMatch(f -> f.url().equals(url))) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        return files.open(users.findByEmail(auth.getName()).orElseThrow().getOrgId(), document);
    }

    private static String url(Kind kind, UUID line, UUID document) { return "/api/evidence/" + kind.path + "/" + line + "/" + document; }

    /** The line and the words when it has no paper. « À payer » is read with CASH_SUBMIT, the invoices with INVOICE_READ. */
    private static final String SEEN_INVOICES = "select f.id, 'la facture est saisie sans son papier' from facture f where f.org_id = ? and f.id = any (?)"
            + " and (hydra_sees_project(f.project_id, ?, 'INVOICE_READ') and hydra_has_permission(?, 'INVOICE_READ') or hydra_sees_project(f.project_id, ?, 'CASH_SUBMIT') and hydra_has_permission(?, 'CASH_SUBMIT'))";

    private static final String SEEN_OPERATIONS = """
            select m.id, case when m.movement_type = 'TRANSFER' then case when m.status = 'IN_TRANSIT' then 'argent envoyé, personne n''a encore dit qu''il l''a reçu' when m.received_at is not null then 'argent envoyé entre deux caisses : la personne qui a reçu l''a confirmé' else 'argent passé d''un compte à l''autre, sans confirmation de celui qui reçoit' end
                              when m.movement_type = 'IN' then 'joignez l''avis de la banque ou le reçu sur l''opération' else 'ni bon signé, ni facture, ni reçu' end
              from cash_movement m where m.org_id = ? and m.id = any (?) and hydra_has_permission(?, 'CASH_READ') and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
            """;

    private static final String SEEN_BILLS = """
            select d.id, case when exists (select 1 from mkt_signed s where s.decompte_id = d.id and s.cancelled_at is null) then 'l''attachement signé est saisi sans son papier' else 'l''attachement signé par le client n''est pas saisi' end
              from mkt_decompte d join mkt_market k on k.id = d.market_id where d.org_id = ? and d.id = any (?) and hydra_sees_project(k.project_id, ?, 'MARKET_READ') and hydra_has_permission(?, 'MARKET_READ')
            """;

    private static final String INVOICES = "select f.id, f.id, case when f.credit_of is null then 'Facture ' else 'Avoir ' end || coalesce(f.reference, 'sans numéro'), coalesce(u.full_name, u.email), f.invoice_date, null::text, d.id, d.file_name, d.mime_type"
            + " from facture f join app_user u on u.id = f.created_by" + LineEvidence.DOC.formatted("f.document_id") + " where f.id = any (?)";

    private static final String OPERATIONS = "with asked as (select m.* from cash_movement m where m.id = any (?))"
            + " select z.line, z.id, z.what, z.who, z.day, z.note, d.id, d.file_name, d.mime_type from (select m.id as line, y.* from asked m join lateral (" + LineEvidence.papersOf("m.id") + ") y on true"
            + " union all select m.id, m.id, 'Argent reçu dans la caisse', coalesce(u.full_name, u.email), (m.received_at at time zone 'Africa/Tunis')::date, null, null, 0 from asked m join app_user u on u.id = m.received_by where m.movement_type = 'TRANSFER' and m.received_at is not null"
            + ") z" + LineEvidence.DOC.formatted("z.doc") + " order by z.line, z.place, z.what, d.id";

    private static final String BILLS = "select s.decompte_id, s.id, 'Attachement signé par ' || s.signatory, coalesce(u.full_name, u.email), s.signed_on, s.reference, d.id, d.file_name, d.mime_type"
            + " from mkt_signed s left join app_user u on u.id = s.created_by" + LineEvidence.DOC.formatted("s.document_id") + " where s.decompte_id = any (?) and s.cancelled_at is null order by s.created_at desc";
}
