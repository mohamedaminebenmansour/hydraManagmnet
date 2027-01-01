package tn.hydra.cash.voucher;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.PaymentMode;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.9 (D150): each company chooses its payment modes, the fields each one asks, the proof it needs, and the look of its
 * bon. A mode belongs to a fixed family ({@link PaymentMode}): the RIB control, the visa rules and the month checks only
 * know the family, so a company can add « Traite » or « Paiement mobile » without touching them.
 */
@Service
public class PaymentModes {

    /** key "ref" is the reference of the payment (cheque or transfer number), also used to match the bank line. */
    public record Field(String key, String label, String type, boolean required, List<String> options) {}

    public record Mode(UUID id, String kind, String label, String proof, boolean active, List<Field> fields) {}

    /** own (T432): the company writes its own paper by hand; its number is the number of the bon. fields: asked for every mode. hidden: blocks the company does not want on its bon. */
    public record Settings(String title, String footer, String paper, List<String> hidden, List<Field> fields,
                           List<Mode> modes, int version, Boolean own) {
        /** HYDRA makes the bon: what a company that never chose has, and what an older page sends. */
        public Settings(String title, String footer, String paper, List<String> hidden, List<Field> fields, List<Mode> modes, int version) {
            this(title, footer, paper, hidden, fields, modes, version, null);
        }
    }

    /** What the person chose and typed on the payment. */
    public record Choice(UUID modeId, Map<String, String> details) {}

    public record Detail(String label, String value) {}

    /** The choice, checked: what the payment and the bon keep. */
    public record Resolved(UUID modeId, String kind, String label, String proof, String reference, List<Detail> details) {}

    static final String REF = "ref";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> PROOFS = Set.of("SIGNED", "BANK", "DOCUMENT", "NONE");
    private static final Set<String> TYPES = Set.of("TEXT", "NUMBER", "DATE", "CHOICE");
    private static final Set<String> BLOCKS = Set.of("COMPANY", "WORDS", "INVOICE", "LOT", "RIB", "NOTE");
    private static final int MAX_MODES = 30;
    private static final int MAX_FIELDS = 8;

    private static final List<Mode> DEFAULTS = List.of(
            new Mode(null, "ESPECE", "Espèces", "SIGNED", true, List.of()),
            new Mode(null, "CHEQUE", "Chèque", "BANK", true, List.of(
                    text(REF, "N° du chèque", true), text("banque", "Banque", false), date("date-cheque", "Date du chèque"))),
            new Mode(null, "VIREMENT", "Virement", "BANK", true, List.of(text(REF, "Référence du virement", false))),
            new Mode(null, "VERSEMENT", "Versement", "DOCUMENT", true, List.of(text(REF, "N° du bordereau de versement", false))),
            new Mode(null, "AUTRE", "Traite", "BANK", true, List.of(
                    text(REF, "N° de la traite", true), text("banque", "Banque", false), date("echeance", "Échéance"))),
            new Mode(null, "MANDAT", "Mandat", "DOCUMENT", true, List.of(text(REF, "Référence du mandat", false))),
            new Mode(null, "AUTRE", "Autre", "DOCUMENT", true, List.of(text(REF, "Référence", false))));

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public PaymentModes(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** The settings of the company; the usual modes are created the first time, so nobody has to set anything up. */
    @Transactional
    public Settings settings(AppUser me) {
        List<Settings> look = jdbc.query("select * from payment_voucher_setting where org_id = ?", (rs, i) -> new Settings(
                rs.getString("title"), rs.getString("footer"), rs.getString("paper"),
                List.of((String[]) rs.getArray("hidden").getArray()), fields(rs), null, rs.getInt("version"), rs.getBoolean("own_paper")), me.getOrgId());
        Settings s = look.isEmpty() ? new Settings("BON POUR PAIEMENT", null, "A5", List.of(), List.of(), null, 0, false) : look.get(0);
        return new Settings(s.title(), s.footer(), s.paper(), s.hidden(), s.fields(), modes(me), s.version(), s.own());
    }

    /** OP1: this company writes its bon by hand. */
    public boolean own(UUID orgId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from payment_voucher_setting where org_id = ? and own_paper)", Boolean.class, orgId));
    }

