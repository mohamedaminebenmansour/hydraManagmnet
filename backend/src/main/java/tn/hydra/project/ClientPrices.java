package tn.hydra.project;

import org.springframework.security.core.Authentication;
import tn.hydra.project.BordereauService.LineResponse;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * T110 (D236, docs/core/ACCESS-MATRIX.md): the prices agreed with the client, on the bordereau and on the chantier, go to who holds
 * CLIENT_PRICE_READ. The others get the same articles and quantities, and the server leaves the amounts out (AC-03).
 */
public final class ClientPrices {

    private static final String RIGHT = "PERM_CLIENT_PRICE_READ";

    private ClientPrices() {}

    public static boolean seen(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> RIGHT.equals(a.getAuthority()));
    }

    static LineResponse without(LineResponse l) {
        return new LineResponse(l.id(), l.versionId(), l.sectionPath(), l.articleNo(), l.sortOrder(), l.designation(), l.unitRaw(), l.unit(), l.quantity(), null,
                l.ouvrageId(), l.workNature(), l.pairedLineId(), l.specs(), l.importWarnings(), l.createdAt());
    }

    /** The changes between two versions: a price that changed is not said at all. */
    static List<Map<String, Object>> without(List<Map<String, Object>> changes) {
        return changes.stream().filter(c -> !"PRICE_CHANGED".equals(c.get("change"))).map(c -> {
            Map<String, Object> kept = new LinkedHashMap<>(c);
            kept.remove("oldUnitPrice");
            kept.remove("newUnitPrice");
            return kept;
        }).toList();
    }
}
