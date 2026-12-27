package tn.hydra.document.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.Authentication;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.domain.DocStatus;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentSearchQuery;

import java.time.LocalDate;
import java.time.ZoneId;

/** T222: « Registre des documents » in Excel, with the same filters as the page and only the folders the person reads. */
public final class RegisterExcel {

    private static final int EXCEL = 20_000;

    private RegisterExcel() {}

    public static byte[] of(DocumentService documents, Authentication auth, DocumentSearchQuery query) {
        return ExcelTable.write("Registre", new String[] {"Référence", "Titre", "Type", "Révision", "État", "Mots clés", "Date"}, documents.search(auth, query, PageRequest.of(0, EXCEL)).items().stream()
                .map(d -> new Object[] {d.reference(), d.title(), type(d.docType()), d.currentRev(), state(d.status()), String.join(", ", d.tags()),
                        d.createdAt() == null ? null : LocalDate.ofInstant(d.createdAt(), ZoneId.of("Africa/Tunis"))}).toList());
    }

    private static String type(DocType t) {
        if (t == null) return "";
        return switch (t.name()) {
            case "ETUDE" -> "Étude"; case "PLAN" -> "Plan"; case "PV_RECEPTION" -> "PV réception"; case "MARCHE" -> "Marché"; case "FACTURE" -> "Facture"; case "SITUATION" -> "Situation";
            case "BON_LIVRAISON" -> "Bon de livraison"; case "BON_PAIEMENT" -> "Bon pour paiement"; case "RAPPORT" -> "Rapport"; case "PHOTO" -> "Photo"; case "AUTRE" -> "Autre"; default -> t.name();
        };
    }

    private static String state(DocStatus s) {
        if (s == null) return "";
        return switch (s) { case DRAFT -> "Brouillon"; case IN_REVIEW -> "En revue"; case APPROVED -> "Approuvé"; case REJECTED -> "Rejeté"; case SUPERSEDED -> "Obsolète"; case ARCHIVED -> "Archivé"; };
    }
}