    private List<Mode> modes(AppUser me) {
        List<Mode> list = load(me.getOrgId());
        if (!list.isEmpty()) return list;
        int order = 0;
        for (Mode m : DEFAULTS) {
            jdbc.update("""
                    insert into payment_mode_def (org_id, kind, label, proof, fields, active, sort_order)
                    values (?, ?, ?, ?, ?::jsonb, true, ?) on conflict do nothing
                    """, me.getOrgId(), m.kind(), m.label(), m.proof(), JSON.writeValueAsString(m.fields()), order++);
        }
        return load(me.getOrgId());
    }

    private List<Mode> load(UUID orgId) {
        return jdbc.query("select * from payment_mode_def where org_id = ? order by sort_order, label", (rs, i) -> new Mode(
                rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("label"), rs.getString("proof"),
                rs.getBoolean("active"), fields(rs)), orgId);
    }

    /** Replaces the settings. The order of the list is the order on the screen. A mode is hidden, never deleted. */
    @Transactional
    public Settings save(AppUser me, Settings req) {
        if (req == null || req.modes() == null) throw new BadRequestException("SETTINGS_REQUIRED", "Réglages manquants.");
        String title = required(req.title(), 60, "Indiquez le titre du bon.");
        String footer = optional(req.footer(), 300);
        if (!Set.of("A4", "A5").contains(String.valueOf(req.paper()))) {
            throw new BadRequestException("PAPER_INVALID", "Choisissez le format A4 ou A5.");
        }
        List<String> hidden = req.hidden() == null ? List.of() : req.hidden();
        if (!BLOCKS.containsAll(hidden)) throw new BadRequestException("BLOCK_UNKNOWN", "Bloc du bon inconnu.");
        List<Field> common = check(req.fields(), "Champs de tous les bons", false);

        jdbc.update("insert into payment_voucher_setting (org_id) values (?) on conflict (org_id) do nothing", me.getOrgId());
        int version = jdbc.queryForObject("select version from payment_voucher_setting where org_id = ? for update",
                Integer.class, me.getOrgId());
        if (version != req.version()) {
            throw new BusinessRuleException("SETTINGS_CHANGED",
                    "Une autre personne vient de changer ces réglages. Rechargez la page, puis recommencez.");
        }
        saveModes(me, req.modes());
        jdbc.update("""
                update payment_voucher_setting set title = ?, footer = ?, paper = ?, hidden = string_to_array(?, ','),
                       fields = ?::jsonb, own_paper = coalesce(?, own_paper), version = version + 1, updated_by = ?, updated_at = now() where org_id = ?
                """, title, footer, req.paper(), String.join(",", new HashSet<>(hidden)), JSON.writeValueAsString(common), req.own(),
                me.getId(), me.getOrgId());
        audit.log("PAYMENT_SETTINGS_SAVED", "organization", me.getOrgId(), "{\"modes\":" + req.modes().size() + (req.own() == null ? "" : ",\"ownPaper\":" + req.own()) + "}");
        return settings(me);
    }

