package tn.hydra.user;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;

import java.util.List;

/** T308: a new person keeps the phone and the « Fonction » typed for them. A wrong one is said before anything is written. */
@Service
public class NewPerson {

    private final UserService users;
    private final JdbcTemplate jdbc;

    public NewPerson(UserService users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional
    public UserService.UserResponse create(Authentication auth, String fullName, String email, String password, List<String> roleCodes, String overrideReason,
                                           boolean sendInvitation, String phone, String jobTitle) {
        String tel = phone(phone), job = job(jobTitle);
        UserService.UserResponse r = users.createUser(auth, fullName, email, password, roleCodes, overrideReason, sendInvitation);
        if (tel == null && job == null) return r;
        jdbc.update("update app_user set phone = ?, job_title = ? where id = ?", tel, job, r.id());
        return r.with(tel, job);
    }

    static String phone(String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.isEmpty()) return null;
        if (!t.matches("[+0-9 ]{8,20}")) throw new BusinessRuleException("INVALID_PHONE", "Téléphone invalide (8 à 20 chiffres, espaces ou +)");
        return t;
    }

    static String job(String typed) {
        String t = typed == null ? "" : typed.trim();
        if (t.length() > 80) throw new BusinessRuleException("INVALID_JOB_TITLE", "La fonction ne peut pas dépasser 80 caractères");
        return t.isEmpty() ? null : t;
    }
}
