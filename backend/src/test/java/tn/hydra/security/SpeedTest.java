package tn.hydra.security;

import org.junit.jupiter.api.Test;

import java.io.IOException;

/** T187: a thousand of everything, over one year. */
class SpeedTest extends LargeCompany {

    @Test
    void everyPage_isReadFast_inALargeCompany_byEveryRole() throws IOException { everyPageIsReadFast(WORK, 360, false, new Limits(1000, 2000, 8000), "CHEF_CHANTIER", "CHEF_PROJET", "FINANCE"); }
}
