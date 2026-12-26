package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.TextFill;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.claim.ClaimQuery;
import tn.hydra.market.claim.ClaimService;
import tn.hydra.market.claim.ClaimWords;
import tn.hydra.market.delay.DelayQuery;
import tn.hydra.market.delay.StopQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** T95 (LR6): a letter ready to read again: the model, with what HYDRA already knows about the chantier, its market, the stop or the service order. It writes nothing. */
@Service
public class LetterDraft {

    /** code: a model asked by a screen (STOP, RESERVES…). stopId, orderId, replyToId: what the letter is about. */
    public record Ask(UUID modelId, String code, UUID projectId, UUID stopId, UUID orderId, UUID replyToId, UUID claimId) {}

    /** warning: what is missing before this letter leaves; null when nothing. */
    public record Draft(UUID modelId, UUID projectId, UUID partyId, String partyName, String partyAddress, String subject, String body, Integer answerDays, UUID stopId, UUID orderId, UUID replyToId,
                        UUID claimId, String warning) {}

    private record Client(String market, LocalDate signedOn, UUID partyId, String name, String address) {}

    private final JdbcTemplate jdbc;
    private final LetterModels models;
    private final LetterQuery query;
    private final StopQuery stops;
    private final DelayQuery delays;
    private final ClaimService claims;

    public LetterDraft(JdbcTemplate jdbc, LetterModels models, LetterQuery query, StopQuery stops, DelayQuery delays, ClaimService claims) {
        this.jdbc = jdbc;
        this.models = models;
        this.query = query;
        this.stops = stops;
        this.delays = delays;
        this.claims = claims;
    }

    @Transactional
    public Draft prepare(AppUser me, Ask a) {
        LetterModels.Model m = models.of(me.getOrgId()).stream().filter(x -> a.modelId() != null ? x.id().equals(a.modelId()) : a.code() != null && a.code().equals(x.code())).findFirst()
                .orElseThrow(() -> new BadRequestException("LETTER_MODEL", "Choisissez un modèle."));
        Map<String, String> v = new HashMap<>();
        UUID project = a.projectId();
        String warning = null;
        if (a.stopId() != null) {
            StopQuery.Row s = stops.one(me, a.stopId());
            project = s.projectId();
            warning = s.proof();
            v.put("cause", s.cause());
            v.put("premier jour", LetterWords.day(s.startedOn()));
            v.put("dernier jour", s.endedOn() == null ? "à ce jour" : LetterWords.day(s.endedOn()));
            v.put("période", s.endedOn() == null ? "sont arrêtés depuis le " + LetterWords.day(s.startedOn())
                    : s.endedOn().equals(s.startedOn()) ? "ont été arrêtés le " + LetterWords.day(s.startedOn()) + " (1 jour)"
                    : "ont été arrêtés du " + LetterWords.day(s.startedOn()) + " au " + LetterWords.day(s.endedOn()) + " (" + s.days() + " jours)");
            v.put("jours", String.valueOf(s.days()));
            v.put("lieu", s.place());
            v.put("mesure", (s.rainMm() == null ? "" : "Pluie relevée : " + number(s.rainMm()) + " mm. ") + (s.windKmh() == null ? "" : "Vent relevé : " + number(s.windKmh()) + " km/h."));
        }
        if (a.orderId() != null) {
            DelayQuery.OrderFacts o = delays.order(me, a.orderId());
            project = o.projectId();
            v.put("ordre", (o.number() == null ? "" : "n° " + o.number() + " ") + "du " + LetterWords.day(o.datedOn()));
            v.put("ordre reçu le", LetterWords.day(o.receivedOn()));
        }
        if (a.claimId() != null) {
            ClaimQuery.Row c = claims.forLetter(me, a.claimId());
            project = c.projectId();
            v.put("montant", ClaimWords.money(c.amount()));
            v.put("motif", c.reason());
            v.put("détail", c.detail());
        }
        LetterQuery.Row answered = a.replyToId() == null ? null : query.one(me, a.replyToId());
        if (answered != null) project = answered.projectId();
        UUID chosen = project;
        LetterQuery.Choice site = query.projects(me).stream().filter(p -> p.id().equals(chosen)).findFirst().orElseThrow(() -> new BadRequestException("LETTER_PROJECT", "Choisissez un de vos chantiers."));
        v.put("chantier", site.label());
        v.put("date", LetterWords.day(LetterWords.today()));
        v.put("société", jdbc.queryForObject("select coalesce(c.raison_sociale, o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId()));
        Client c = jdbc.query("""
                select m.reference, m.signed_on, t.id, t.name, nullif(concat_ws(', ', t.address, t.city), '') from mkt_market m join party t on t.id = m.party_id
                 where m.org_id = ? and m.project_id = ? and m.archived_at is null order by m.signed_on desc nulls last limit 1
                """, (rs, n) -> new Client(rs.getString(1), rs.getObject(2, LocalDate.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5)), me.getOrgId(), chosen).stream().findFirst().orElse(null);
        if (c != null) {
            v.put("marché", c.market());
            v.put("client", c.name());
            v.put("marché signé le", c.signedOn() == null ? null : LetterWords.day(c.signedOn()));
        }
        boolean reply = answered != null;
        return new Draft(m.id(), chosen, reply ? answered.partyId() : c == null ? null : c.partyId(), reply ? answered.partyName() : c == null ? null : c.name(),
                reply ? answered.partyAddress() : c == null ? null : c.address(), TextFill.fill(m.subject(), v), TextFill.fill(m.body(), v), m.answerDays(), a.stopId(), a.orderId(), a.replyToId(), a.claimId(), warning);
    }

    private static String number(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
