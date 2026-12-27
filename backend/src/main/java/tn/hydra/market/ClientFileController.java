package tn.hydra.market;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.UUID;

/** T239 « Dossier pour le client »: what it holds, and the ZIP made while it is sent. */
@RestController
@RequestMapping("/api/markets/{id}/client-file")
@PreAuthorize("hasAuthority('PERM_MARKET_READ')")
public class ClientFileController {

    private final MarketAccess access;
    private final ClientFile file;

    public ClientFileController(MarketAccess access, ClientFile file) {
        this.access = access;
        this.file = file;
    }

    @GetMapping
    public ClientFile.Page read(@PathVariable UUID id, Authentication auth) { return file.read(access.me(auth), id); }

    @GetMapping("/zip")
    public void zip(@PathVariable UUID id, Authentication auth, HttpServletResponse response) throws IOException {
        ClientFile.Ready ready = file.ready(access.me(auth), id);
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=\"" + ready.name() + "\"");
        response.setHeader("Cache-Control", "no-store");
        ready.write(response.getOutputStream());
    }
}
