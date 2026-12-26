package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** T95 (LR1, LR9): how the company writes its numbers, and its usual delays. */
@Service
public class LetterSettings {

    /** next: the number the next letter of this year takes. A company that already keeps a register on paper types its own; it can only go up. */
    public record Settings(String prefix, String inPrefix, String numberStyle, int stampDays, int answerDays, String signatory, int next, String example, Integer remindDays, Integer silentDays, String remindLang, int version) {}

    private static final String OUT = "LTO", IN = "LTI";

    private final JdbcTemplate jdbc;
    private final DocumentNumbering numbers;
    private final EventLogService audit;

    public LetterSettings(JdbcTemplate jdbc, DocumentNumbering numbers, EventLogService audit) {
        this.jdbc = jdbc;
        this.numbers = numbers;
        this.audit = audit;
    }

    public Settings of(UUID org) {
        int year = LetterWords.today().getYear(), next = last(org, year) + 1;
        return jdbc.query("select prefix, in_prefix, number_style, stamp_days, answer_days, signatory, version, remind_days, silent_days, remind_lang from let_setting where org_id = ?",
                (rs, n) -> new Settings(rs.getString(1), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getInt(5), rs.getString(6), next, LetterRules.number(rs.getString(3), rs.getString(1), year, next), rs.getInt(8), rs.getInt(9), rs.getString(10),
                        rs.getInt(7)), org).stream().findFirst()
                .orElseGet(() -> new Settings("COU", "ARR", "PREFIX_YEAR", 3, 15, "Le Gérant", next, LetterRules.number("PREFIX_YEAR", "COU", year, next), 7, 7, "FR", 0));
    }

    private int last(UUID org, int year) {
        return jdbc.queryForList("select last_value from doc_number_series where org_id = ? and doc_type = ? and year = ?", Integer.class, org, OUT, year).stream().findFirst().orElse(0);
    }

    /** Inside the transaction that numbers the letter: no double number, no gap. */
    String take(UUID org, boolean out, int year) {
        Settings s = of(org);
        String prefix = out ? s.prefix() : s.inPrefix();
        int n = numbers.take(org, out ? OUT : IN, year, prefix);
        // An arrival always shows its prefix: « 021/2026 » alone would look like one of our own letters.
        return out ? LetterRules.number(s.numberStyle(), prefix, year, n) : LetterRules.number("PREFIX_YEAR", prefix, year, n);
    }

    @Transactional
    public void change(AppUser me, Settings s) {
        for (String p : new String[] {s.prefix(), s.inPrefix()}) if (p == null || !p.matches("[A-Z0-9]{1,8}")) throw new BadRequestException("LETTER_PREFIX", "Un préfixe a de 1 à 8 lettres majuscules ou chiffres.");
        if (!List.of("PREFIX_YEAR", "NUMBER_YEAR").contains(String.valueOf(s.numberStyle()))) throw new BadRequestException("LETTER_STYLE", "Choisissez comment le numéro s'écrit.");
        LetterService.days(s.stampDays());
        LetterService.days(s.answerDays());
        Settings now = of(me.getOrgId());                                      // a field the page does not know yet keeps its value
        int remind = s.remindDays() == null ? now.remindDays() : s.remindDays(), silent = s.silentDays() == null ? now.silentDays() : s.silentDays();
        if (remind < 1 || remind > 90 || silent < 1 || silent > 90) throw new BadRequestException("LETTER_REMIND_DAYS", "Pour les relances, un délai est un nombre de jours entre 1 et 90.");
        String lang = s.remindLang() == null ? now.remindLang() : s.remindLang();
        if (!List.of("FR", "AR").contains(lang)) throw new BadRequestException("REMIND_LANG", "Choisissez français ou arabe.");
        String signatory = LetterService.need(s.signatory(), 2, 120, "Le signataire");
        jdbc.update("insert into let_setting (org_id) values (?) on conflict (org_id) do nothing", me.getOrgId());
        if (jdbc.update("""
                update let_setting set prefix = ?, in_prefix = ?, number_style = ?, stamp_days = ?, answer_days = ?, signatory = ?, remind_days = ?, silent_days = ?, remind_lang = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where org_id = ? and version = ?
                """, s.prefix(), s.inPrefix(), s.numberStyle(), s.stampDays(), s.answerDays(), signatory, remind, silent, lang, me.getId(), me.getOrgId(), s.version()) == 0) {
            throw new BusinessRuleException("LETTER_SETTINGS_CHANGED", "Une autre personne vient de changer ces règles. Rechargez la page, puis recommencez.");
        }
        int year = LetterWords.today().getYear(), last = last(me.getOrgId(), year);
        if (s.next() < last + 1) throw new BadRequestException("LETTER_NEXT", "Le numéro " + last + " est déjà pris cette année : le prochain est au moins " + (last + 1) + ".");
        if (s.next() > 99_999) throw new BadRequestException("LETTER_NEXT", "Vérifiez le prochain numéro.");
        if (s.next() > last + 1) {
            jdbc.update("""
                    insert into doc_number_series (org_id, doc_type, year, prefix, last_value) values (?, ?, ?, ?, ?)
                    on conflict (org_id, doc_type, year) do update set last_value = greatest(doc_number_series.last_value, excluded.last_value), updated_at = now()
                    """, me.getOrgId(), OUT, year, s.prefix(), s.next() - 1);
        }
        audit.log("LETTER_SETTINGS_CHANGED", "let_setting", me.getOrgId(), "{}");
    }
}
