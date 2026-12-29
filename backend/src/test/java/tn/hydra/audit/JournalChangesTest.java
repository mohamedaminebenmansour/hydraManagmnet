package tn.hydra.audit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T345 (HI9): the journal shows before and after in words, never a code, an id or a secret, and never more than the page of the record. Fake data only. */
class JournalChangesTest extends WebCompany {

    private static final String UUIDS = "[0-9a-f]{8}-[0-9a-f]{4}-";

    private List<String> changes(String who, String action) {
        return JsonPath.<List<List<String>>>read(ok(get(who, "/api/audit/journal?size=200&action=" + action)), "$.items[*].changes").stream().flatMap(List::stream).toList();
    }

    private List<Boolean> closed(String who, String action) { return JsonPath.read(ok(get(who, "/api/audit/journal?size=200&action=" + action)), "$.items[*].closed"); }

    private String ticket(boolean hidden) {
        return text(ok(post(gerant, "/api/tickets", "{\"title\":\"Fuite R1\",\"projectId\":\"" + site + "\",\"type\":\"" + (hidden ? "TACHE\",\"category\":\"ACHAT" : "PROBLEME\",\"category\":\"FUITE") + "\",\"assignedToId\":" + (hidden ? "\"" + gerantId + "\"" : null) + ",\"isPrivate\":" + hidden + "}")), "$.id");
    }

    @Test
    void beforeAndAfter_inWords() {
        UUID worker = user("CHEF_CHANTIER", false);
        jdbc.update("update app_user set full_name = 'Personne A' where id = ?", worker);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, worker);
        String t = ticket(false);
        ok(put(gerant, "/api/tickets/" + t, "{\"title\":\"Fuite au regard R1\",\"priority\":\"HIGH\",\"assignedToId\":\"" + worker + "\"}"));
        List<String> seen = changes(gerant, "TICKET_UPDATED");
        assertThat(seen).contains("Titre : Fuite R1 → Fuite au regard R1", "Priorité : Moyenne → Haute", "Confié à : vide → Personne A");
        assertThat(String.join(" ", seen)).doesNotContain("HIGH").doesNotContainPattern(UUIDS);
        ok(put(gerant, "/api/projects/" + site, "{\"name\":\"PRJ-A bis\",\"status\":\"ACTIF\"}"));
        assertThat(changes(gerant, "PROJECT_UPDATED")).contains("Nom : PRJ-A → PRJ-A bis");
    }

    @Test
    void neverMoreThanThePageOfTheRecord() {
        String t = ticket(true);
        ok(put(gerant, "/api/tickets/" + t, "{\"title\":\"Fuite cachée\"}"));
        String reader = member("DIRECTION", site);
        assertThat(get(reader, "/api/tickets/" + t).statusCode()).isEqualTo(404);
        assertThat(changes(reader, "TICKET_UPDATED")).isEmpty();
        assertThat(closed(reader, "TICKET_UPDATED")).containsExactly(true);
        assertThat(changes(gerant, "TICKET_UPDATED")).isNotEmpty();
        ok(get(gerant, "/api/controls"));
        ok(post(gerant, "/api/controls/lists/PROBLEM_KIND", "{\"label\":\"Vol\"}"));
        assertThat(changes(reader, "COMPANY_LIST_CHANGED")).as("the settings of the company").isEmpty();
        assertThat(String.join(" ", changes(gerant, "COMPANY_LIST_CHANGED"))).contains("Vol");
    }

    @Test
    void neverASecret() {
        UUID who = user("BUREAU", false);
        String hash = "$2a$10$" + UUID.randomUUID();
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(x -> {
            jdbc.update("update app_user set password_hash = ?, full_name = 'Personne B' where id = ?", hash, who);
            jdbc.update("insert into event_log (org_id, user_id, action, entity_type, entity_id) values (?, ?, 'USER_UPDATED', 'app_user', ?)", org, gerantId, who);
        });
        assertThat(String.join(" ", changes(gerant, "USER_UPDATED"))).contains("Personne B", "Mot de passe").doesNotContain(hash, "***").doesNotContainPattern(UUIDS);
    }

    @Autowired private org.springframework.transaction.PlatformTransactionManager transactions;
    @Autowired private JournalQuery journal;

    @Test
    void theExcel_saysTheSame_andAnEmptyLineSaysSo() throws Exception {
        ok(put(gerant, "/api/tickets/" + ticket(false), "{\"title\":\"Fuite au regard R1\"}"));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(gerantId + "@hydra.test", null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("PERM_TICKET_READ"))));
        jdbc.update("insert into event_log (org_id, user_id, action, entity_type) values (?, ?, 'LOGOUT', 'app_user')", org, gerantId);
        try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(journal.excel(org, new JournalQuery.Filter(null, null, null, null, null, null))))) {
            List<String> facts = new java.util.ArrayList<>();
            book.getSheetAt(0).forEach(r -> facts.add(r.getCell(5) == null ? "" : r.getCell(5).getStringCellValue()));
            assertThat(facts).contains("Rien de plus n'est noté").anyMatch(f -> f.contains("Titre : Fuite R1 → Fuite au regard R1")).doesNotContain("");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
