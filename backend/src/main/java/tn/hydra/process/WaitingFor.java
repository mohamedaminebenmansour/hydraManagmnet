package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import tn.hydra.user.AppUser;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/**
 * T184, T339: what waits for some persons of the company, by the one definition of « À faire » ({@link MyActionsSql}). What a person just did himself is not news for him.
 * The caller works inside the company.
 */
@Service
public class WaitingFor {

    /** id: the step of a visa, else the thing itself. since: when it reached this person: the step began, or somebody gave it. */
    public record Wait(UUID person, String subject, UUID id, Instant since) {}

    private final JdbcTemplate jdbc;

    WaitingFor(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** T411: how many lines wait in the whole company, by what they are about. */
    public Map<String, Integer> ofCompany(AppUser me) {
        List<Object> args = new ArrayList<>();
        Map<String, Integer> out = new HashMap<>();
        jdbc.query(MyActionsSql.company(me, args) + " select subject_type, count(*) from mine where bucket = 'TODO' group by 1", rs -> { out.put(rs.getString(1), rs.getInt(2)); }, args.toArray());
        return out;
    }

    /** Every step of every circuit, whatever it is about, and these other subjects. */
    public List<Wait> read(UUID org, UUID[] people, List<String> subjects) {
        List<Object> args = new ArrayList<>();
        String sql = MyActionsSql.some(org, people, args) + """
                , told as materialized (
                  select distinct on (entity_id) entity_id, created_at as at, user_id as who from event_log
                   where org_id = ? and created_at > now() - interval '3 days' and action in ('PROCESS_STEP_REASSIGNED', 'STEP_TO_REPLACEMENT', 'STEP_CLIMBED') order by entity_id, created_at desc)
                select m.person_id, m.subject_type, coalesce(m.step_instance_id, m.subject_id), greatest(m.started_at, given.at, tk.at)
                  from mine m
                  left join told given on given.entity_id = m.step_instance_id
                  left join process_instance i on i.id = m.instance_id
                  left join lateral (
                    select s.completed_by as who from process_step_instance s
                     where s.completed_by is not null and s.instance_id = coalesce(m.instance_id, (select r.id from process_instance r where m.subject_type = 'SITE_NEED' and r.project_id = m.project_id
                                                                                                    and r.status = 'COMPLETED' and r.subject_type = 'SITE_REQUEST' and r.subject_id = m.subject_id limit 1))
                     order by s.completed_at desc limit 1) before on true
                  -- a signalement reaches somebody when it is given, repaired, or opened again
                  left join lateral (
                    select c.created_at as at, c.author_id as who from ticket_comment c
                     where m.subject_type = 'PROBLEM' and c.org_id = ? and c.ticket_id = m.subject_id and (c.kind = 'SYSTEM' or c.kind = 'STATUS_CHANGE' and 'RESOLVED' in (c.from_status, c.to_status))
                     order by c.created_at desc limit 1) tk on true
                 where m.bucket = 'TODO' and m.started_at is not null and (m.instance_id is not null or m.subject_type = any(?))
                   and coalesce(given.who, tk.who, before.who, i.created_by) is distinct from m.person_id
                """;
        args.addAll(List.of(org, org));
        args.add(subjects.toArray(String[]::new));
        return jdbc.query(sql, (rs, i) -> new Wait(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant()), args.toArray());
    }
}
