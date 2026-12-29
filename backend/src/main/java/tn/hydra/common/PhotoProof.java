package tn.hydra.common;

import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * T392 (docs/modules/field/preuve-photo.md): what a photo proves, in one sentence written here once. The page of the entry, the map, the day, the month printed in PDF
 * and the phone say the same words. A photo of the application is taken by its camera at that moment; a file added at the office may be older, and it is said.
 */
public final class PhotoProof {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(TUNIS), HOUR = DateTimeFormatter.ofPattern("HH:mm").withZone(TUNIS);
    /** Above, the clock of the phone is said to be wrong: the same limit as the warning « Heure du téléphone à vérifier ». */
    private static final int CLOCK_SECONDS = 600;

    private PhotoProof() {}

    /** The columns read by {@link #of}. fact: the record said by the phone (captured_at, lat, accuracy_m, position_mocked, clock_gap_seconds). file: a condition true for a file of the office. got: when HYDRA had it. */
    public static String columns(String fact, String file, String got) {
        return " " + file + " as proof_file, " + got + " as proof_got, " + fact + ".captured_at as proof_said, " + fact + ".lat is not null as proof_placed, " + fact + ".accuracy_m as proof_near, "
                + fact + ".position_mocked as proof_false, " + fact + ".clock_gap_seconds as proof_gap ";
    }

    /** entry, media: the names of site_entry and of site_media in the request. */
    public static String entry(String entry, String media) { return columns(entry, media + ".imported", media + ".created_at"); }

    public static String of(ResultSet rs) throws SQLException {
        return words(rs.getBoolean("proof_file"), rs.getTimestamp("proof_said"), rs.getTimestamp("proof_got"), rs.getBoolean("proof_placed"), rs.getBigDecimal("proof_near"), rs.getBoolean("proof_false"),
                (Integer) rs.getObject("proof_gap"));
    }

    static String words(boolean file, Timestamp said, Timestamp got, boolean placed, BigDecimal near, boolean simulated, Integer gap) {
        if (file) return "Fichier ajouté au bureau" + (got == null ? "" : " le " + day(got) + " à " + hour(got)) + ".";
        String when = got == null ? "" : day(got).equals(day(said)) ? ", reçue à " + hour(got) : ", reçue le " + day(got) + " à " + hour(got);
        return "Prise dans HYDRA le " + day(said) + " à " + hour(said) + when + ". " + place(placed, near, simulated) + "." + (gap != null && Math.abs(gap) > CLOCK_SECONDS ? " Heure du téléphone à vérifier." : "");
    }

    private static String place(boolean placed, BigDecimal near, boolean simulated) {
        if (!placed) return "Sans position";
        if (simulated) return "Position simulée, à vérifier";
        return near == null ? "Position sans précision connue" : "Position à " + near.setScale(0, RoundingMode.CEILING).max(BigDecimal.ONE).toPlainString() + " m près";
    }

    private static String day(Timestamp t) { return DAY.format(t.toInstant()); }

    private static String hour(Timestamp t) { return HOUR.format(t.toInstant()); }
}
