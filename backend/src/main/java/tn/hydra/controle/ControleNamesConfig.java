package tn.hydra.controle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;

/** Reads the private names file of the cash Excel once, at the start of the application. */
@Configuration
public class ControleNamesConfig {

    private static final Logger log = LoggerFactory.getLogger(ControleNamesConfig.class);

    /** A missing or unreadable file never stops HYDRA: only the import of an Excel answers with a message. */
    @Bean
    ControleNames controleNames(@Value("${hydra.controle.names-file:/etc/secrets/controle-noms.json}") String file,
                                ObjectMapper mapper) {
        return load(Path.of(file), mapper);
    }

    static ControleNames load(Path file, ObjectMapper mapper) {
        if (!Files.isRegularFile(file)) {
            log.info("Controle: no names file at {}, an Excel cannot be imported", file);
            return ControleNames.NONE;
        }
        try {
            return mapper.readValue(Files.readAllBytes(file), ControleNames.class);
        } catch (Exception e) {
            // the message of the parser could repeat a private name
            log.warn("Controle: names file {} cannot be read ({})", file, e.getClass().getSimpleName());
            return ControleNames.NONE;
        }
    }
}
