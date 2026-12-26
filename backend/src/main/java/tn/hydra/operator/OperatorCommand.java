package tn.hydra.operator;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;

import java.io.PrintStream;

/**
 * T204: HYDRA started for one command and stopped after it (`hydra company new`, deploy/real/hydra), beside the server that works. It answers on the screen of who typed it,
 * never in a log: a password may be in the answer.
 */
@Component
@ConditionalOnProperty("hydra.command")
@Order(Ordered.LOWEST_PRECEDENCE)
public class OperatorCommand implements CommandLineRunner {

    private final Environment said;
    private final Companies companies;
    private final ApplicationContext app;

    public OperatorCommand(Environment said, Companies companies, ApplicationContext app) {
        this.said = said;
        this.companies = companies;
        this.app = app;
    }

    @Override
    public void run(String... args) {
        int code = answer(said.getProperty("hydra.command", ""), System.out);
        System.exit(SpringApplication.exit(app, (ExitCodeGenerator) () -> code));
    }

    /** 0: done. 1: refused, with its sentence, and nothing was changed. */
    int answer(String command, PrintStream out) {
        try {
            switch (command) {
                case "company-new" -> opened(companies.open(said.getProperty("hydra.company"), said.getProperty("hydra.gerant"), said.getProperty("hydra.email")), out);
                default -> throw new BusinessRuleException("COMMAND_UNKNOWN", "Commande inconnue : " + command);
            }
            return 0;
        } catch (BusinessRuleException refused) {
            out.println("STOP : " + refused.getMessage());
            return 1;
        }
    }

    private void opened(Companies.Opened o, PrintStream out) {
        out.println("Entreprise ouverte.");
        out.println("  Numéro       : " + o.company());
        out.println("  Adresse      : " + said.getProperty("hydra.app-url", ""));
        out.println("  E-mail       : " + o.email());
        out.println("  Mot de passe : " + o.password());
        out.println("Ce mot de passe est montré une seule fois. Le gérant en choisit un autre à sa première connexion, puis suit « Mise en route ».");
    }
}