    private void saveModes(AppUser me, List<Mode> wanted) {
        Map<UUID, Mode> known = new java.util.HashMap<>();
        modes(me).forEach(m -> known.put(m.id(), m));
        if (wanted.size() > MAX_MODES) throw new BadRequestException("TOO_MANY", "Au maximum " + MAX_MODES + " modes de paiement.");
        if (wanted.stream().noneMatch(Mode::active)) {
            throw new BadRequestException("NO_ACTIVE_MODE", "Gardez au moins un mode de paiement actif.");
        }
        Set<String> labels = new HashSet<>();
        // The names are free first: two modes may exchange theirs in one save.
        jdbc.update("update payment_mode_def set label = left(id::text, 60) where org_id = ?", me.getOrgId());
        int order = 0;
        for (Mode m : wanted) {
            String label = required(m.label(), 60, "Donnez un nom à chaque mode de paiement.");
            if (!labels.add(label.toLowerCase(Locale.ROOT))) {
                throw new BadRequestException("LABEL_TWICE", "Deux modes s'appellent « " + label + " ».");
            }
            if (!PROOFS.contains(String.valueOf(m.proof()))) {
                throw new BadRequestException("PROOF_INVALID", "Choisissez le justificatif attendu pour « " + label + " ».");
            }
            String fields = JSON.writeValueAsString(check(m.fields(), label, true));
            if (m.id() == null) {
                jdbc.update("""
                        insert into payment_mode_def (org_id, kind, label, proof, fields, active, sort_order, created_by)
                        values (?, ?, ?, ?, ?::jsonb, ?, ?, ?)
                        """, me.getOrgId(), kind(m.kind()), label, m.proof(), fields, m.active(), order++, me.getId());
                continue;
            }
            Mode old = known.remove(m.id());
            if (old == null) throw new BadRequestException("MODE_UNKNOWN", "Mode de paiement inconnu : « " + label + " ».");
            if (!old.kind().equals(m.kind())) {
                throw new BusinessRuleException("KIND_FROZEN", "La famille de « " + label
                        + " » ne change plus : masquez ce mode et créez-en un autre.");
            }
            jdbc.update("""
                    update payment_mode_def set label = ?, proof = ?, fields = ?::jsonb, active = ?, sort_order = ?
                     where id = ? and org_id = ?
                    """, label, m.proof(), fields, m.active(), order++, m.id(), me.getOrgId());
        }
        if (!known.isEmpty()) {
            throw new BadRequestException("MODE_MISSING", "Un mode de paiement ne se supprime pas : masquez-le.");
        }
    }

    /**
     * Checks the choice of the person. Without a choice (old screens, voucher from the site) the first active mode of the
     * family is taken, and nothing is refused: only the payment screen knows the fields.
     */
    @Transactional
    public Resolved resolve(AppUser me, Choice choice, String kind, String reference, boolean bank) {
        Settings s = settings(me);
        if (choice == null || choice.modeId() == null) {
            String family = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
            Mode m = s.modes().stream().filter(x -> x.active() && x.kind().equals(family)
                    && !("AUTRE".equals(family) && !"Autre".equalsIgnoreCase(x.label()))).findFirst().orElse(null);
            String ref = optional(reference, 100);
            String refLabel = m == null ? "Référence" : m.fields().stream().filter(f -> REF.equals(f.key()))
                    .map(Field::label).findFirst().orElse("Référence");
            return new Resolved(m == null ? null : m.id(), kind, m != null ? m.label() : familyLabel(family),
                    m != null ? m.proof() : bank ? "BANK" : "SIGNED", reference,
                    ref == null ? List.of() : List.of(new Detail(refLabel, ref)));
        }
        Mode m = s.modes().stream().filter(x -> x.id().equals(choice.modeId()) && x.active()).findFirst().orElseThrow(() ->
                new BadRequestException("MODE_UNKNOWN", "Ce mode de paiement n'est plus disponible. Choisissez-en un autre."));
        Map<String, String> typed = choice.details() == null ? Map.of() : choice.details();
        List<Detail> details = new ArrayList<>();
        String ref = null;
        List<Field> all = new ArrayList<>(m.fields());
        all.addAll(s.fields());
        for (Field f : all) {
            String v = value(f, typed.get(f.key()));
            if (v == null) continue;
            if (REF.equals(f.key())) ref = v;
            details.add(new Detail(f.label(), v));
        }
        return new Resolved(m.id(), m.kind(), m.label(), m.proof(), ref, details);
    }

