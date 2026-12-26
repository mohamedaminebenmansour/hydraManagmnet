package tn.hydra.voice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T197 (docs/modules/field/sons-gardes.md SK3): the voices of the refusals, of the requests and of « Un souci ? ». The delay counts from the end of the thing; what is open or contested is kept. */
class VoiceStillNeededTest extends WebCompany {

    private static final byte[] SOUND = "OggS0000voice-of-a-person".getBytes();
    private static final int LATE = 13;

    @Autowired
    private SoundJob job;

    private UUID chefId;
    private String chef;

    @BeforeEach
    void delayOfOneYear() {
        chefId = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, chefId);
        chef = signIn(chefId);
        jdbc.update("insert into voice_setting (org_id, erase_months, erase_from) values (?, 12, current_date)", org);
    }

    @Test
    void anOpenSouci_olderThanTheDelay_isKept_andAClosedOneIsDeletedAfterTheDelay() {
        UUID open = trouble(null), closed = trouble(LATE), justClosed = trouble(2);
        assertThat(num(ok(get(gerant, "/api/voices/keep")), "$.old")).as("the number shown before choosing").isEqualByComparingTo("1");
        assertThat(num(ok(get(gerant, "/api/voices/keep")), "$.sounds")).isEqualByComparingTo("3");
        job.turn();
        assertThat(List.of(gone(open), gone(closed), gone(justClosed))).containsExactly(false, true, false);
        assertThat(ok(get(gerant, "/api/troubles/" + open + "/voice")).getBytes()).isEqualTo(SOUND);
        // Deleted: it is said, on the list and by the address.
        refused(get(gerant, "/api/troubles/" + closed + "/voice"), 409, "SOUND_ERASED");
        String done = ok(get(gerant, "/api/troubles?state=DONE"));
        assertThat(JsonPath.<List<Boolean>>read(done, "$.items[?(@.id == '" + closed + "')].voice")).containsExactly(false);
        assertThat(JsonPath.<List<Boolean>>read(done, "$.items[?(@.id == '" + closed + "')].voiceErased")).containsExactly(true);
        assertThat(JsonPath.<List<Boolean>>read(done, "$.items[?(@.id == '" + justClosed + "')].voice")).containsExactly(true);
        assertThat(jdbc.queryForObject("select count(*) from event_log where entity_id = ? and entity_type = 'trouble' and action = 'VOICE_ERASED'", Integer.class, closed)).isEqualTo(1);
        // The person had closed the page: opened again, the souci is still there without its voice.
        ok(put(gerant, "/api/troubles/" + closed, "{\"kind\":\"SLOW\",\"done\":false}"));
        assertThat(text(ok(get(gerant, "/api/troubles/support")), "$.text")).contains("une voix, supprimée après le délai");
    }

    @Test
    void anotherCompany_isUntouched() {
        UUID mine = trouble(LATE), here = org, hereSite = site, hereChef = chefId;
        UUID other = company("SOC-B");
        site = project("PRJ-Z", other);
        chefId = other;
        UUID theirs = trouble(LATE);
        org = here;
        site = hereSite;
        chefId = hereChef;
        job.turn();
        assertThat(gone(mine)).isTrue();
        assertThat(gone(theirs)).as("this company never chose a delay").isFalse();
    }

    @Test
    void theVoiceOfARefusal_isKept_untilWhatWasSentAgainIsAccepted() {
        UUID alone = entry("REFUSED", null, "QUANTITY"), twice = entry("REFUSED", null, "ALREADY_SENT"), waits = entry("REFUSED", null, "QUANTITY"), over = entry("REFUSED", null, "QUANTITY"), young = young();
        for (UUID e : List.of(alone, twice, waits, over, young)) voice(e);
        entry("PENDING", waits, null);
        UUID again = entry("REFUSED", over, "PHOTO_UNCLEAR");                       // refused a second time, then accepted
        voice(again);
        entry("ACCEPTED", again, null);
        entry("ACCEPTED", young, null);
        job.turn();
        assertThat(List.of(gone(alone), gone(twice), gone(waits), gone(over), gone(again), gone(young))).containsExactly(false, true, false, true, true, false);
        String d = ok(get(gerant, "/api/field-entries/" + over));
        assertThat(JsonPath.<Boolean>read(d, "$.entry.refuseVoice")).isFalse();
        assertThat(JsonPath.<Boolean>read(d, "$.entry.refuseVoiceErased")).isTrue();
        String phone = phoneOf(chefId), mine = ok(app(phone, "GET", "/api/mobile/entries", null));
        assertThat(JsonPath.<List<Boolean>>read(mine, "$.items[?(@.id == '" + young + "')].reasonVoice")).containsExactly(true);
        refused(app(phone, "GET", "/api/mobile/answers/" + over + "/voice", null), 409, "SOUND_ERASED");
    }

    @Test
    void aRefusedRequestOfMoney_isCountedFromTheDecision() {
        UUID pot = id("insert into cash_pot (org_id, type, name, holder_id, project_id) values (?, 'PROJECT', 'Caisse A', ?, ?) returning id", org, chefId, site);
        UUID old = money(pot, LATE), young = money(pot, 2);
        voice(old);
        voice(young);
        job.turn();
        assertThat(List.of(gone(old), gone(young))).containsExactly(true, false);
    }

    @Test
    void aRequestOfTheSite_isKept_whileItWaits_orIsContested_orMustBeExplained() {
        UUID sub = party("SUB", "ST-A");
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?) returning id", org, site, sub, gerantId);
        UUID dispute = id("insert into sub_dispute (id, org_id, contract_id, kind, line_text, reason, created_by) values (gen_random_uuid(), ?, ?, 'OTHER', 'Une ligne', 'Pas d''accord', ?) returning id", org, contract, gerantId);
        UUID waits = request("PENDING", null), ended = request("CANCELLED", null), contested = request("CANCELLED", sub);
        for (UUID r : List.of(waits, ended, contested)) voice(r);
        job.turn();
        assertThat(List.of(gone(waits), gone(ended), gone(contested))).containsExactly(false, true, false);
        String d = ok(get(gerant, "/api/site-requests/" + ended));
        assertThat(JsonPath.<Boolean>read(d, "$.voice")).isFalse();
        assertThat(JsonPath.<Boolean>read(d, "$.voiceErased")).isTrue();
        jdbc.update("update sub_dispute set status = 'KEPT', decided_at = now(), decided_by = ? where id = ?", gerantId, dispute);
        job.turn();
        assertThat(gone(contested)).isTrue();
    }

    @Test
    void whatTheDatabaseRefuses_andWhatItDoesNotKnow_isNeverDeleted() {
        UUID unknown = UUID.randomUUID(), t = trouble(LATE);
        voice(unknown);
        job.turn();
        assertThat(gone(unknown)).isFalse();
        assertThatThrownBy(() -> jdbc.update("update answer_voice set erased_at = null, content = '\\x00' where id = ?", t)).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("update answer_voice set content = '\\x00' where id = ?", unknown)).isInstanceOf(DataAccessException.class);
    }

    // ── the words of this story: everything began three years ago ──

    private UUID trouble(Integer closedMonthsAgo) {
        UUID t = id("""
                insert into trouble (id, org_id, page, server, voice, created_by, created_at, done_at, done_by)
                values (gen_random_uuid(), ?, '/fiches', 'V176', true, ?, now() - interval '3 years', now() - make_interval(months => ?::int), case when ?::int is not null then ?::uuid end) returning id
                """, org, chefId, closedMonthsAgo, closedMonthsAgo, chefId);
        voice(t);
        return t;
    }

    private void voice(UUID thing) {
        jdbc.update("insert into answer_voice (id, org_id, content_type, content, created_by, created_at) values (?, ?, 'audio/ogg', ?, ?, now() - interval '3 years')", thing, org, SOUND, chefId);
    }

    private UUID young() { return entry("REFUSED", null, "QUANTITY", 2); }

    private UUID entry(String status, UUID corrects, String code) { return entry(status, corrects, code, LATE); }

    private UUID entry(String status, UUID corrects, String code, int months) {
        boolean waits = "PENDING".equals(status), refused = "REFUSED".equals(status);
        return id("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, received_at, note, amount, corrects_id, status, decided_by, decided_at, refuse_reason, refuse_code, paper_kind)
                values (gen_random_uuid(), ?, ?, 'PAPER', 'mobile', ?, now() - interval '3 years', now() - interval '3 years', 'Pose', null, ?, ?, ?, now() - make_interval(months => ?::int), ?, ?, 'OTHER') returning id
                """, org, site, chefId, corrects, status, waits ? null : gerantId, waits ? null : months, refused ? "À revoir" : null, code);
    }

    private UUID money(UUID pot, int months) {
        return id("""
                insert into money_request (id, org_id, pot_id, project_id, amount, asked_by, created_at, status, decided_by, decided_at, refuse_reason)
                values (gen_random_uuid(), ?, ?, ?, 100, ?, now() - interval '3 years', 'REFUSED', ?, now() - make_interval(months => ?), 'Plus tard') returning id
                """, org, pot, site, chefId, gerantId, months);
    }

    private UUID request(String status, UUID sub) {
        return id("""
                insert into site_request (id, org_id, project_id, kind, what, party_id, asked_by, captured_at, created_at, status, ended_by, ended_at)
                values (gen_random_uuid(), ?, ?, 'OTHER', 'Coudes', ?, ?, now(), now() - interval '3 years', ?, ?, case when ? then now() - make_interval(months => ?) end) returning id
                """, org, site, sub, chefId, status, "PENDING".equals(status) ? null : gerantId, !"PENDING".equals(status), LATE);
    }

    private boolean gone(UUID voice) { return jdbc.queryForObject("select not exists (select 1 from answer_voice where id = ? and content is not null)", Boolean.class, voice); }
}
