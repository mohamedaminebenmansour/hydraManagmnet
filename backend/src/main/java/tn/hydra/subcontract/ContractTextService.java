package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.DayWords;
import tn.hydra.common.TextFill;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.ContractPlaces.Given;
import tn.hydra.subcontract.ContractPlaces.Line;
import tn.hydra.subcontract.ContractPlaces.Side;
import tn.hydra.subcontract.ContractPlaces.Values;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** T179 (docs/modules/subcontract/modele-de-contrat.md): the text of a contract, filled from what HYDRA knows, kept word for word. HYDRA signs nothing and sends nothing. */
@Service
public class ContractTextService {

    /** holes: what nobody answered yet. left: the paragraphs left out, because the paper says nothing. */
    public record Choice(UUID id, String label, int version, boolean starting, boolean arabic, List<String> holes, List<String> left) {}

    public record Made(UUID id, int number, String says, String lang) {}

    /** changed: an answer, a price or a party is no longer the one of the last text. draft: « Projet » is on every page. */
    public record Page(List<Choice> choices, ContractModels.Setting setting, List<Made> made, boolean changed, boolean signed, boolean draft, String extra, boolean canWrite) {}

    /** last: the number of the last text that the person saw, 0 for none. */
    public record MakeRequest(UUID id, UUID modelId, String lang, String counts, String extra, Integer last, String reason) {}

    record Prices(String basis, java.math.BigDecimal vat, List<Line> lines, ContractPlaces.Total total) {}

    record Filled(String title, String body, String titleAr, String bodyAr, List<String> holes, Set<String> left) {}

    /** What the PDF draws. */
    record Paper(String reference, String company, String other, int number, String lang, String counts, String title, String body, String titleAr, String bodyAr, String extra, Prices prices, boolean draft, boolean starting) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractModels models;
    private final ContractFacts facts;
    private final SupplyTerms supply;
    private final LawPaperService papers;
    private final ContractProofs proofs;
    private final ControlGate gate;
    private final EventLogService audit;
    private final ObjectMapper json;

    public ContractTextService(JdbcTemplate jdbc, SubcontractAccess access, ContractModels models, ContractFacts facts, SupplyTerms supply, LawPaperService papers, ContractProofs proofs, ControlGate gate,
                               EventLogService audit, ObjectMapper json) {
        this.jdbc = jdbc;
        this.access = access;
        this.models = models;
        this.facts = facts;
        this.supply = supply;
        this.papers = papers;
        this.proofs = proofs;
        this.gate = gate;
        this.audit = audit;
        this.json = json;
    }