    private static String value(Field f, String raw) {
        String v = raw == null || raw.isBlank() ? null : raw.trim();
        if (v == null) {
            if (f.required()) throw new BadRequestException("FIELD_REQUIRED", "Remplissez « " + f.label() + " ».");
            return null;
        }
        if (v.length() > 100) throw new BadRequestException("FIELD_TOO_LONG", "« " + f.label() + " » : 100 caractères au maximum.");
        try {
            return switch (f.type()) {
                case "DATE" -> LocalDate.parse(v).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
                case "NUMBER" -> new BigDecimal(v.replace(" ", "").replace(',', '.')).toPlainString().replace('.', ',');
                case "CHOICE" -> {
                    if (!f.options().contains(v)) throw new IllegalArgumentException(v);
                    yield v;
                }
                default -> v;
            };
        } catch (DateTimeParseException | IllegalArgumentException e) {
            throw new BadRequestException("FIELD_INVALID", "« " + f.label() + " » : valeur incorrecte.");
        }
    }

    private static List<Field> check(List<Field> fields, String where, boolean refAllowed) {
        if (fields == null) return List.of();
        if (fields.size() > MAX_FIELDS) {
            throw new BadRequestException("TOO_MANY", "« " + where + " » : au maximum " + MAX_FIELDS + " champs.");
        }
        Set<String> keys = new HashSet<>();
        Set<String> labels = new HashSet<>();
        List<Field> out = new ArrayList<>();
        for (Field f : fields) {
            String label = required(f.label(), 60, "« " + where + " » : donnez un nom à chaque champ.");
            if (!labels.add(label.toLowerCase(Locale.ROOT))) {
                throw new BadRequestException("LABEL_TWICE", "« " + where + " » : deux champs s'appellent « " + label + " ».");
            }
            if (!TYPES.contains(String.valueOf(f.type()))) throw new BadRequestException("TYPE_INVALID", "Type de champ inconnu.");
            List<String> options = !"CHOICE".equals(f.type()) || f.options() == null ? List.of()
                    : f.options().stream().filter(o -> o != null && !o.isBlank()).map(String::trim).distinct().limit(30).toList();
            if ("CHOICE".equals(f.type()) && options.isEmpty()) {
                throw new BadRequestException("OPTIONS_REQUIRED", "« " + label + " » : écrivez les choix possibles.");
            }
            // A field of every bon never hides a field of the mode: its key has its own prefix.
            String key = refAllowed && REF.equals(f.key()) ? REF : (refAllowed ? "m-" : "c-") + slug(label);
            while (!keys.add(key)) key += "x";
            out.add(new Field(key, label, f.type(), f.required(), options));
        }
        return out;
    }

    private static String slug(String label) {
        String s = Normalizer.normalize(label, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return s.isEmpty() ? "champ" : s;
    }

    private static String kind(String raw) {
        try {
            PaymentMode k = PaymentMode.from(raw);
            if (k != null) return k.name();
        } catch (IllegalArgumentException ignored) {
            // falls to the message below
        }
        throw new BadRequestException("KIND_INVALID", "Choisissez la famille du mode de paiement.");
    }

    private static String familyLabel(String family) {
        try {
            PaymentMode k = PaymentMode.from(family);
            return k == null ? null : k.label();
        } catch (IllegalArgumentException e) {
            return null;                                            // the payment itself refuses it
        }
    }

    private static String required(String v, int max, String message) {
        String s = optional(v, max);
        if (s == null) throw new BadRequestException("REQUIRED", message);
        return s;
    }

    private static String optional(String v, int max) {
        if (v == null || v.isBlank()) return null;
        if (v.trim().length() > max) throw new BadRequestException("TOO_LONG", "Texte trop long (" + max + " caractères au maximum).");
        return v.trim();
    }

    private static List<Field> fields(ResultSet rs) throws SQLException {
        return JSON.readValue(rs.getString("fields"), new TypeReference<List<Field>>() {});
    }

    static List<Detail> details(String json) {
        return JSON.readValue(json, new TypeReference<List<Detail>>() {});
    }

    static String json(List<Detail> details) {
        return JSON.writeValueAsString(details);
    }

    private static Field text(String key, String label, boolean required) {
        return new Field(key, label, "TEXT", required, List.of());
    }

    private static Field date(String key, String label) {
        return new Field(key, label, "DATE", false, List.of());
    }
}
