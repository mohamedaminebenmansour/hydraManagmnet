package tn.hydra.subcontract;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** T179 (CM1, CM3, CM7, CM8): the contract texts of the company and their versions. */
@Service
public class ContractModels {

    /** What the model writes now. lawyerOn: the day a person said that the lawyer read this version. */
    public record Version(UUID id, int number, String title, String body, String titleAr, String bodyAr, LocalDate lawyerOn, String lawyerBy, String by, LocalDate on) {}

    /** starting: a text of HYDRA that no lawyer read yet. used: how many contracts were made with any of its versions. figures: numbers typed in the text (CM3). */
    public record Model(UUID id, String label, boolean active, boolean starting, int used, List<String> figures, Version now) {}

    public record Setting(String lang, String counts) {}

    public record Page(List<Model> models, Setting setting, List<String> places, boolean canWrite) {}

    /** number: the version the person read. Another one came meanwhile: refused. */
    public record SaveRequest(String label, String title, String body, String titleAr, String bodyAr, Integer number) {}

    static final List<String> LANGS = List.of("FR", "AR", "BOTH");

    /** A figure outside braces and outside « Article {n} ». */
    private static final Pattern PLACE = Pattern.compile("\\{[^{}\\n]*}"), FIGURE = Pattern.compile("\\d+(?:[.,]\\d+)?(?:\\s?(?:%|‰|TND|jours?|mois|أيام|يوما|دينار))?");

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public ContractModels(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional
    public Page page(AppUser me) {
        Boolean may = Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?)", Boolean.class, me.getId(), SubcontractAccess.VALIDATE));
        return new Page(of(me.getOrgId()), setting(me.getOrgId()), ContractPlaces.NAMES, may);
    }

