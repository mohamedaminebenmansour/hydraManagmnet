package tn.hydra.process;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T184: what waits for some persons of the company, by the one definition of « À faire » ({@link MyActionsSql}). What a person began himself is not news for him.
 * The caller works inside the company.
 */
@Service
public class WaitingFor {

    /** id: the step of a visa, else the thing itself. since: when it began to wait. */
    public record Wait(UUID person, String subject, UUID id, Instant since) {}

    private final JdbcTemplate jdbc;

    WaitingFor(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Wait> read(UUID org, UUID[] people, List<String> subjects) {
        List<Object> args = new ArrayList<>();
        String sql = MyActionsSql.some(org, people, args) + """
                select person_id, subject_type, coalesce(step_instance_id, subject_id), started_at from mine
                 where bucket = 'TODO' and started_at is not null and subject_type = any(?)
                   and not exists (select 1 from process_instance o where o.id = instance_id and o.created_by = person_id)
                """;
        args.add(subjects.toArray(String[]::new));
        return jdbc.query(sql, (rs, i) -> new Wait(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getTimestamp(4).toInstant()), args.toArray());
    }
}
