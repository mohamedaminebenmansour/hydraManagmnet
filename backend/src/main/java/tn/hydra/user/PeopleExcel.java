package tn.hydra.user;

import tn.hydra.common.ExcelTable;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;

/** T222: « Utilisateurs » in Excel, with the same filters as the page. */
final class PeopleExcel {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private PeopleExcel() {}

    static byte[] of(List<UserService.UserResponse> people, String q, String status, String project, String role) {
        String text = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<Object[]> rows = people.stream()
                .filter(u -> text.isEmpty() || (u.fullName() + '\n' + u.email() + '\n' + (u.phone() == null ? "" : u.phone())).toLowerCase(Locale.ROOT).contains(text))
                .filter(u -> blank(status) || (status.equals("DORMANT") ? dormant(u) : status.equals(u.status())))
                .filter(u -> blank(project) || u.projectNames().contains(project))
                .filter(u -> blank(role) || u.roleCodes().contains(role))
                .map(u -> new Object[] {u.fullName(), u.email(), u.phone(), u.jobTitle(), String.join(", ", u.roleLabels()), String.join(", ", u.projectNames()), word(u.status()),
                        u.lastLoginAt() == null ? null : LocalDate.ofInstant(u.lastLoginAt(), TUNIS)}).toList();
        return ExcelTable.write("Utilisateurs", new String[] {"Nom", "E-mail", "Téléphone", "Fonction", "Rôles", "Chantiers", "État", "Dernière connexion"}, rows);
    }

    private static boolean dormant(UserService.UserResponse u) {
        return u.lastLoginAt() != null && u.lastLoginAt().isBefore(Instant.now().minus(30, ChronoUnit.DAYS));
    }

    private static String word(String status) {
        return switch (status == null ? "" : status) {
            case "ACTIVE" -> "Actif"; case "PENDING" -> "En attente de la première connexion"; case "NO_PROJECT" -> "Sans chantier"; case "INACTIVE" -> "Inactif"; case "OWNER" -> "Gérant"; default -> "—";
        };
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