    @Transactional
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        Given g = given(me, h);
        Values v = ContractPlaces.of(g);
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        List<Choice> choices = models.of(me.getOrgId()).stream().filter(ContractModels.Model::active).map(m -> {
            Filled f = fill(m.now(), v);
            return new Choice(m.id(), m.label(), m.now().number(), m.starting(), m.now().bodyAr() != null, f.holes(), List.copyOf(f.left()));
        }).toList();
        List<Made> made = jdbc.query("""
                select t.id, t.number, m.label, v.number, coalesce(u.full_name, u.email), t.created_at, t.lang from sub_contract_text t join sub_model_version v on v.id = t.version_id join sub_model m on m.id = v.model_id
                  join app_user u on u.id = t.created_by where t.contract_id = ? and t.org_id = ? order by t.number desc
                """, (rs, n) -> new Made(rs.getObject(1, UUID.class), rs.getInt(2), "Fait le " + DayWords.day(rs.getObject(6, java.time.OffsetDateTime.class).atZoneSameInstant(SubcontractAccess.TUNIS).toLocalDate(), today)
                + " par " + rs.getString(5) + ", avec « " + rs.getString(3) + " », version " + rs.getInt(4) + ".", rs.getString(7)), contractId, me.getOrgId());
        ContractProofs.Stored k = proofs.stored(me, contractId);
        String extra = made.isEmpty() ? null : jdbc.queryForObject("select extra from sub_contract_text where id = ?", String.class, made.getFirst().id());
        return new Page(choices, models.setting(me.getOrgId()), made, !made.isEmpty() && k.signedAt() == null && changed(me, made.getFirst().id(), g, v), k.signedAt() != null, draft(k), extra,
                access.may(me, h.projectId(), SubcontractAccess.WRITE));
    }

    /** CM2, CM5: the text is filled now, and never again. */
    @Transactional
    public void make(AppUser me, UUID contractId, MakeRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null || r.id() == null || r.modelId() == null) throw new BadRequestException("CONTRACT_TEXT_MODEL", "Choisissez un modèle.");
        if (r.lang() == null || !ContractModels.LANGS.contains(r.lang()) || r.lang().equals("BOTH") && !List.of("FR", "AR").contains(r.counts() == null ? "" : r.counts())) {
            throw new BadRequestException("CONTRACT_LANG", "Choisissez français, arabe ou les deux, et le texte qui compte.");
        }
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "contract-text:" + contractId);
        if (!jdbc.queryForList("select 1 from sub_contract_text where id = ? and contract_id = ?", r.id(), contractId).isEmpty()) return;
        if (proofs.stored(me, contractId).signedAt() != null) throw new BusinessRuleException("CONTRACT_TEXT_SIGNED", "Ce contrat est signé : son texte ne change plus. Un changement est un avenant.");
        Integer last = jdbc.queryForObject("select coalesce(max(number), 0) from sub_contract_text where contract_id = ?", Integer.class, contractId);
        if (r.last() == null || !last.equals(r.last())) throw new BusinessRuleException("CONTRACT_TEXT_OLD", "Une autre personne vient de faire le texte n° " + last + ". Rechargez la page.");
        ContractModels.Model m = models.of(me.getOrgId()).stream().filter(x -> x.id().equals(r.modelId()) && x.active()).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CONTRACT_MODEL_NOT_FOUND", "Ce modèle n'est plus proposé."));
        if (!r.lang().equals("FR") && m.now().bodyAr() == null) throw new BusinessRuleException("CONTRACT_NO_ARABIC", "Ce modèle n'a pas de texte arabe.");
        Given g = given(me, h);
        if (g.lines().isEmpty()) throw new BusinessRuleException("CONTRACT_NO_PRICE", "Ce contrat n'a aucune ligne avec un prix : ajoutez-les d'abord.");
        Filled f = fill(m.now(), ContractPlaces.of(g));
        List<String> holes = f.holes();
        if (!holes.isEmpty()) {
            gate.pass(me, "sub_contract", contractId, h.projectId(), List.of(new Found(Control.SUB_TEXT_HOLES, null, (holes.size() == 1 ? "Une chose n'est pas écrite dans le contrat : " : holes.size() + " choses ne sont pas écrites dans le contrat : ")
                    + String.join(", ", holes) + ".")), r.reason());
        }
        boolean ar = !r.lang().equals("FR");
        jdbc.update("""
                insert into sub_contract_text (id, org_id, contract_id, number, version_id, lang, counts, title, body, title_ar, body_ar, extra, prices, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """, r.id(), me.getOrgId(), contractId, last + 1, m.now().id(), r.lang(), r.lang().equals("BOTH") ? r.counts() : r.lang(), f.title(), f.body(), ar ? f.titleAr() : null, ar ? f.bodyAr() : null,
                ContractModels.text(r.extra(), 4000), json.writeValueAsString(prices(g)), me.getId());
        audit.log("CONTRACT_TEXT_MADE", "sub_contract", contractId, "{\"number\":" + (last + 1) + "}");
    }

    @Transactional(readOnly = true)
    public byte[] pdf(AppUser me, UUID contractId, UUID textId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        boolean draft = draft(proofs.stored(me, contractId));
        String company = jdbc.queryForObject("select coalesce(c.raison_sociale, o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId());
        Paper p = jdbc.query("""
                select t.number, t.lang, t.counts, t.title, t.body, t.title_ar, t.body_ar, t.extra, t.prices::text, m.code is not null and v.lawyer_on is null
                  from sub_contract_text t join sub_model_version v on v.id = t.version_id join sub_model m on m.id = v.model_id where t.id = ? and t.contract_id = ? and t.org_id = ?
                """, (rs, n) -> new Paper(h.reference(), company, h.partyName(), rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getString(8), json.readValue(rs.getString(9), Prices.class), draft, rs.getBoolean(10)), textId, contractId, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CONTRACT_TEXT_NOT_FOUND", "Texte introuvable."));
        return ContractPdf.write(p);
    }

    /** CM6. */
    private static boolean draft(ContractProofs.Stored k) { return k.signedAt() == null || k.contractDocument() == null; }

    /** CM10: the last text, filled again with the same version, is no longer the same. */
    private boolean changed(AppUser me, UUID textId, Given g, Values v) {
        return Boolean.TRUE.equals(jdbc.query("select v.id, v.number, v.title, v.body, v.title_ar, v.body_ar, t.title, t.body, t.body_ar, t.prices::text from sub_contract_text t join sub_model_version v on v.id = t.version_id where t.id = ?", rs -> {
            rs.next();
            Filled f = fill(new ContractModels.Version(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), null, null, null, null), v);
            return !f.title().equals(rs.getString(7)) || !f.body().equals(rs.getString(8)) || rs.getString(9) != null && !Objects.equals(f.bodyAr(), rs.getString(9))
                    || !json.readTree(rs.getString(10)).equals(json.readTree(json.writeValueAsString(prices(g))));
        }, textId));
    }

    private static Prices prices(Given g) { return new Prices(g.h().priceBasis(), g.h().vatRate(), g.lines(), ContractPlaces.total(g.lines(), g.h().priceBasis(), g.h().vatRate())); }

    private static Filled fill(ContractModels.Version m, Values v) {
        Set<String> left = new LinkedHashSet<>();
        String kept = ContractPlaces.keep(m.body(), v.silent().keySet(), left);
        Set<String> said = new LinkedHashSet<>();
        for (String s : left) said.add(v.silent().get(s));
        return new Filled(TextFill.fill(m.title(), v.fr()), TextFill.fill(kept, v.fr()), m.titleAr() == null ? null : TextFill.fill(m.titleAr(), v.ar()),
                m.bodyAr() == null ? null : TextFill.fill(ContractPlaces.keep(m.bodyAr(), v.silent().keySet(), new LinkedHashSet<>()), v.ar()), TextFill.missing(m.title() + "\n" + kept, v.fr()), said);
    }

    private Given given(AppUser me, Header h) {
        Side company = jdbc.query("select coalesce(c.raison_sociale, o.name), c.matricule_fiscal, nullif(concat_ws(', ', c.adresse, c.ville), '') from organization o left join company_profile c on c.org_id = o.id where o.id = ?",
                (rs, n) -> new Side(rs.getString(1), rs.getString(2), rs.getString(3)), me.getOrgId()).getFirst();
        Side other = jdbc.query("select name, tax_id, nullif(concat_ws(', ', address, city), '') from party where id = ? and org_id = ?", (rs, n) -> new Side(rs.getString(1), rs.getString(2), rs.getString(3)), h.partyId(), me.getOrgId()).getFirst();
        String market = jdbc.queryForList("select reference from mkt_market where org_id = ? and project_id = ? and archived_at is null order by created_at desc limit 1", String.class, me.getOrgId(), h.projectId()).stream().filter(Objects::nonNull).findFirst().orElse(null);
        // an avenant has its own paper: the text of the contract keeps the lines of the contract
        List<Line> lines = jdbc.query("select position, code, designation, unit, quantity, unit_price from sub_contract_line where contract_id = ? and org_id = ? and amendment_id is null order by position",
                (rs, n) -> new Line(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6), Account.money(rs.getBigDecimal(5).multiply(rs.getBigDecimal(6)))), h.id(), me.getOrgId());
        SupplyTerms.Table t = supply.of(me.getOrgId(), h.id(), h.projectId());
        return new Given(company, other, market, h, lines, ContractFacts.now(facts.all(me.getOrgId(), h.id()), LocalDate.now(SubcontractAccess.TUNIS)), t == null ? List.of() : t.terms(), papers.page(me, h.id()).guarantee());
    }
}
