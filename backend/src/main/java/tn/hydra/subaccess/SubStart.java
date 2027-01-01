package tn.hydra.subaccess;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T381: who he is here, and his contracts. Nothing of the client, of another subcontractor, or of our prices: only what is written in his own contract. */
@Service
public class SubStart {

    public record Contract(UUID id, String reference, String title, String site, LocalDate signedOn) {}

    public record Start(UUID personId, String personName, String firm, String company, List<Contract> contracts) {}

    private final JdbcTemplate jdbc;

    public SubStart(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public Start read(SubPerson me) {
        List<Contract> contracts = jdbc.query("""
                select c.id, c.reference, c.title, p.name, c.signed_on from sub_contract c join project p on p.id = c.project_id
                 where c.org_id = ? and c.party_id = ? and c.archived_at is null order by p.name, c.reference, c.id
                """, (rs, i) -> new Contract(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class)), me.orgId(), me.partyId());
        return jdbc.queryForObject("select s.name, t.name, o.name from sub_person s join party t on t.id = s.party_id join organization o on o.id = s.org_id where s.id = ? and s.org_id = ?",
                (rs, i) -> new Start(me.id(), rs.getString(1), rs.getString(2), rs.getString(3), contracts), me.id(), me.orgId());
    }
}
