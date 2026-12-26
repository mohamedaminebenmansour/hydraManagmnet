package tn.hydra.audit;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** T222: the journal has pages, a total, Excel in words, and a day of Tunisia. Invented data only. */
class JournalTest extends WebCompany {

    private static final String JOURNAL = "/api/audit/journal";

    @Autowired private JournalQuery journal;

    private void seen(String action, String entity, String details, String when) {
        jdbc.update("insert into event_log (org_id, user_id, action, entity_type, details, created_at) values (?, (select id from app_user where org_id = ? and is_owner), ?, ?, ?::jsonb, ?::timestamptz)",
                org, org, action, entity, details, when);
    }

    private static List<String> all(String json, String field) { return JsonPath.read(json, "$.items[*]." + field); }

    @Test
    void thePages_theTotal_andTheSearchInWords() {
        for (int i = 0; i < 5; i++) seen("SITE_TEAM_CREATED", "site_team", "{\"name\":\"Équipe " + i + "\"}", "2025-03-0" + (i + 1) + "T10:00:00Z");
        String days = "&from=2025-03-01&to=2025-03-31";
        String page = ok(get(gerant, JOURNAL + "?size=2" + days));
        assertThat(num(page, "$.total")).isEqualByComparingTo("5");
        assertThat(all(page, "action")).hasSize(2);
        assertThat(all(ok(get(gerant, JOURNAL + "?size=2&page=2" + days)), "action")).hasSize(1);
        assertThat(num(ok(get(gerant, JOURNAL + "?q=chantier%20cr" + days)), "$.total")).as("the words of the screen, not the code").isEqualByComparingTo("5");
        assertThat(num(ok(get(gerant, JOURNAL + "?q=quipe%203" + days)), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(gerant, JOURNAL + "?q=%25%25" + days)), "$.total")).as("a sign of the search is only a sign").isEqualByComparingTo("0");
    }

    @Test
    void aDay_isADayOfTunisia() {
        seen("SITE_TEAM_CREATED", "site_team", "{\"name\":\"Équipe du soir\"}", "2025-04-09T23:30:00Z"); // 00:30 on the 10th in Tunis
        assertThat(num(ok(get(gerant, JOURNAL + "?from=2025-04-10&to=2025-04-10")), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(gerant, JOURNAL + "?from=2025-04-09&to=2025-04-09")), "$.total")).isEqualByComparingTo("0");
    }

    @Test
    void excel_speaksTheWordsOfTheScreen() throws Exception {
        seen("SITE_TEAM_CREATED", "site_team", "{\"name\":\"Équipe pose\",\"amount\":1200,\"projectId\":\"54e07e8c-4561-46e8-a55c-f7b542c6edb6\"}", "2025-05-02T08:15:00Z");
        assertThat(get(gerant, JOURNAL + "/export?from=2025-05-01&to=2025-05-31").statusCode()).isEqualTo(200);
        byte[] file = journal.excel(org, new JournalQuery.Filter(null, LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 31), null, null, null));
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            var row = book.getSheetAt(0).getRow(1);
            assertThat(row.getCell(1).getStringCellValue()).isEqualTo("09:15");
            assertThat(row.getCell(3).getStringCellValue()).isEqualTo("Équipe de chantier créée");
            assertThat(row.getCell(5).getStringCellValue().replaceAll("[\\s\\u00a0\\u202f]+", " ")).isEqualTo("Nom : Équipe pose · Montant : 1 200,000 TND");
        }
    }

    @Test
    void whoDoesNotReadTheJournal_getsNothing() {
        String keeper = member("MAGASIN", site);
        assertThat(get(keeper, JOURNAL).statusCode()).isEqualTo(403);
        assertThat(get(keeper, JOURNAL + "/export").statusCode()).isEqualTo(403);
    }

    /** The server has a copy of the words: a new word in audit-words.ts needs « python tools/audit/words.py ». */
    @Test
    void theCopyOfTheWords_isTheWordsOfTheScreen() throws Exception {
        String ts = Files.readString(Path.of("../frontend/src/app/features/audit/audit-words.ts"));
        String copy = Files.readString(Path.of("src/main/resources/audit/words.txt"));
        String text = "('(?:\\\\.|[^'\\\\])*'|\"(?:\\\\.|[^\"\\\\])*\")";
        for (var part : Map.of("A", List.of("ACTIONS", ""), "E", List.of("ENTITIES", "\\{ icon: '[^']*', label: "), "F", List.of("FACTS", "")).entrySet()) {
            int start = ts.indexOf("const " + part.getValue().get(0) + ":");
            Map<String, String> screen = new TreeMap<>(), server = new TreeMap<>();
            for (Matcher m = Pattern.compile("(\\w+): " + part.getValue().get(1) + text).matcher(ts.substring(start, ts.indexOf("\n};", start))); m.find(); )
                screen.put(m.group(1), m.group(2).substring(1, m.group(2).length() - 1).replaceAll("\\\\(.)", "$1"));
            copy.lines().filter(l -> l.startsWith(part.getKey() + " ")).forEach(l -> server.put(l.substring(2, l.indexOf(" = ")), l.substring(l.indexOf(" = ") + 3)));
            assertThat(screen).hasSizeGreaterThan(20);
            assertThat(server).as("run: python tools/audit/words.py").isEqualTo(screen);
        }
    }
}
