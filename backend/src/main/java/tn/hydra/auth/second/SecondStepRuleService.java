package tn.hydra.auth.second;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T120 (DE1): what the company asks, and who already has it. */
@Service
public class SecondStepRuleService {

    private static final Set<String> WHO = Set.of("NOBODY", "SENSITIVE", "ALL");
    private static final int MAX_DAYS = 90;

    /** canReset: not the owner, not me, and it is on. */
    public record Person(UUID id, String name, boolean on, boolean required, boolean canReset) {}

    public record Rule(String who, int deviceDays, List<Person> people) {}

    public record Change(String who, Integer deviceDays) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SecondStepService steps;
    private final EventLogService audit;

    public SecondStepRuleService(JdbcTemplate jdbc, AppUserRepository users, SecondStepService steps, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.steps = steps;
        this.audit = audit;
    }

    public Rule read(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        String who = jdbc.queryForList("select who from second_step_setting where org_id = ?", String.class, me.getOrgId()).stream().findFirst().orElse("NOBODY");
        List<UUID> on = jdbc.queryForList("select user_id from second_step where confirmed_at is not null", UUID.class);
        List<Person> people = jdbc.queryForList("select id from app_user where org_id = ? and is_active order by full_name", UUID.class, me.getOrgId()).stream()
                .map(id -> users.findById(id).orElseThrow())
                .map(u -> new Person(u.getId(), u.getFullName(), on.contains(u.getId()), steps.required(u), on.contains(u.getId()) && !Boolean.TRUE.equals(u.getIsOwner()) && !u.getId().equals(me.getId())))
                .toList();
        return new Rule(who, steps.deviceDays(me), people);
    }

    /** DE1: who asks it of the others has it first. It counts from the next sign-in of each person. */
    @Transactional
    public Rule change(Authentication auth, Change c) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (c == null || c.who() == null || !WHO.contains(c.who()) || c.deviceDays() == null || c.deviceDays() < 0 || c.deviceDays() > MAX_DAYS) {
            throw new BadRequestException("SECOND_STEP_RULE", "Choisissez qui est concerné, et une durée de 0 à " + MAX_DAYS + " jours.");
        }
        if (!"NOBODY".equals(c.who()) && !steps.isOn(me.getId())) {
            throw new BusinessRuleException("SECOND_STEP_FIRST_YOU", "Activez d'abord la connexion en deux étapes pour vous, dans « Mon compte ». Vous verrez ce que vous demandez aux autres.");
        }
        jdbc.update("""
                insert into second_step_setting (org_id, who, device_days, updated_by) values (?, ?, ?, ?)
                on conflict (org_id) do update set who = excluded.who, device_days = excluded.device_days, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), c.who(), c.deviceDays(), me.getId());
        // A shorter time counts for the devices already known.
        jdbc.update("update known_device set expires_at = created_at + make_interval(days => ?) where expires_at > created_at + make_interval(days => ?)", c.deviceDays(), c.deviceDays());
        audit.log("SECOND_STEP_RULE", "second_step_setting", me.getOrgId(), "{\"who\":\"" + c.who() + "\",\"days\":" + c.deviceDays() + "}");
        return read(auth);
    }
}
