package tn.hydra.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * T211: three years, 10,000 invoices and 20,000 payments, the invoices validated, joined to their orders and paid (`speed/lived.sql`). Read by the two people who read all the money.
 * More time than in {@link SpeedTest}, because each amount is added again at each reading (VI-5): the limits say what is true today, and go down, never up.
 */
class YearsOfWorkTest extends LargeCompany {

    @Test
    void everyPage_isStillRead_afterThreeYearsOfWork() throws IOException { everyPageIsReadFast(10 * WORK, 1080, true, new Limits(2000, 3500, 16000), "FINANCE"); }
}