    /** The models of the company, the starting texts first; a company that never opened them receives them now. */
    @Transactional
    public List<Model> of(UUID org) {
        for (StartingTexts.Text t : StartingTexts.ALL) {
            // a model of the company with the same name keeps its name: the starting text is then not added
            jdbc.query("""
                    with m as (insert into sub_model (org_id, code, label) select ?, ?, ? where not exists (select 1 from sub_model where org_id = ? and code = ?) on conflict do nothing returning id)
                    insert into sub_model_version (org_id, model_id, number, title, body, title_ar, body_ar) select ?, m.id, 1, ?, ?, ?, ? from m returning id
                    """, rs -> null, org, t.code(), t.label(), org, t.code(), org, t.title(), t.body(), t.titleAr(), t.bodyAr());
        }
        return jdbc.query("""
                select m.id, m.label, m.active, m.code is not null and v.lawyer_on is null,
                       (select count(distinct t.contract_id) from sub_contract_text t join sub_model_version x on x.id = t.version_id where x.model_id = m.id),
                       v.id, v.number, v.title, v.body, v.title_ar, v.body_ar, v.lawyer_on, coalesce(l.full_name, l.email), coalesce(u.full_name, u.email), v.created_at
                  from sub_model m join lateral (select * from sub_model_version x where x.model_id = m.id order by x.number desc limit 1) v on true
                  left join app_user l on l.id = v.lawyer_by left join app_user u on u.id = v.created_by
                 where m.org_id = ? order by m.active desc, array_position(array['POSE', 'SUPPLY', 'LABOUR', 'WORKS'], m.code), m.label
                """, (rs, n) -> new Model(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), rs.getBoolean(4), rs.getInt(5), figures(rs.getString(9) + "\n" + (rs.getString(11) == null ? "" : rs.getString(11))),
                new Version(rs.getObject(6, UUID.class), rs.getInt(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), SubcontractAccess.day(rs.getDate(12)), rs.getString(13), rs.getString(14),
                        rs.getObject(15, java.time.OffsetDateTime.class).atZoneSameInstant(SubcontractAccess.TUNIS).toLocalDate())), org);
    }

    public Setting setting(UUID org) {
        return jdbc.query("select lang, counts from sub_text_setting where org_id = ?", (rs, n) -> new Setting(rs.getString(1), rs.getString(2)), org).stream().findFirst().orElse(new Setting("FR", "FR"));
    }

    @Transactional
    public void setting(AppUser me, Setting s) {
        if (s == null || !LANGS.contains(s.lang()) || !List.of("FR", "AR").contains(s.counts())) throw new BadRequestException("CONTRACT_LANG", "Choisissez français, arabe ou les deux, et le texte qui compte.");
        jdbc.update("insert into sub_text_setting (org_id, lang, counts, updated_by) values (?, ?, ?, ?) on conflict (org_id) do update set lang = excluded.lang, counts = excluded.counts, updated_by = excluded.updated_by, updated_at = now()",
                me.getOrgId(), s.lang(), s.counts(), me.getId());
        audit.log("CONTRACT_TEXT_SETTING", "sub_text_setting", me.getOrgId(), "{}");
    }

    /** CM1: id null, a new model; else a new version, only when something changed. */
    @Transactional
    public UUID save(AppUser me, UUID id, SaveRequest r) {
        if (r == null) throw new BadRequestException("CONTRACT_MODEL_EMPTY", "Écrivez le modèle.");
        String label = need(r.label(), 80, "Le nom du modèle"), title = need(r.title(), 200, "Le titre"), body = need(r.body(), 40000, "Le texte"), titleAr = text(r.titleAr(), 200), bodyAr = text(r.bodyAr(), 40000);
        if ((titleAr == null) != (bodyAr == null)) throw new BadRequestException("CONTRACT_MODEL_ARABIC", "En arabe, écrivez le titre et le texte, ou aucun des deux.");
        List<String> unknown = unknown(title + body + (titleAr == null ? "" : titleAr + bodyAr));
        if (!unknown.isEmpty()) throw new BadRequestException("CONTRACT_MODEL_PLACE", "HYDRA ne connaît pas : " + String.join(", ", unknown) + ". Choisissez un mot de la liste.");
        UUID model = id;
        int number = 1;
        try {
            if (id == null) {
                model = jdbc.queryForObject("insert into sub_model (org_id, label, created_by) values (?, ?, ?) returning id", UUID.class, me.getOrgId(), label, me.getId());
            } else {
                one(me, id);                                                                        // locked: two people cannot write the same version
                Version now = of(me.getOrgId()).stream().filter(m -> m.id().equals(id)).findFirst().orElseThrow().now();
                if (r.number() == null || r.number() != now.number()) throw new BusinessRuleException("CONTRACT_MODEL_OLD", "Une autre personne vient d'enregistrer la version " + now.number() + ". Rechargez la page, puis recommencez.");
                jdbc.update("update sub_model set label = ? where id = ? and label <> ?", label, id, label);
                if (title.equals(now.title()) && body.equals(now.body()) && java.util.Objects.equals(titleAr, now.titleAr()) && java.util.Objects.equals(bodyAr, now.bodyAr())) return id;
                number = now.number() + 1;
            }
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("CONTRACT_MODEL_EXISTS", "Un modèle porte déjà ce nom.");
        }
        jdbc.update("insert into sub_model_version (org_id, model_id, number, title, body, title_ar, body_ar, created_by) values (?, ?, ?, ?, ?, ?, ?, ?)", me.getOrgId(), model, number, title, body, titleAr, bodyAr, me.getId());
        audit.log("CONTRACT_MODEL_SAVED", "sub_model", model, "{\"version\":" + number + "}");
        return model;
    }

    @Transactional
    public void active(AppUser me, UUID id, boolean active) {
        one(me, id);
        jdbc.update("update sub_model set active = ? where id = ?", active, id);
        audit.log(active ? "CONTRACT_MODEL_BACK" : "CONTRACT_MODEL_STOPPED", "sub_model", id, "{}");
    }

    /** CM7: said by a person, for the version they see. */
    @Transactional
    public void lawyer(AppUser me, UUID id, LocalDate on, Integer number) {
        one(me, id);
        if (on == null || on.isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || on.getYear() < 2000) throw new BadRequestException("CONTRACT_MODEL_LAWYER", "Indiquez le jour où l'avocat a lu ce texte, pas dans le futur.");
        if (jdbc.update("""
                update sub_model_version set lawyer_on = ?, lawyer_by = ? where model_id = ? and number = ? and lawyer_on is null and number = (select max(number) from sub_model_version where model_id = ?)
                """, Date.valueOf(on), me.getId(), id, number, id) == 0) {
            throw new BusinessRuleException("CONTRACT_MODEL_OLD", "Cette version a changé, ou c'est déjà dit. Rechargez la page.");
        }
        audit.log("CONTRACT_MODEL_LAWYER", "sub_model", id, "{\"version\":" + number + ",\"on\":\"" + on + "\"}");
    }

    private void one(AppUser me, UUID id) {
        if (jdbc.queryForList("select 1 from sub_model where id = ? and org_id = ? for update", id, me.getOrgId()).isEmpty()) throw new ResourceNotFoundException("CONTRACT_MODEL_NOT_FOUND", "Modèle introuvable.");
    }

    /** CM3: « 10 % », « 30 jours »: a number that may one day not be the one of the contract. */
    static List<String> figures(String text) {
        Matcher m = FIGURE.matcher(PLACE.matcher(text).replaceAll(" "));
        LinkedHashSet<String> out = new LinkedHashSet<>();
        while (m.find()) out.add(m.group().trim());
        return List.copyOf(out);
    }

    static List<String> unknown(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = PLACE.matcher(text);
        while (m.find()) if (!ContractPlaces.NAMES.contains(m.group().toLowerCase(java.util.Locale.ROOT)) && !out.contains(m.group())) out.add(m.group());
        return out;
    }

    private static String need(String s, int most, String what) {
        String t = text(s, most);
        if (t == null || t.length() < 2) throw new BadRequestException("CONTRACT_MODEL_EMPTY", what + " est vide.");
        return t;
    }

    static String text(String s, int most) {
        String t = s == null ? "" : s.replace("\r\n", "\n").strip();
        if (t.length() > most) throw new BadRequestException("CONTRACT_MODEL_LONG", "Le texte est trop long : " + most + " lettres au plus.");
        return t.isEmpty() ? null : t;
    }
}
