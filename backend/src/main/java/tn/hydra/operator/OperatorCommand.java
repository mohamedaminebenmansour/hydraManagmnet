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
    private final CompanyPulse pulse;
    private final ApplicationContext app;

    public OperatorCommand(Environment said, Companies companies, CompanyPulse pulse, ApplicationContext app) {
        this.said = said;
        this.companies = companies;
        this.pulse = pulse;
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
                case "company-plan" -> planned(companies.plan(said.getProperty("hydra.email"), said.getProperty("hydra.plan"), said.getProperty("hydra.until")), out);
                case "companies" -> counted(pulse.read(), out);
                default -> throw new BusinessRuleException("COMMAND_UNKNOWN", "Commande inconnue : " + command);
            }
            return 0;
        } catch (BusinessRuleException refused) {
            out.println("STOP : " + refused.getMessage());
            return 1;
        }
    }

    private static void counted(java.util.List<CompanyPulse.Line> all, PrintStream out) {
        String row = "%-26.26s %-9s %-11s %8s %-11s %15s %7s %6s  %s%n";
        out.printf(row, "Entreprise", "État", "Fin", "Venus/7j", "Dernier", "Actes 7j/avant", "Soucis", "Mo", "À appeler");
        for (CompanyPulse.Line l : all) {
            out.printf(row, l.company(), l.plan(), l.until() == null ? "-" : l.until(), l.came() + "/" + l.people(), l.lastDay() == null ? "jamais" : l.lastDay(),
                    l.acts() + " / " + l.actsBefore(), l.troubles(), l.megabytes(), l.why().isEmpty() ? "" : "→ " + String.join(", ", l.why()));
        }
        out.println(all.size() + (all.size() > 1 ? " entreprises. " : " entreprise. ") + "Un acte = une chose enregistrée par une personne. HYDRA ne montre ici aucun nom ni montant de leurs données.");
    }

    private static void planned(Companies.Planned p, PrintStream out) {
        String end = p.until() == null ? "sans fin" : "jusqu'au " + p.until();
        out.println(p.company() + " : " + switch (p.state()) {
            case "READ_ONLY" -> "lecture seule dès maintenant. Rien n'est effacé, tout se lit et s'exporte.";
            case "GRACE" -> "terminé le " + p.until() + ", encore ouvert quelques jours.";
            default -> "ouvert, " + end + ".";
        });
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
